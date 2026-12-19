package handlers

import (
	"context"
	"crypto/ecdh"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha1"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"net/http"
	"os"
	"strings"
	"sync/atomic"
	"time"

	"brandybackend/db"

	"github.com/gin-gonic/gin"
	"github.com/go-redis/redis/v8"
	"github.com/google/uuid"
	"github.com/gorilla/websocket"
	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/bson/primitive"
)

// Separate from the chat hub: closing one device must not evict another.
const transferPrefix = "transfer:v1:"

type transferPeer struct {
	User   string `json:"user"`
	Device string `json:"device"`
	Name   string `json:"name"`
	Key    string `json:"key"`
	Relay  bool   `json:"relay,omitempty"`
}

func (p transferPeer) address() string { return p.User + "/" + p.Device }

type transferSession struct {
	Sender, Receiver transferPeer
	Targets          []transferPeer
	State            string
}
type transferEvent struct {
	Type    string            `json:"type"`
	Name    string            `json:"name,omitempty"`
	ID      string            `json:"id"`
	Target  string            `json:"target"`
	Device  string            `json:"device"`
	Payload json.RawMessage   `json:"payload"`
	Boxes   map[string]string `json:"boxes"`
}
type transferHub struct {
	r       *redis.Client
	friends func(context.Context, string, string) bool
}

func mutuallyConnected(ctx context.Context, a, b string) bool {
	x, e := primitive.ObjectIDFromHex(a)
	if e != nil {
		return false
	}
	y, e := primitive.ObjectIDFromHex(b)
	if e != nil {
		return false
	}
	for _, pair := range [][2]primitive.ObjectID{{x, y}, {y, x}} {
		if db.MongoDB.Collection(db.CollFriends).FindOne(ctx, bson.M{"user_id": pair[0], "friend_id": pair[1]}).Err() != nil {
			return false
		}
	}
	return true
}

// Single-use ticket is sent in the first frame, never in the access log.
func TransferTicket(c *gin.Context) {
	if os.Getenv("TRANSFER_ENABLED") == "false" {
		c.AbortWithStatus(http.StatusServiceUnavailable)
		return
	}
	t := uuid.NewString()
	if db.RedisClient.Set(c.Request.Context(), transferPrefix+"ticket:"+t, c.GetString("userID"), 30*time.Second).Err() != nil {
		c.AbortWithStatus(503)
		return
	}
	c.Header("Cache-Control", "no-store")
	c.JSON(200, gin.H{"ticket": t})
}
func TransferSocket(c *gin.Context) {
	h := transferHub{db.RedisClient, mutuallyConnected}
	h.socket(c.Writer, c.Request)
}

var consumeTicket = redis.NewScript("local v=redis.call('GET',KEYS[1]); if v then redis.call('DEL',KEYS[1]) end; return v")
var replaceTransfer = redis.NewScript("if redis.call('GET',KEYS[1])==ARGV[1] then redis.call('SET',KEYS[1],ARGV[2],'EX',ARGV[3]);return 1 end;return 0")
var removeConnection = redis.NewScript("if redis.call('GET',KEYS[1])==ARGV[1] then return redis.call('DEL',KEYS[1]) end; return 0")

