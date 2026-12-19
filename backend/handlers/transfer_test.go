package handlers

import (
	"context"
	"crypto/ecdh"
	"crypto/rand"
	"encoding/base64"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"
	"time"

	"brandybackend/db"
	"brandybackend/middleware"
	"github.com/alicebob/miniredis/v2"
	"github.com/gin-gonic/gin"
	"github.com/go-redis/redis/v8"
	"github.com/google/uuid"
	"github.com/gorilla/websocket"
)

func transferTestHub(t *testing.T) transferHub {
	m := miniredis.RunT(t)
	r := redis.NewClient(&redis.Options{Addr: m.Addr()})
	t.Cleanup(func() { r.Close() })
	return transferHub{r, func(_ context.Context, a, b string) bool { return a != b }}
}

func TestTransferFirstAccept(t *testing.T) {
	h := transferTestHub(t)
	ctx := context.Background()
	a := transferPeer{"aaaaaaaaaaaaaaaaaaaaaaaa", uuid.NewString(), "A", "k"}
	b := transferPeer{"bbbbbbbbbbbbbbbbbbbbbbbb", uuid.NewString(), "B", "k"}
	c := b
	c.Device = uuid.NewString()
	for _, p := range []transferPeer{a, b, c} {
		raw, _ := json.Marshal(p)
		h.r.HSet(ctx, transferPrefix+"list:"+p.User, p.Device, raw)
		h.r.Set(ctx, transferPrefix+"lease:"+p.address(), "connected", time.Minute)
	}
	id := uuid.NewString()
	e := transferEvent{ID: id, Type: "invite", Target: b.User, Boxes: map[string]string{b.Device: "a", c.Device: "b"}}
	key := transferPrefix + "session:" + id
	denied := h
	denied.friends = func(context.Context, string, string) bool { return false }
	denied.handle(ctx, a, e)
	if h.r.Exists(ctx, key).Val() != 0 {
		t.Fatal("non-friend invited")
	}
	h.handle(ctx, a, e)
	attacker := b
	attacker.Device = uuid.NewString()
	accept := transferEvent{ID: id, Type: "accept"}
	h.handle(ctx, attacker, accept)
	if h.r.TTL(ctx, key).Val() != 90*time.Second {
		t.Fatal("invalid pending invitation")
	}
	var wg sync.WaitGroup
	for _, p := range []transferPeer{b, c} {
		wg.Add(1)
		go func(p transferPeer) { defer wg.Done(); h.handle(ctx, p, accept) }(p)
	}
	wg.Wait()
	var s transferSession
	if err := json.Unmarshal([]byte(h.r.Get(ctx, key).Val()), &s); err != nil || s.State != "active" || (s.Receiver != b && s.Receiver != c) {
		t.Fatalf("no winner: %+v %v", s, err)
	}
	loser := c
	if s.Receiver == c {
		loser = b
	}
	h.handle(ctx, loser, transferEvent{ID: id, Type: "cancel"})
	if h.r.Get(ctx, key).Val() == "" {
		t.Fatal("loser deleted session")
	}
	h.handle(ctx, s.Receiver, transferEvent{ID: id, Type: "done"})
	json.Unmarshal([]byte(h.r.Get(ctx, key).Val()), &s)
	if s.State != "done" {
		t.Fatal("completion not recorded")
	}
}

func TestTransferTicket(t *testing.T) {
	h := transferTestHub(t)
	ctx := context.Background()
	h.r.Set(ctx, "k", "v", time.Minute)
	if consumeTicket.Run(ctx, h.r, []string{"k"}).Val() != "v" || consumeTicket.Run(ctx, h.r, []string{"k"}).Err() != redis.Nil {
		t.Fatal("ticket replay")
	}
}

func TestTransferTicketAPI(t *testing.T) {
	h := transferTestHub(t)
	previous := db.RedisClient
	db.RedisClient = h.r
	t.Cleanup(func() { db.RedisClient = previous })
	r := gin.New()
	r.POST("/api/transfer/ticket", middleware.AuthMiddleware(), TransferTicket)
	request := func(token string) *httptest.ResponseRecorder {
		w := httptest.NewRecorder()
		req := httptest.NewRequest(http.MethodPost, "/api/transfer/ticket", nil)
		if token != "" {
			req.Header.Set("Authorization", "Bearer "+token)
		}
		r.ServeHTTP(w, req)
		return w
	}
	t.Setenv("TRANSFER_ENABLED", "true")
	if request("").Code != http.StatusUnauthorized {
		t.Fatal("unauthenticated ticket")
	}
	const user = "aaaaaaaaaaaaaaaaaaaaaaaa"
	token, err := middleware.GenerateToken(user)
	if err != nil {
		t.Fatal(err)
	}
	w := request(token)
	var res struct{ Ticket string }
	if w.Code != 200 || json.Unmarshal(w.Body.Bytes(), &res) != nil || uuid.Validate(res.Ticket) != nil {
		t.Fatal("invalid ticket response")
	}
	key := transferPrefix + "ticket:" + res.Ticket
	if h.r.Get(context.Background(), key).Val() != user || h.r.TTL(context.Background(), key).Val() != 30*time.Second {
		t.Fatal("ticket owner/TTL")
	}
	t.Setenv("TRANSFER_ENABLED", "false")
	if request(token).Code != 503 {
		t.Fatal("disabled gateway issued a ticket")
	}
}

