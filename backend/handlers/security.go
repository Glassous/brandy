package handlers

import (
	"context"
	"net/http"
	"strings"
	"time"

	"brandybackend/db"
	"brandybackend/middleware"
	"brandybackend/models"

	"github.com/gin-gonic/gin"
	"github.com/google/uuid"
	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/bson/primitive"
	"go.mongodb.org/mongo-driver/mongo/options"
)

// RecordSystemAuditLog writes an audit entry asynchronously so it never blocks request latency.
func RecordSystemAuditLog(actorID, actorName, action, targetType, targetID, details, ip, severity string) {
	if db.MongoDB == nil {
		return
	}
	if severity == "" {
		severity = "info"
	}
	entry := models.SystemAuditLog{
		ID:         primitive.NewObjectID(),
		ActorID:    actorID,
		ActorName:  actorName,
		Action:     action,
		TargetType: targetType,
		TargetID:   targetID,
		Details:    details,
		IP:         ip,
		Severity:   severity,
		CreatedAt:  time.Now(),
	}
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		_, _ = db.MongoDB.Collection(db.CollSystemAuditLog).InsertOne(ctx, entry)
	}()
}

// inferDeviceName extracts a concise human-readable device name from User-Agent.
func inferDeviceName(ua string) string {
	l := strings.ToLower(ua)
	switch {
	case strings.Contains(l, "android"):
		return "Android 客户端"
	case strings.Contains(l, "iphone") || strings.Contains(l, "ipad"):
		return "iOS 设备"
	case strings.Contains(l, "brandydesktop") || strings.Contains(l, "electron") || strings.Contains(l, "mygo"):
		return "Brandy 桌面端"
	case strings.Contains(l, "edg/"):
		return "Edge 浏览器"
	case strings.Contains(l, "chrome/"):
		return "Chrome 浏览器"
	case strings.Contains(l, "firefox/"):
		return "Firefox 浏览器"
	case strings.Contains(l, "safari/"):
		return "Safari 浏览器"
	case ua == "":
		return "未知设备"
	default:
		return "Web/API 客户端"
	}
}

// IssueSessionToken creates a tracked UserSession, detects new-IP login anomalies, and signs a JWT.
func IssueSessionToken(ctx context.Context, c *gin.Context, user *models.User, method string) (string, string, error) {
	sid := uuid.NewString()
	now := time.Now()
	ip := ""
	ua := ""
	if c != nil {
		ip = c.ClientIP()
		ua = c.GetHeader("User-Agent")
	}

	// Anomaly detection: check if this IP has ever been seen for this user
	if db.MongoDB != nil && ip != "" && method != "register" {
		prevCount, err := db.MongoDB.Collection(db.CollUserSessions).CountDocuments(ctx, bson.M{"user_id": user.ID})
		if err == nil && prevCount > 0 {
			sameIPCount, err2 := db.MongoDB.Collection(db.CollUserSessions).CountDocuments(ctx, bson.M{"user_id": user.ID, "ip": ip})
			if err2 == nil && sameIPCount == 0 {
				RecordSystemAuditLog(
					user.ID.Hex(),
					user.Username,
					"login_new_ip",
					"user",
					user.ID.Hex(),
					"检测到新 IP 登录 ("+inferDeviceName(ua)+")",
					ip,
					"warning",
				)
			}
		}
	}

	session := models.UserSession{
		ID:         primitive.NewObjectID(),
		SessionID:  sid,
		UserID:     user.ID,
		DeviceName: inferDeviceName(ua),
		UserAgent:  ua,
		IP:         ip,
		Method:     method,
		IsRevoked:  false,
		LastSeenAt: now,
		ExpiresAt:  now.Add(30 * 24 * time.Hour),
		CreatedAt:  now,
	}
	if db.MongoDB != nil {
		_, _ = db.MongoDB.Collection(db.CollUserSessions).InsertOne(ctx, session)
	}

	token, err := middleware.GenerateTokenWithSession(user.ID.Hex(), sid, user.TokenVersion)
	return token, sid, err
}