func (h transferHub) socket(w http.ResponseWriter, r *http.Request) {
	// No cookie authentication. A fresh bearer-authenticated ticket is mandatory even on a same-origin upgrade.
	ws, err := upgrader.Upgrade(w, r, nil)
	if err != nil {
		return
	}
	defer ws.Close()
	ctx, cancel := context.WithCancel(r.Context())
	defer cancel()
	ws.SetReadLimit(512 * 1024)
	ws.SetPongHandler(func(string) error { return ws.SetReadDeadline(time.Now().Add(55 * time.Second)) })
	ws.SetReadDeadline(time.Now().Add(8 * time.Second))
	var hello struct {
		Ticket, Device, Name, Key, Platform string
		Relay                               bool
	}
	if ws.ReadJSON(&hello) != nil || uuid.Validate(hello.Ticket) != nil || uuid.Validate(hello.Device) != nil || len(hello.Key) > 180 || len(hello.Name) > 96 {
		return
	}
	keyBytes, err := base64.StdEncoding.DecodeString(hello.Key)
	if err != nil {
		return
	}
	if _, err = ecdh.P256().NewPublicKey(keyBytes); err != nil {
		return
	}
	uid, err := consumeTicket.Run(ctx, h.r, []string{transferPrefix + "ticket:" + hello.Ticket}).Text()
	if err != nil || uid == "" {
		return
	}
	relay := hello.Relay && os.Getenv("TRANSFER_WS_RELAY") != "false"
	p := transferPeer{uid, hello.Device, hello.Name, hello.Key, relay}
	var name atomic.Value
	name.Store(p.Name)
	id := p.address()
	channel := transferPrefix + "push:" + id
	sub := h.r.Subscribe(ctx, channel)
	defer sub.Close()
	if _, err = sub.Receive(ctx); err != nil {
		return
	}
	events := sub.Channel()
	lease := transferPrefix + "lease:" + id
	owner := uuid.NewString()
	if h.r.Set(ctx, lease, owner, 45*time.Second).Err() != nil {
		return
	}
	defer func() {
		cleanup, stop := context.WithTimeout(context.Background(), 2*time.Second)
		defer stop()
		removeConnection.Run(cleanup, h.r, []string{lease}, owner)
	}()
	publish := func() bool {
		if h.r.Get(ctx, lease).Val() != owner {
			return false
		}
		h.r.Expire(ctx, lease, 45*time.Second)
		current := p
		current.Name = name.Load().(string)
		raw, _ := json.Marshal(current)
		h.r.HSet(ctx, transferPrefix+"list:"+uid, p.Device, raw)
		h.r.Expire(ctx, transferPrefix+"list:"+uid, time.Hour)
		return true
	}
	if !publish() {
		return
	}
	welcome := gin.H{"type": "hello", "user": uid, "ice": transferICE("", false), "relay": relay}
	if hello.Platform == "desktop" || hello.Platform == "android" {
		// Short-lived account-scoped LAN capability. Rotation never extends an old key.
		key := transferPrefix + "lan:" + uid
		data := make([]byte, 32)
		if _, err = rand.Read(data); err != nil {
			return
		}
		h.r.SetNX(ctx, key, base64.StdEncoding.EncodeToString(data), 7*24*time.Hour)
		secret, err := h.r.Get(ctx, key).Result()
		ttl := h.r.TTL(ctx, key).Val()
		if err == nil && ttl > 0 {
			welcome["lan"] = gin.H{"secret": secret, "expires": time.Now().Add(ttl).UnixMilli()}
		}
	}
	if ws.WriteJSON(welcome) != nil {
		return
	}
	go func() {
		defer cancel()
		pipe := relayPipe{hub: h, peer: p}
		for {
			ws.SetReadDeadline(time.Now().Add(55 * time.Second))
			kind, data, err := ws.ReadMessage()
			if err != nil {
				return
			}
			if h.r.Get(ctx, lease).Val() != owner {
				return
			}
			if kind == websocket.BinaryMessage {
				if !relay || !pipe.forward(ctx, data) {
					return
				}
				continue
			}
			var e transferEvent
			if json.Unmarshal(data, &e) != nil {
				return
			}
			if e.Type == "ping" {
				continue
			}
			if len(e.Payload) > 65536 || len(e.Boxes) > 32 {
				return
			}
			counter := transferPrefix + "rate:" + uid
			count, err := h.r.Incr(ctx, counter).Result()
			if count == 1 {
				h.r.Expire(ctx, counter, time.Minute)
			}
			if err != nil || count > 600 {
				return
			}
			if e.Type == "rename" {
				if len(e.Name) > 0 && len(e.Name) <= 96 {
					name.Store(e.Name)
					if !publish() {
						return
					}
				}
				continue
			}
			current := p
			current.Name = name.Load().(string)
			h.handle(ctx, current, e)
		}
	}()
	ticker := time.NewTicker(15 * time.Second)
	defer ticker.Stop()
	expiry := time.NewTimer(12 * time.Hour)
	defer expiry.Stop()
	for {
		select {
		case <-expiry.C:
			return
		case <-ctx.Done():
			return
		case <-ticker.C:
			if !publish() {
				return
			}
			if ws.WriteControl(websocket.PingMessage, nil, time.Now().Add(4*time.Second)) != nil {
				return
			}
		case msg, ok := <-events:
			if !ok {
				return
			}
			ws.SetWriteDeadline(time.Now().Add(5 * time.Second))
			mode, payload := websocket.TextMessage, msg.Payload
			if strings.HasPrefix(payload, relayPrefix) {
				mode, payload = websocket.BinaryMessage, payload[len(relayPrefix):]
			}
			if ws.WriteMessage(mode, []byte(payload)) != nil {
				return
			}
		}
	}
}

