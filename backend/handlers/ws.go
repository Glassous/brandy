package handlers

import (
	"context"
	"encoding/json"
	"fmt"
	"log"
	"net/http"
	"os"
	"sort"
	"strings"
	"sync"
	"time"

	"brandybackend/db"
	"brandybackend/middleware"
	"brandybackend/models"
	"brandybackend/utils"

	"github.com/gin-gonic/gin"
	"github.com/gorilla/websocket"
	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/bson/primitive"
	"go.mongodb.org/mongo-driver/mongo"
	"go.mongodb.org/mongo-driver/mongo/options"
)

func checkWSOrigin(r *http.Request) bool {
	allowed := strings.TrimSpace(os.Getenv("CORS_ALLOWED_ORIGINS"))
	if allowed == "" || allowed == "*" {
		return true
	}
	origin := strings.TrimSpace(r.Header.Get("Origin"))
	if origin == "" {
		return true
	}
	for _, item := range strings.Split(allowed, ",") {
		if strings.TrimSpace(item) == origin {
			return true
		}
	}
	return false
}

var upgrader = websocket.Upgrader{
	ReadBufferSize:  1024,
	WriteBufferSize: 1024,
	CheckOrigin:     checkWSOrigin,
}

// Client represents a single WebSocket connection (one user may have multiple devices online).
type Client struct {
	UserID string
	Conn   *websocket.Conn
	Send   chan []byte
	done   chan struct{}
	once   sync.Once
}

func (c *Client) close() {
	c.once.Do(func() {
		close(c.done)
		if c.Conn != nil {
			_ = c.Conn.Close()
		}
	})
}

func (c *Client) trySend(payload []byte) bool {
	select {
	case <-c.done:
		return false
	default:
	}
	select {
	case c.Send <- payload:
		return true
	case <-c.done:
		return false
	default:
		// Slow client: drop message instead of blocking hub or panicking
		return false
	}
}

// Hub manages active connections safely across multiple devices per user.
type Hub struct {
	clients    map[string]map[*Client]struct{}
	register   chan *Client
	unregister chan *Client
	mu         sync.RWMutex
}

var GlobalHub = Hub{
	clients:    make(map[string]map[*Client]struct{}),
	register:   make(chan *Client, 64),
	unregister: make(chan *Client, 64),
}

// Stats returns (onlineUniqueUsers, totalConnections) safely under read lock.
func (h *Hub) Stats() (int, int) {
	h.mu.RLock()
	defer h.mu.RUnlock()
	total := 0
	for _, conns := range h.clients {
		total += len(conns)
	}
	return len(h.clients), total
}

func (h *Hub) isClientActive(c *Client) bool {
	h.mu.RLock()
	defer h.mu.RUnlock()
	conns, ok := h.clients[c.UserID]
	if !ok {
		return false
	}
	_, active := conns[c]
	return active
}

func (h *Hub) Start() {
	for {
		select {
		case client := <-h.register:
			h.mu.Lock()
			if h.clients[client.UserID] == nil {
				h.clients[client.UserID] = make(map[*Client]struct{})
			}
			h.clients[client.UserID][client] = struct{}{}
			h.mu.Unlock()
			log.Printf("User %s connected (devices=%d)", client.UserID, len(h.clients[client.UserID]))
		case client := <-h.unregister:
			h.mu.Lock()
			if conns, ok := h.clients[client.UserID]; ok {
				if _, exists := conns[client]; exists {
					delete(conns, client)
					client.close()
				}
				if len(conns) == 0 {
					delete(h.clients, client.UserID)
				}
			}
			h.mu.Unlock()
			log.Printf("User %s disconnected", client.UserID)
		}
	}
}

type WSMessage struct {
	Event string      `json:"event"`
	Data  interface{} `json:"data"`
}

type RawMessagePayload struct {
	ReceiverID      string `json:"receiver_id,omitempty"`
	GroupID         string `json:"group_id,omitempty"`
	Content         string `json:"content"`
	QuoteID         string `json:"quote_id,omitempty"`
	QuoteSenderName string `json:"quote_sender_name,omitempty"`
	QuoteContent    string `json:"quote_content,omitempty"`
}

type MessageEventData struct {
	ID              string              `json:"id"`
	SenderID        string              `json:"sender_id"`
	ReceiverID      string              `json:"receiver_id,omitempty"`
	GroupID         string              `json:"group_id,omitempty"`
	Content         string              `json:"content"`
	SenderName      string              `json:"sender_name,omitempty"`
	SenderAvatar    string              `json:"sender_avatar,omitempty"`
	IsRecalled      bool                `json:"is_recalled"`
	RecalledAt      *time.Time          `json:"recalled_at,omitempty"`
	IsEdited        bool                `json:"is_edited"`
	QuoteID         string              `json:"quote_id,omitempty"`
	QuoteSenderName string              `json:"quote_sender_name,omitempty"`
	QuoteContent    string              `json:"quote_content,omitempty"`
	Reactions       map[string][]string `json:"reactions,omitempty"`
	CreatedAt       time.Time           `json:"created_at"`
}