func TestTransferSocketRouting(t *testing.T) {
	h := transferTestHub(t)
	previous := db.RedisClient
	db.RedisClient = h.r
	t.Cleanup(func() { db.RedisClient = previous })
	r := gin.New()
	r.GET("/api/ws", HandleWS)
	w := httptest.NewRecorder()
	r.ServeHTTP(w, httptest.NewRequest(http.MethodGet, "/api/ws", nil))
	if w.Code != http.StatusUnauthorized {
		t.Fatal("chat must still require a token")
	}
	server := httptest.NewServer(r)
	defer server.Close()
	ctx := context.Background()
	read := func(c *websocket.Conn, kind string) map[string]any {
		t.Helper()
		c.SetReadDeadline(time.Now().Add(3 * time.Second))
		var m map[string]any
		if err := c.ReadJSON(&m); err != nil || m["type"] != kind {
			t.Fatalf("want %s, got %v %v", kind, m, err)
		}
		return m
	}
	dial := func(user, device string) *websocket.Conn {
		t.Helper()
		conn, _, err := websocket.DefaultDialer.Dial("ws"+strings.TrimPrefix(server.URL, "http")+"/api/ws?channel=transfer", nil)
		if err != nil {
			t.Fatal(err)
		}
		t.Cleanup(func() { conn.Close() })
		ticket := uuid.NewString()
		h.r.Set(ctx, transferPrefix+"ticket:"+ticket, user, time.Minute)
		k, _ := ecdh.P256().GenerateKey(rand.Reader)
		if err = conn.WriteJSON(map[string]string{"ticket": ticket, "device": device, "key": base64.StdEncoding.EncodeToString(k.PublicKey().Bytes()), "name": "unit", "platform": "android"}); err != nil {
			t.Fatal(err)
		}
		hello := read(conn, "hello")
		if hello["user"] != user || hello["lan"] == nil {
			t.Fatal("missing device greeting")
		}
		return conn
	}
	const user = "aaaaaaaaaaaaaaaaaaaaaaaa"
	d := uuid.NewString()
	a, b := dial(user, uuid.NewString()), dial(user, d)
	a.WriteJSON(transferEvent{Type: "list", Target: user})
	if len(read(a, "list")["peers"].([]any)) != 1 {
		t.Fatal("self should be excluded")
	}
	id := uuid.NewString()
	a.WriteJSON(transferEvent{Type: "invite", Target: user, Device: d, ID: id, Boxes: map[string]string{d: "sealed"}})
	if read(b, "invite")["box"] != "sealed" {
		t.Fatal("wrong device envelope")
	}
	a.WriteJSON(transferEvent{Type: "signal", ID: id, Payload: json.RawMessage(`"early"`)})
	a.WriteJSON(transferEvent{Type: "list", Target: user})
	read(a, "list")
	b.WriteJSON(transferEvent{Type: "accept", ID: id})
	read(a, "accepted")
	read(b, "accepted")
	a.WriteJSON(transferEvent{Type: "signal", ID: id, Payload: json.RawMessage(`"encrypted-offer"`)})
	if read(b, "signal")["payload"] != "encrypted-offer" {
		t.Fatal("wrong offer")
	}
	b.WriteJSON(transferEvent{Type: "pause", ID: id})
	read(a, "pause")
	a.WriteJSON(transferEvent{Type: "resume", ID: id})
	read(b, "resume")
	b.WriteJSON(transferEvent{Type: "cancel", ID: id})
	read(a, "cancel")
	a.WriteJSON(transferEvent{Type: "resume", ID: id})
	read(a, "cancel")
}

func TestTransferRelayCredentials(t *testing.T) {
	t.Setenv("TRANSFER_STUN_URL", "stun:stun.example.org")
	t.Setenv("TRANSFER_TURN_URLS", "turn:turn.example.org,turns:turn.example.org")
	t.Setenv("TRANSFER_TURN_SECRET", "fixture-only")
	if len(transferICE("", false)) != 1 {
		t.Fatal("relay before acceptance")
	}
	servers := transferICE("session", true)
	if len(servers) != 2 || !strings.HasSuffix(servers[1]["username"].(string), ":session") || servers[1]["credential"] == "" {
		t.Fatal("bad relay authorization")
	}
}