func transferICE(session string, relay bool) []gin.H {
	var out = []gin.H{}
	if stun := os.Getenv("TRANSFER_STUN_URL"); stun != "" {
		out = append(out, gin.H{"urls": strings.Split(stun, ",")})
	}
	secret, urls := os.Getenv("TRANSFER_TURN_SECRET"), os.Getenv("TRANSFER_TURN_URLS")
	if relay && urls != "" && secret != "" {
		user := fmt.Sprintf("%d:%s", time.Now().Add(time.Hour).Unix(), session)
		// coturn REST credentials use the HMAC-SHA1 wire format.
		mac := hmac.New(sha1.New, []byte(secret))
		mac.Write([]byte(user))
		out = append(out, gin.H{"urls": strings.Split(urls, ","), "username": user, "credential": base64.StdEncoding.EncodeToString(mac.Sum(nil))})
	}
	return out
}
func (h transferHub) peers(ctx context.Context, user string) []transferPeer {
	list := []transferPeer{}
	key := transferPrefix + "list:" + user
	for d, v := range h.r.HGetAll(ctx, key).Val() {
		var p transferPeer
		if json.Unmarshal([]byte(v), &p) != nil {
			continue
		}
		if h.r.Exists(ctx, transferPrefix+"lease:"+p.address()).Val() == 0 {
			h.r.HDel(ctx, key, d)
			continue
		}
		list = append(list, p)
	}
	return list
}
func (h transferHub) push(ctx context.Context, p transferPeer, msg gin.H) {
	b, _ := json.Marshal(msg)
	h.r.Publish(ctx, transferPrefix+"push:"+p.address(), b)
}
func containsPeer(peers []transferPeer, p transferPeer) bool {
	for _, v := range peers {
		if v.address() == p.address() && v.Key == p.Key {
			return true
		}
	}
	return false
}