func publishUserEvent(userIDStr, event string, data interface{}) {
	if db.RedisClient == nil || userIDStr == "" {
		return
	}
	wsMsgBytes, err := json.Marshal(WSMessage{Event: event, Data: data})
	if err != nil {
		return
	}
	_ = db.RedisClient.Publish(context.Background(), "user_messages:"+userIDStr, wsMsgBytes).Err()
}

func sendWSError(userIDStr, errMsg string) {
	publishUserEvent(userIDStr, "error", gin.H{"message": errMsg})
}

func resolveWSUser(ctx context.Context, c *gin.Context) (string, error) {
	// Preferred: single-use ticket issued by POST /api/ws/ticket (never logs JWT in URL)
	if ticket := strings.TrimSpace(c.Query("ticket")); ticket != "" {
		if db.RedisClient == nil {
			return "", fmt.Errorf("ticket store unavailable")
		}
		key := "ws_ticket:" + ticket
		res, err := consumeTicket.Run(ctx, db.RedisClient, []string{key}).Text()
		if err != nil || res == "" {
			return "", fmt.Errorf("invalid or expired ticket")
		}
		return res, nil
	}
	// Legacy fallback: query token
	token := strings.TrimSpace(c.Query("token"))
	if token == "" {
		return "", fmt.Errorf("ticket or token is required")
	}
	claims, err := middleware.ValidateTokenAndSession(ctx, token)
	if err != nil {
		return "", err
	}
	return claims.UserID, nil
}

// HandleWS upgrades HTTP connection and registers the user device.
func HandleWS(c *gin.Context) {
	if c.Query("channel") == "transfer" {
		TransferSocket(c)
		return
	}

	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	userID, err := resolveWSUser(ctx, c)
	cancel()
	if err != nil {
		c.JSON(http.StatusUnauthorized, gin.H{"error": "Invalid or expired credentials"})
		return
	}

	conn, err := upgrader.Upgrade(c.Writer, c.Request, nil)
	if err != nil {
		log.Printf("Failed to upgrade websocket: %v", err)
		return
	}

	client := &Client{
		UserID: userID,
		Conn:   conn,
		Send:   make(chan []byte, 256),
		done:   make(chan struct{}),
	}

	GlobalHub.register <- client

	go subscribeUserMessages(client)
	go client.writePump()
	go client.readPump()
}

func (c *Client) readPump() {
	defer func() {
		GlobalHub.unregister <- c
		c.close()
	}()

	c.Conn.SetReadLimit(512 * 1024) // 512KB
	_ = c.Conn.SetReadDeadline(time.Now().Add(60 * time.Second))
	c.Conn.SetPongHandler(func(string) error {
		return c.Conn.SetReadDeadline(time.Now().Add(60 * time.Second))
	})

	for {
		_, message, err := c.Conn.ReadMessage()
		if err != nil {
			if websocket.IsUnexpectedCloseError(err, websocket.CloseGoingAway, websocket.CloseAbnormalClosure) {
				log.Printf("ws read error: %v", err)
			}
			break
		}

		var wsMsg WSMessage
		if err := json.Unmarshal(message, &wsMsg); err != nil {
			continue
		}

		switch wsMsg.Event {
		case "message":
			rawPayload, err := json.Marshal(wsMsg.Data)
			if err != nil {
				continue
			}
			var payload RawMessagePayload
			if err := json.Unmarshal(rawPayload, &payload); err != nil {
				continue
			}
			if strings.TrimSpace(payload.Content) == "" || len(payload.Content) > 20000 {
				sendWSError(c.UserID, "消息内容为空或超过长度限制")
				continue
			}
			if payload.ReceiverID != "" {
				go handleIncomingMessage(c.UserID, payload)
			} else if payload.GroupID != "" {
				go handleIncomingGroupMessage(c.UserID, payload)
			}
		case "typing":
			rawPayload, err := json.Marshal(wsMsg.Data)
			if err != nil {
				continue
			}
			var t struct {
				ReceiverID string `json:"receiver_id"`
				IsTyping   bool   `json:"is_typing"`
			}
			if json.Unmarshal(rawPayload, &t) == nil && t.ReceiverID != "" {
				publishUserEvent(t.ReceiverID, "typing", gin.H{
					"sender_id": c.UserID,
					"is_typing": t.IsTyping,
				})
			}
		case "read_receipt":
			rawPayload, err := json.Marshal(wsMsg.Data)
			if err != nil {
				continue
			}
			var rr struct {
				FriendID string `json:"friend_id"`
			}
			if json.Unmarshal(rawPayload, &rr) == nil && rr.FriendID != "" {
				go handleReadReceipt(c.UserID, rr.FriendID)
			}
		}
	}
}