// GetUserSessions lists active login sessions for the current user.
func GetUserSessions(c *gin.Context) {
	userID, err := primitive.ObjectIDFromHex(c.GetString("userID"))
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "无效的用户 ID"})
		return
	}
	currentSID := c.GetString("sessionID")

	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()

	opts := options.Find().SetSort(bson.D{{Key: "last_seen_at", Value: -1}}).SetLimit(50)
	cur, err := db.MongoDB.Collection(db.CollUserSessions).Find(ctx, bson.M{
		"user_id":    userID,
		"is_revoked": bson.M{"$ne": true},
		"expires_at": bson.M{"$gt": time.Now()},
	}, opts)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "查询会话失败"})
		return
	}
	defer cur.Close(ctx)

	var sessions []models.UserSession
	if err := cur.All(ctx, &sessions); err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "解析会话失败"})
		return
	}

	type sessionItem struct {
		SessionID  string    `json:"session_id"`
		DeviceName string    `json:"device_name"`
		IP         string    `json:"ip"`
		Method     string    `json:"method"`
		IsCurrent  bool      `json:"is_current"`
		LastSeenAt time.Time `json:"last_seen_at"`
		ExpiresAt  time.Time `json:"expires_at"`
		CreatedAt  time.Time `json:"created_at"`
	}
	out := make([]sessionItem, 0, len(sessions))
	for _, s := range sessions {
		out = append(out, sessionItem{
			SessionID:  s.SessionID,
			DeviceName: s.DeviceName,
			IP:         s.IP,
			Method:     s.Method,
			IsCurrent:  currentSID != "" && s.SessionID == currentSID,
			LastSeenAt: s.LastSeenAt,
			ExpiresAt:  s.ExpiresAt,
			CreatedAt:  s.CreatedAt,
		})
	}
	c.JSON(http.StatusOK, gin.H{"sessions": out})
}

// RevokeUserSession revokes a single login session immediately.
func RevokeUserSession(c *gin.Context) {
	userID, err := primitive.ObjectIDFromHex(c.GetString("userID"))
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "无效的用户 ID"})
		return
	}
	sid := strings.TrimSpace(c.Param("sid"))
	if sid == "" {
		c.JSON(http.StatusBadRequest, gin.H{"error": "缺少会话 ID"})
		return
	}

	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()

	res, err := db.MongoDB.Collection(db.CollUserSessions).UpdateOne(
		ctx,
		bson.M{"session_id": sid, "user_id": userID},
		bson.M{"$set": bson.M{"is_revoked": true}},
	)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "吊销会话失败"})
		return
	}
	if res.MatchedCount == 0 {
		c.JSON(http.StatusNotFound, gin.H{"error": "会话不存在"})
		return
	}
	if db.RedisClient != nil {
		_ = db.RedisClient.Set(ctx, "revoked_sid:"+sid, "1", 31*24*time.Hour).Err()
	}
	c.JSON(http.StatusOK, gin.H{"message": "已下线该设备"})
}

// RevokeOtherSessions revokes all sessions except the current one by bumping token_version.
func RevokeOtherSessions(c *gin.Context) {
	userID, err := primitive.ObjectIDFromHex(c.GetString("userID"))
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "无效的用户 ID"})
		return
	}
	currentSID := c.GetString("sessionID")

	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()

	// Find all other active sessions to blacklist in Redis immediately
	cur, err := db.MongoDB.Collection(db.CollUserSessions).Find(ctx, bson.M{
		"user_id":    userID,
		"is_revoked": bson.M{"$ne": true},
		"session_id": bson.M{"$ne": currentSID},
	})
	var count int64
	if err == nil {
		var others []models.UserSession
		if cur.All(ctx, &others) == nil && db.RedisClient != nil {
			for _, s := range others {
				_ = db.RedisClient.Set(ctx, "revoked_sid:"+s.SessionID, "1", 31*24*time.Hour).Err()
			}
		}
		cur.Close(ctx)
	}
	res, err := db.MongoDB.Collection(db.CollUserSessions).UpdateMany(
		ctx,
		bson.M{"user_id": userID, "session_id": bson.M{"$ne": currentSID}, "is_revoked": bson.M{"$ne": true}},
		bson.M{"$set": bson.M{"is_revoked": true}},
	)
	if err == nil {
		count = res.ModifiedCount
	}

	RecordSystemAuditLog(userID.Hex(), "", "revoke_other_sessions", "user", userID.Hex(), "用户主动下线了其他所有设备", c.ClientIP(), "info")
	c.JSON(http.StatusOK, gin.H{"message": "已下线其他所有设备", "revoked_count": count})
}