func (h transferHub) handle(ctx context.Context, p transferPeer, e transferEvent) {
	fail := func(reason string) { h.push(ctx, p, gin.H{"type": "error", "id": e.ID, "reason": reason}) }
	if e.Type == "list" || e.Type == "invite" {
		if e.Type == "invite" {
			counter := transferPrefix + "invites:" + p.User
			n, err := h.r.Incr(ctx, counter).Result()
			if n == 1 {
				h.r.Expire(ctx, counter, time.Minute)
			}
			if err != nil || n > 30 {
				fail("发送邀请过于频繁，请稍后重试")
				return
			}
		}
		if _, err := primitive.ObjectIDFromHex(e.Target); err != nil {
			return
		}
		self := e.Target == p.User
		if !self && !h.friends(ctx, p.User, e.Target) {
			fail("仅支持好友")
			return
		}
		var peers = []transferPeer{}
		for _, v := range h.peers(ctx, e.Target) {
			if v.address() == p.address() || self && e.Device != "" && v.Device != e.Device {
				continue
			}
			if e.Type == "invite" && e.Boxes[v.Device] == "" {
				continue
			}
			if !self {
				v.Name = ""
			}
			peers = append(peers, v)
		}
		if e.Type == "list" {
			h.push(ctx, p, gin.H{"type": "list", "target": e.Target, "peers": peers})
			return
		}
		if len(peers) == 0 {
			fail("对方离线或未就绪")
			return
		}
		if uuid.Validate(e.ID) != nil || self && len(peers) != 1 {
			return
		}
		s := transferSession{Sender: p, Targets: peers, State: "pending"}
		raw, _ := json.Marshal(s)
		if !h.r.SetNX(ctx, transferPrefix+"session:"+e.ID, raw, 90*time.Second).Val() {
			fail("重复邀请")
			return
		}
		for _, v := range peers {
			from := p
			if !self {
				from.Name = ""
			}
			h.push(ctx, v, gin.H{"type": "invite", "id": e.ID, "from": from, "box": e.Boxes[v.Device]})
		}
		return
	}
	if uuid.Validate(e.ID) != nil {
		return
	}
	key := transferPrefix + "session:" + e.ID
	raw, err := h.r.Get(ctx, key).Result()
	var s transferSession
	if err != nil || json.Unmarshal([]byte(raw), &s) != nil {
		fail("邀请已失效")
		return
	}
	sender := p.address() == s.Sender.address() && p.Key == s.Sender.Key
	if !sender && !containsPeer(s.Targets, p) {
		return
	}
	other := s.Sender
	if sender {
		other = s.Receiver
	}
	update := func(state string, ttl int) bool {
		s.State = state
		next, _ := json.Marshal(s)
		return replaceTransfer.Run(ctx, h.r, []string{key}, raw, next, ttl).Val() == int64(1)
	}
	if s.State == "pending" {
		if sender && e.Type != "cancel" || !sender && e.Type != "accept" && e.Type != "reject" {
			return
		}
		if e.Type == "accept" {
			if p.User != other.User && !h.friends(ctx, p.User, other.User) {
				fail("好友关系已解除")
				return
			}
			if h.r.Exists(ctx, transferPrefix+"lease:"+other.address()).Val() == 0 {
				fail("发送设备已离线")
				return
			}
			s.Receiver = p
			if !update("active", 604800) {
				fail("已在其他设备处理")
				return
			}
			for _, v := range []transferPeer{p, other} {
				peer := p
				if v.address() == p.address() {
					peer = other
				}
				if peer.User != v.User {
					peer.Name = ""
				}
				h.push(ctx, v, gin.H{"type": "accepted", "id": e.ID, "from": peer, "ice": transferICE(e.ID, true)})
			}
		} else {
			if !update(e.Type, 90) {
				return
			}
			if !sender {
				h.push(ctx, other, gin.H{"type": e.Type, "id": e.ID})
			}
		}
		for _, v := range s.Targets {
			if v.address() != p.address() {
				h.push(ctx, v, gin.H{"type": "closed", "id": e.ID})
			}
		}
		return
	}
	if !sender && (s.Receiver.address() != p.address() || s.Receiver.Key != p.Key) {
		fail("已在其他设备处理")
		return
	}
	if s.State != "active" {
		h.push(ctx, p, gin.H{"type": s.State, "id": e.ID})
		return
	}
	switch e.Type {
	case "credentials":
		if p.User != other.User && !h.friends(ctx, p.User, other.User) {
			fail("好友关系已解除")
			return
		}
		h.push(ctx, p, gin.H{"type": "credentials", "id": e.ID, "ice": transferICE(e.ID, true)})
		return
	case "signal", "resume":
		if p.User != other.User && !h.friends(ctx, p.User, other.User) {
			fail("好友关系已解除")
			return
		}
	case "pause":
	case "cancel", "done":
		if e.Type == "done" && sender {
			return
		}
		if !update(e.Type, 604800) {
			return
		}
	default:
		return
	}
	h.push(ctx, other, gin.H{"type": e.Type, "id": e.ID, "payload": e.Payload})
}