func (c *Client) writePump() {
	ticker := time.NewTicker(54 * time.Second)
	defer func() {
		ticker.Stop()
		c.close()
	}()

	for {
		select {
		case <-c.done:
			_ = c.Conn.WriteMessage(websocket.CloseMessage, []byte{})
			return
		case message := <-c.Send:
			_ = c.Conn.SetWriteDeadline(time.Now().Add(10 * time.Second))
			// Send each JSON message as its own WebSocket text frame (no newline concatenation)
			if err := c.Conn.WriteMessage(websocket.TextMessage, message); err != nil {
				return
			}
		case <-ticker.C:
			_ = c.Conn.SetWriteDeadline(time.Now().Add(10 * time.Second))
			if err := c.Conn.WriteMessage(websocket.PingMessage, nil); err != nil {
				return
			}
		}
	}
}

func handleReadReceipt(readerIDStr, senderIDStr string) {
	readerID, err1 := primitive.ObjectIDFromHex(readerIDStr)
	senderID, err2 := primitive.ObjectIDFromHex(senderIDStr)
	if err1 != nil || err2 != nil {
		return
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	res, err := db.MongoDB.Collection("messages").UpdateMany(ctx, bson.M{
		"sender_id":   senderID,
		"receiver_id": readerID,
		"is_read":     false,
	}, bson.M{"$set": bson.M{"is_read": true}})
	if err == nil && res.ModifiedCount > 0 {
		publishUserEvent(senderIDStr, "messages_read", gin.H{
			"reader_id": readerIDStr,
			"read_at":   time.Now(),
		})
	}
}

func handleIncomingMessage(senderIDStr string, payload RawMessagePayload) {
	senderID, err := primitive.ObjectIDFromHex(senderIDStr)
	if err != nil {
		return
	}
	receiverID, err := primitive.ObjectIDFromHex(payload.ReceiverID)
	if err != nil {
		sendWSError(senderIDStr, "无效的接收者 ID")
		return
	}

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	var existingFriend models.Friend
	err = db.MongoDB.Collection("friends").FindOne(ctx, bson.M{"user_id": senderID, "friend_id": receiverID}).Decode(&existingFriend)
	if err != nil {
		sendWSError(senderIDStr, "你们还不是好友，无法发送消息")
		return
	}

	var sender models.User
	_ = db.MongoDB.Collection("users").FindOne(ctx, bson.M{"_id": senderID}).Decode(&sender)

	var quoteID *primitive.ObjectID
	if payload.QuoteID != "" {
		if qid, err := primitive.ObjectIDFromHex(payload.QuoteID); err == nil {
			quoteID = &qid
		}
	}

	msg := models.Message{
		ID:              primitive.NewObjectID(),
		SenderID:        senderID,
		ReceiverID:      receiverID,
		Content:         payload.Content,
		IsRead:          false,
		SenderName:      sender.Nickname,
		SenderAvatar:    sender.Avatar,
		QuoteID:         quoteID,
		QuoteSenderName: payload.QuoteSenderName,
		QuoteContent:    payload.QuoteContent,
		CreatedAt:       time.Now(),
	}

	if _, err = db.MongoDB.Collection("messages").InsertOne(ctx, msg); err != nil {
		log.Printf("Failed to insert message: %v", err)
		sendWSError(senderIDStr, "消息发送失败")
		return
	}

	eventData := MessageEventData{
		ID:              msg.ID.Hex(),
		SenderID:        senderIDStr,
		ReceiverID:      payload.ReceiverID,
		Content:         payload.Content,
		SenderName:      sender.Nickname,
		SenderAvatar:    sender.Avatar,
		QuoteID:         payload.QuoteID,
		QuoteSenderName: payload.QuoteSenderName,
		QuoteContent:    payload.QuoteContent,
		CreatedAt:       msg.CreatedAt,
	}

	publishUserEvent(payload.ReceiverID, "message", eventData)
	publishUserEvent(senderIDStr, "message", eventData)
}

func handleIncomingGroupMessage(senderIDStr string, payload RawMessagePayload) {
	senderID, err := primitive.ObjectIDFromHex(senderIDStr)
	if err != nil {
		return
	}
	groupID, err := primitive.ObjectIDFromHex(payload.GroupID)
	if err != nil {
		sendWSError(senderIDStr, "无效的群组 ID")
		return
	}

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	var group models.Group
	err = db.MongoDB.Collection("groups").FindOne(ctx, bson.M{"_id": groupID, "members": senderID}).Decode(&group)
	if err != nil {
		sendWSError(senderIDStr, "您不是该群成员")
		return
	}

	if group.MuteAll && group.OwnerID != senderID {
		sendWSError(senderIDStr, "全体禁言中")
		return
	}
	if muteInfo, ok := group.MutedMembers[senderIDStr]; ok {
		if muteInfo.MutedAt.After(time.Now()) {
			sendWSError(senderIDStr, "您已被禁言")
			return
		}
	}

	var sender models.User
	_ = db.MongoDB.Collection("users").FindOne(ctx, bson.M{"_id": senderID}).Decode(&sender)

	var quoteID *primitive.ObjectID
	if payload.QuoteID != "" {
		if qid, err := primitive.ObjectIDFromHex(payload.QuoteID); err == nil {
			quoteID = &qid
		}
	}

	msg := models.Message{
		ID:              primitive.NewObjectID(),
		SenderID:        senderID,
		GroupID:         groupID,
		Content:         payload.Content,
		IsRead:          false,
		SenderName:      sender.Nickname,
		SenderAvatar:    sender.Avatar,
		QuoteID:         quoteID,
		QuoteSenderName: payload.QuoteSenderName,
		QuoteContent:    payload.QuoteContent,
		CreatedAt:       time.Now(),
	}

	if _, err = db.MongoDB.Collection("messages").InsertOne(ctx, msg); err != nil {
		log.Printf("Failed to insert group message: %v", err)
		sendWSError(senderIDStr, "消息发送失败")
		return
	}

	eventData := MessageEventData{
		ID:              msg.ID.Hex(),
		SenderID:        senderIDStr,
		GroupID:         payload.GroupID,
		Content:         payload.Content,
		SenderName:      sender.Nickname,
		SenderAvatar:    sender.Avatar,
		QuoteID:         payload.QuoteID,
		QuoteSenderName: payload.QuoteSenderName,
		QuoteContent:    payload.QuoteContent,
		CreatedAt:       msg.CreatedAt,
	}

	for _, memberID := range group.Members {
		publishUserEvent(memberID.Hex(), "message", eventData)
	}

	// Check group-level AI switch
	if group.AIEnabled != nil && !*group.AIEnabled {
		return
	}

	// Trigger AI if mentioned anywhere in message OR quoting an AI message
	if aiMember := findTriggeredAIMember(ctx, groupID, payload.Content, quoteID); aiMember != nil {
		if aiMember.Enabled != nil && !*aiMember.Enabled {
			return
		}
		go triggerAIResponse(group, *aiMember, sender, payload.Content)
	}
}

// findTriggeredAIMember matches @AI anywhere in text or when replying to an AI member's message.
func findTriggeredAIMember(ctx context.Context, groupID primitive.ObjectID, content string, quoteID *primitive.ObjectID) *models.AIMember {
	cur, err := db.MongoDB.Collection(db.CollAIMembers).Find(ctx, bson.M{"group_id": groupID})
	if err != nil {
		return nil
	}
	defer cur.Close(ctx)
	var aiList []models.AIMember
	if err := cur.All(ctx, &aiList); err != nil || len(aiList) == 0 {
		return nil
	}

	// 1. Mention match anywhere in content: "@<aiName>"
	for i := range aiList {
		if aiList[i].Name != "" && strings.Contains(content, "@"+aiList[i].Name) {
			return &aiList[i]
		}
	}

	// 2. Reply/quote follow-up match
	if quoteID != nil {
		var quoted models.Message
		if err := db.MongoDB.Collection("messages").FindOne(ctx, bson.M{"_id": *quoteID}).Decode(&quoted); err == nil {
			for i := range aiList {
				if aiList[i].UserID == quoted.SenderID {
					return &aiList[i]
				}
			}
		}
	}
	return nil
}

func triggerAIResponse(group models.Group, aiMember models.AIMember, sender models.User, originalMsg string) {
	groupIDStr := group.ID.Hex()
	ctx, cancel := context.WithTimeout(context.Background(), 120*time.Second)
	defer cancel()

	// Determine context size and model override (AI member > group > global env)
	contextLimit := int64(30)
	if group.AIContextSize > 0 {
		contextLimit = int64(group.AIContextSize)
	}
	if aiMember.ContextSize > 0 {
		contextLimit = int64(aiMember.ContextSize)
	}
	modelOverride := group.AIModel
	if strings.TrimSpace(aiMember.Model) != "" {
		modelOverride = aiMember.Model
	}

	recentMessages := utils.GetRecentGroupMessages(ctx, group.ID, contextLimit)
	chatMessages := utils.BuildChatMessages(
		aiMember.Name,
		aiMember.Personality,
		recentMessages,
		sender.Nickname,
		originalMsg,
		aiMember.UserID,
	)

	// Pre-allocate message ID for streaming updates
	streamMsgID := primitive.NewObjectID()
	createdAt := time.Now()
	for _, memberID := range group.Members {
		publishUserEvent(memberID.Hex(), "ai_stream_start", gin.H{
			"id":            streamMsgID.Hex(),
			"group_id":      groupIDStr,
			"sender_id":     aiMember.UserID.Hex(),
			"sender_name":   aiMember.Name,
			"sender_avatar": aiMember.Avatar,
			"created_at":    createdAt,
		})
	}

	// Stream deltas throttled lightly
	response, err := utils.CallOpenAIStream(ctx, chatMessages, modelOverride, func(delta string) {
		for _, memberID := range group.Members {
			publishUserEvent(memberID.Hex(), "ai_stream_delta", gin.H{
				"id":       streamMsgID.Hex(),
				"group_id": groupIDStr,
				"delta":    delta,
			})
		}
	})
	if err != nil {
		log.Printf("[AI] stream failed: %v", err)
		if response == "" {
			response = "抱歉，我暂时无法回复，请稍后再试。"
		}
	}
	if response == "" {
		response = "抱歉，我暂时无法回复（空响应）。"
	}

	aiMsg := models.Message{
		ID:           streamMsgID,
		SenderID:     aiMember.UserID,
		GroupID:      group.ID,
		Content:      response,
		IsRead:       false,
		SenderName:   aiMember.Name,
		SenderAvatar: aiMember.Avatar,
		CreatedAt:    createdAt,
	}
	if _, err := db.MongoDB.Collection("messages").InsertOne(ctx, aiMsg); err != nil {
		log.Printf("[AI] failed to save message: %v", err)
		return
	}

	eventData := MessageEventData{
		ID:           aiMsg.ID.Hex(),
		SenderID:     aiMember.UserID.Hex(),
		GroupID:      groupIDStr,
		Content:      response,
		SenderName:   aiMember.Name,
		SenderAvatar: aiMember.Avatar,
		CreatedAt:    aiMsg.CreatedAt,
	}
	for _, memberID := range group.Members {
		publishUserEvent(memberID.Hex(), "ai_stream_done", eventData)
		publishUserEvent(memberID.Hex(), "message", eventData)
	}
}

func subscribeUserMessages(client *Client) {
	pubsub := db.RedisClient.Subscribe(context.Background(), "user_messages:"+client.UserID)
	defer pubsub.Close()

	ch := pubsub.Channel()
	for {
		select {
		case <-client.done:
			return
		case msg, ok := <-ch:
			if !ok {
				return
			}
			if !GlobalHub.isClientActive(client) {
				return
			}
			client.trySend([]byte(msg.Payload))
		}
	}
}

// GetChats lists all recent chat sessions (batched lookups to avoid N+1).
func GetChats(c *gin.Context) {
	userIDStr := c.GetString("userID")
	userID, err := primitive.ObjectIDFromHex(userIDStr)
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "Invalid user ID"})
		return
	}

	ctx, cancel := context.WithTimeout(c.Request.Context(), 10*time.Second)
	defer cancel()

	pipeline := []bson.M{
		{
			"$match": bson.M{
				"group_id": bson.M{"$exists": false},
				"$or": []bson.M{
					{"sender_id": userID},
					{"receiver_id": userID},
				},
			},
		},
		{"$sort": bson.M{"created_at": -1}},
		{
			"$group": bson.M{
				"_id": bson.M{
					"$cond": []interface{}{
						bson.M{"$eq": []interface{}{"$sender_id", userID}},
						"$receiver_id",
						"$sender_id",
					},
				},
				"last_message":  bson.M{"$first": "$content"},
				"last_msg_time": bson.M{"$first": "$created_at"},
				"unread_count": bson.M{
					"$sum": bson.M{
						"$cond": []interface{}{
							bson.M{
								"$and": []bson.M{
									{"$eq": []interface{}{"$receiver_id", userID}},
									{"$eq": []interface{}{"$is_read", false}},
								},
							},
							1,
							0,
						},
					},
				},
			},
		},
	}

	cursor, err := db.MongoDB.Collection("messages").Aggregate(ctx, pipeline)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "Failed to aggregate chat sessions"})
		return
	}
	defer cursor.Close(ctx)

	type AggregatedChat struct {
		FriendID    primitive.ObjectID `bson:"_id"`
		LastMessage string             `bson:"last_message"`
		LastMsgTime time.Time          `bson:"last_msg_time"`
		UnreadCount int64              `bson:"unread_count"`
	}
	var rawChats []AggregatedChat
	if err = cursor.All(ctx, &rawChats); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "Failed to decode aggregated chats"})
		return
	}

	// Fetch groups
	var groups []models.Group
	if gCursor, err := db.MongoDB.Collection("groups").Find(ctx, bson.M{"members": userID}); err == nil {
		_ = gCursor.All(ctx, &groups)
		gCursor.Close(ctx)
	}

	// Batch load all needed user IDs and friend remarks
	userIDSet := make(map[primitive.ObjectID]bool)
	for _, rc := range rawChats {
		userIDSet[rc.FriendID] = true
	}
	for _, g := range groups {
		if g.Name == "" {
			limit := len(g.Members)
			if limit > 4 {
				limit = 4
			}
			for i := 0; i < limit; i++ {
				userIDSet[g.Members[i]] = true
			}
		}
	}
	userIDs := make([]primitive.ObjectID, 0, len(userIDSet))
	for id := range userIDSet {
		userIDs = append(userIDs, id)
	}
	userMap := make(map[primitive.ObjectID]models.User, len(userIDs))
	if len(userIDs) > 0 {
		if uCur, err := db.MongoDB.Collection("users").Find(ctx, bson.M{"_id": bson.M{"$in": userIDs}}); err == nil {
			var users []models.User
			if uCur.All(ctx, &users) == nil {
				for _, u := range users {
					userMap[u.ID] = u
				}
			}
			uCur.Close(ctx)
		}
	}
	remarkMap := make(map[primitive.ObjectID]string)
	if fCur, err := db.MongoDB.Collection("friends").Find(ctx, bson.M{"user_id": userID}); err == nil {
		var rels []models.Friend
		if fCur.All(ctx, &rels) == nil {
			for _, rel := range rels {
				remarkMap[rel.FriendID] = rel.Remark
			}
		}
		fCur.Close(ctx)
	}

	response := make([]models.ChatSession, 0, len(rawChats)+len(groups))
	for _, rc := range rawChats {
		if friend, ok := userMap[rc.FriendID]; ok {
			response = append(response, models.ChatSession{
				FriendID:     rc.FriendID.Hex(),
				FriendName:   friend.Nickname,
				FriendRemark: remarkMap[rc.FriendID],
				FriendAvatar: friend.Avatar,
				IsGroup:      false,
				LastMessage:  rc.LastMessage,
				LastMsgTime:  rc.LastMsgTime,
				UnreadCount:  rc.UnreadCount,
			})
		}
	}

	for _, g := range groups {
		var lastMsg models.Message
		err := db.MongoDB.Collection("messages").FindOne(
			ctx,
			bson.M{"group_id": g.ID},
			options.FindOne().SetSort(bson.M{"created_at": -1}),
		).Decode(&lastMsg)

		lastMessage := ""
		lastMsgTime := g.CreatedAt
		if err == nil {
			lastMessage = lastMsg.Content
			lastMsgTime = lastMsg.CreatedAt
		}

		gName := g.Name
		if gName == "" {
			var memberNames []string
			limit := len(g.Members)
			if limit > 4 {
				limit = 4
			}
			for i := 0; i < limit; i++ {
				if m, ok := userMap[g.Members[i]]; ok {
					memberNames = append(memberNames, m.Nickname)
				}
			}
			if len(memberNames) > 0 {
				gName = strings.Join(memberNames, ", ")
				if len(g.Members) > 4 {
					gName += "..."
				}
			} else {
				gName = "群聊"
			}
		}

		response = append(response, models.ChatSession{
			GroupID:     g.ID.Hex(),
			GroupName:   gName,
			GroupAvatar: g.Avatar,
			IsGroup:     true,
			LastMessage: lastMessage,
			LastMsgTime: lastMsgTime,
			UnreadCount: 0,
		})
	}

	sort.Slice(response, func(i, j int) bool {
		return response[i].LastMsgTime.After(response[j].LastMsgTime)
	})

	c.JSON(http.StatusOK, response)
}