// BumpUserTokenVersion increments token_version and updates Redis cache so all prior JWTs become invalid.
func BumpUserTokenVersion(ctx context.Context, userID primitive.ObjectID) error {
	var updated struct {
		TokenVersion int `bson:"token_version"`
	}
	opts := options.FindOneAndUpdate().SetReturnDocument(options.After)
	err := db.MongoDB.Collection(db.CollUsers).FindOneAndUpdate(
		ctx,
		bson.M{"_id": userID},
		bson.M{"$inc": bson.M{"token_version": 1}},
		opts,
	).Decode(&updated)
	if err != nil {
		return err
	}
	if db.RedisClient != nil {
		_ = db.RedisClient.Set(ctx, "user_tv:"+userID.Hex(), updated.TokenVersion, 5*time.Minute).Err()
	}
	_, _ = db.MongoDB.Collection(db.CollUserSessions).UpdateMany(
		ctx,
		bson.M{"user_id": userID, "is_revoked": bson.M{"$ne": true}},
		bson.M{"$set": bson.M{"is_revoked": true}},
	)
	return nil
}

// CreateWSTicket issues a short-lived single-use ticket for WebSocket authentication (never puts JWT in URL).
func CreateWSTicket(c *gin.Context) {
	if db.RedisClient == nil {
		c.JSON(http.StatusServiceUnavailable, gin.H{"error": "服务暂不可用"})
		return
	}
	ticket := uuid.NewString()
	userID := c.GetString("userID")
	if err := db.RedisClient.Set(c.Request.Context(), "ws_ticket:"+ticket, userID, 30*time.Second).Err(); err != nil {
		c.JSON(http.StatusServiceUnavailable, gin.H{"error": "生成连接凭证失败"})
		return
	}
	c.Header("Cache-Control", "no-store")
	c.JSON(http.StatusOK, gin.H{"ticket": ticket, "expires_in": 30})
}

// GetUserPreferences returns cloud-synced chat & theme preferences.
func GetUserPreferences(c *gin.Context) {
	userID, err := primitive.ObjectIDFromHex(c.GetString("userID"))
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "无效的用户 ID"})
		return
	}
	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()

	var prefs models.UserPreferences
	err = db.MongoDB.Collection(db.CollUserPrefs).FindOne(ctx, bson.M{"user_id": userID}).Decode(&prefs)
	if err != nil {
		c.JSON(http.StatusOK, gin.H{
			"pinned_chats": []string{},
			"hidden_chats": []string{},
			"muted_chats":  []string{},
			"theme":        gin.H{},
		})
		return
	}
	if prefs.PinnedChats == nil {
		prefs.PinnedChats = []string{}
	}
	if prefs.HiddenChats == nil {
		prefs.HiddenChats = []string{}
	}
	if prefs.MutedChats == nil {
		prefs.MutedChats = []string{}
	}
	c.JSON(http.StatusOK, prefs)
}

// UpdateUserPreferences upserts cloud-synced chat & theme preferences.
func UpdateUserPreferences(c *gin.Context) {
	userID, err := primitive.ObjectIDFromHex(c.GetString("userID"))
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "无效的用户 ID"})
		return
	}
	var req struct {
		PinnedChats *[]string              `json:"pinned_chats"`
		HiddenChats *[]string              `json:"hidden_chats"`
		MutedChats  *[]string              `json:"muted_chats"`
		Theme       map[string]interface{} `json:"theme"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": err.Error()})
		return
	}

	setFields := bson.M{"updated_at": time.Now()}
	if req.PinnedChats != nil {
		setFields["pinned_chats"] = *req.PinnedChats
	}
	if req.HiddenChats != nil {
		setFields["hidden_chats"] = *req.HiddenChats
	}
	if req.MutedChats != nil {
		setFields["muted_chats"] = *req.MutedChats
	}
	if req.Theme != nil {
		setFields["theme"] = req.Theme
	}

	ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
	defer cancel()

	opts := options.Update().SetUpsert(true)
	_, err = db.MongoDB.Collection(db.CollUserPrefs).UpdateOne(
		ctx,
		bson.M{"user_id": userID},
		bson.M{"$set": setFields, "$setOnInsert": bson.M{"user_id": userID}},
		opts,
	)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": "保存偏好设置失败"})
		return
	}
	c.JSON(http.StatusOK, gin.H{"message": "偏好设置已同步"})
}