// GetChatMessages retrieves conversation history with a specific friend.
func GetChatMessages(c *gin.Context) {
	friendIDStr := c.Param("friend_id")
	friendID, err := primitive.ObjectIDFromHex(friendIDStr)
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "Invalid friend ID"})
		return
	}

	userIDStr := c.GetString("userID")
	userID, _ := primitive.ObjectIDFromHex(userIDStr)

	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()

	var existingFriend models.Friend
	err = db.MongoDB.Collection("friends").FindOne(ctx, bson.M{"user_id": userID, "friend_id": friendID}).Decode(&existingFriend)
	if err != nil {
		c.JSON(http.StatusForbidden, gin.H{"error": "You are not friends with this user"})
		return
	}

	// Mark incoming messages as read and notify sender if any changed
	res, err := db.MongoDB.Collection("messages").UpdateMany(ctx, bson.M{
		"sender_id":   friendID,
		"receiver_id": userID,
		"is_read":     false,
	}, bson.M{"$set": bson.M{"is_read": true}})
	if err == nil && res.ModifiedCount > 0 {
		publishUserEvent(friendIDStr, "messages_read", gin.H{
			"reader_id": userIDStr,
			"read_at":   time.Now(),
		})
	}

	opts := options.Find().SetSort(bson.M{"created_at": 1})
	filter := bson.M{
		"$or": []bson.M{
			{"sender_id": userID, "receiver_id": friendID},
			{"sender_id": friendID, "receiver_id": userID},
		},
	}

	if sinceStr := c.Query("since"); sinceStr != "" {
		sinceTime, err := time.Parse(time.RFC3339, sinceStr)
		if err != nil {
			sinceTime, err = time.Parse(time.RFC3339Nano, sinceStr)
		}
		if err == nil {
			filter["created_at"] = bson.M{"$gt": sinceTime}
		}
	}

	cursor, err := db.MongoDB.Collection("messages").Find(ctx, filter, opts)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "Failed to fetch chat history"})
		return
	}
	defer cursor.Close(ctx)

	var dbMsgs []models.Message
	if err = cursor.All(ctx, &dbMsgs); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "Failed to decode messages"})
		return
	}

	userCache := make(map[primitive.ObjectID]models.User)
	response := make([]MessageEventData, 0, len(dbMsgs))
	for _, m := range dbMsgs {
		sName := m.SenderName
		sAvatar := m.SenderAvatar
		if sName == "" {
			u, exists := userCache[m.SenderID]
			if !exists {
				_ = db.MongoDB.Collection("users").FindOne(ctx, bson.M{"_id": m.SenderID}).Decode(&u)
				userCache[m.SenderID] = u
			}
			sName = u.Nickname
			sAvatar = u.Avatar
		}
		quoteIDStr := ""
		if m.QuoteID != nil {
			quoteIDStr = m.QuoteID.Hex()
		}
		response = append(response, MessageEventData{
			ID:              m.ID.Hex(),
			SenderID:        m.SenderID.Hex(),
			ReceiverID:      m.ReceiverID.Hex(),
			Content:         m.Content,
			SenderName:      sName,
			SenderAvatar:    sAvatar,
			IsRecalled:      m.IsRecalled,
			RecalledAt:      m.RecalledAt,
			IsEdited:        m.IsEdited,
			QuoteID:         quoteIDStr,
			QuoteSenderName: m.QuoteSenderName,
			QuoteContent:    m.QuoteContent,
			Reactions:       m.Reactions,
			CreatedAt:       m.CreatedAt,
		})
	}

	c.JSON(http.StatusOK, response)
}

func RecallMessage(c *gin.Context) {
	userIDStr := c.GetString("userID")
	userID, _ := primitive.ObjectIDFromHex(userIDStr)
	msgIDStr := c.Param("id")
	msgID, err := primitive.ObjectIDFromHex(msgIDStr)
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "Invalid message ID"})
		return
	}

	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()

	collection := db.MongoDB.Collection("messages")
	var msg models.Message
	err = collection.FindOne(ctx, bson.M{"_id": msgID}).Decode(&msg)
	if err == mongo.ErrNoDocuments {
		c.JSON(http.StatusNotFound, gin.H{"error": "Message not found"})
		return
	} else if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "Database error"})
		return
	}

	if msg.SenderID != userID {
		c.JSON(http.StatusForbidden, gin.H{"error": "You can only recall your own messages"})
		return
	}
	if time.Since(msg.CreatedAt) > 5*time.Minute {
		c.JSON(http.StatusBadRequest, gin.H{"error": "You can only recall messages sent within 5 minutes"})
		return
	}

	now := time.Now()
	if _, err = collection.UpdateOne(ctx, bson.M{"_id": msgID}, bson.M{"$set": bson.M{"is_recalled": true, "recalled_at": now}}); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "Failed to recall message"})
		return
	}

	eventData := gin.H{
		"message_id":  msgIDStr,
		"sender_id":   userIDStr,
		"receiver_id": msg.ReceiverID.Hex(),
		"group_id":    msg.GroupID.Hex(),
		"is_recalled": true,
		"recalled_at": now,
	}
	broadcastMessageEvent(ctx, msg, "message_recall", eventData, userIDStr)
	c.JSON(http.StatusOK, gin.H{"message": "Message recalled successfully"})
}

type EditMessageReq struct {
	Content string `json:"content" binding:"required"`
}

func EditMessage(c *gin.Context) {
	userIDStr := c.GetString("userID")
	userID, _ := primitive.ObjectIDFromHex(userIDStr)
	msgIDStr := c.Param("id")
	msgID, err := primitive.ObjectIDFromHex(msgIDStr)
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "Invalid message ID"})
		return
	}
	var req EditMessageReq
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}

	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()

	collection := db.MongoDB.Collection("messages")
	var msg models.Message
	err = collection.FindOne(ctx, bson.M{"_id": msgID}).Decode(&msg)
	if err == mongo.ErrNoDocuments {
		c.JSON(http.StatusNotFound, gin.H{"error": "Message not found"})
		return
	} else if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "Database error"})
		return
	}
	if msg.SenderID != userID {
		c.JSON(http.StatusForbidden, gin.H{"error": "You can only edit your own messages"})
		return
	}
	if msg.IsRecalled {
		c.JSON(http.StatusBadRequest, gin.H{"error": "Cannot edit recalled messages"})
		return
	}

	now := time.Now()
	if _, err = collection.UpdateOne(ctx, bson.M{"_id": msgID}, bson.M{"$set": bson.M{"content": req.Content, "is_edited": true, "updated_at": now}}); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "Failed to edit message"})
		return
	}

	eventData := gin.H{
		"message_id":  msgIDStr,
		"content":     req.Content,
		"sender_id":   userIDStr,
		"receiver_id": msg.ReceiverID.Hex(),
		"group_id":    msg.GroupID.Hex(),
		"is_edited":   true,
	}
	broadcastMessageEvent(ctx, msg, "message_edit", eventData, userIDStr)
	c.JSON(http.StatusOK, gin.H{"message": "Message edited successfully"})
}

// ToggleMessageReaction adds or removes an emoji reaction on a message and broadcasts the update.
func ToggleMessageReaction(c *gin.Context) {
	userIDStr := c.GetString("userID")
	userID, _ := primitive.ObjectIDFromHex(userIDStr)
	msgIDStr := c.Param("id")
	msgID, err := primitive.ObjectIDFromHex(msgIDStr)
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "无效的消息 ID"})
		return
	}
	var req struct {
		Emoji string `json:"emoji" binding:"required,max=16"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}
	emoji := strings.TrimSpace(req.Emoji)

	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()

	var msg models.Message
	if err := db.MongoDB.Collection("messages").FindOne(ctx, bson.M{"_id": msgID}).Decode(&msg); err != nil {
		c.JSON(http.StatusNotFound, gin.H{"error": "消息不存在"})
		return
	}
	// Permission check
	if msg.GroupID != primitive.NilObjectID {
		cnt, _ := db.MongoDB.Collection("groups").CountDocuments(ctx, bson.M{"_id": msg.GroupID, "members": userID})
		if cnt == 0 {
			c.JSON(http.StatusForbidden, gin.H{"error": "无权操作该消息"})
			return
		}
	} else if msg.SenderID != userID && msg.ReceiverID != userID {
		c.JSON(http.StatusForbidden, gin.H{"error": "无权操作该消息"})
		return
	}

	reactions := msg.Reactions
	if reactions == nil {
		reactions = make(map[string][]string)
	}
	users := reactions[emoji]
	found := -1
	for i, uid := range users {
		if uid == userIDStr {
			found = i
			break
		}
	}
	if found >= 0 {
		users = append(users[:found], users[found+1:]...)
		if len(users) == 0 {
			delete(reactions, emoji)
		} else {
			reactions[emoji] = users
		}
	} else {
		reactions[emoji] = append(users, userIDStr)
	}

	_, err = db.MongoDB.Collection("messages").UpdateOne(ctx, bson.M{"_id": msgID}, bson.M{"$set": bson.M{"reactions": reactions}})
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "更新表情回应失败"})
		return
	}

	eventData := gin.H{
		"message_id":  msgIDStr,
		"receiver_id": msg.ReceiverID.Hex(),
		"group_id":    msg.GroupID.Hex(),
		"reactions":   reactions,
	}
	broadcastMessageEvent(ctx, msg, "message_reaction", eventData, userIDStr)
	c.JSON(http.StatusOK, gin.H{"reactions": reactions})
}

func broadcastMessageEvent(ctx context.Context, msg models.Message, event string, data interface{}, fallbackUserID string) {
	if msg.GroupID != primitive.NilObjectID {
		var group models.Group
		if err := db.MongoDB.Collection("groups").FindOne(ctx, bson.M{"_id": msg.GroupID}).Decode(&group); err == nil {
			for _, mID := range group.Members {
				publishUserEvent(mID.Hex(), event, data)
			}
		}
		return
	}
	publishUserEvent(msg.ReceiverID.Hex(), event, data)
	publishUserEvent(fallbackUserID, event, data)
}
