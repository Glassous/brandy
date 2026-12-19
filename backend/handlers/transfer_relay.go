package handlers

import (
	"context"
	"encoding/json"
	"strconv"
	"time"

	"github.com/google/uuid"
)

// Redis Pub/Sub is transient. Only ciphertext goes through the live connection,
// never the task record, chat history, cloud drive or an offline message queue.
const relayPrefix = "\xff"
const relayOverhead = 36 + 4 + 1 + 12 + 16 // transfer UUID, round, type, IV and GCM tag

type relayPipe struct {
	hub          transferHub
	peer         transferPeer
	checkedID    string
	checkedUntil time.Time
}

func (r *relayPipe) forward(ctx context.Context, frame []byte) bool {
	if len(frame) <= relayOverhead || len(frame) > relayOverhead+16384 || frame[40] > 1 {
		return false
	}
	id := string(frame[:36])
	if uuid.Validate(id) != nil {
		return false
	}
	// Shared per-account budget, including small control frames. Backpressure
	// the socket instead of dropping a block when the sender hits the limit.
	cost := int64(max(len(frame), 4096))
	for {
		now := time.Now()
		key := transferPrefix + "traffic:" + r.peer.User + ":" + strconv.FormatInt(now.Unix(), 10)
		n, err := r.hub.r.IncrBy(ctx, key, cost).Result()
		if err != nil {
			return false
		}
		if n == cost {
			r.hub.r.Expire(ctx, key, 3*time.Second)
		}
		if n <= 8<<20 {
			break
		}
		select {
		case <-ctx.Done():
			return false
		case <-time.After(time.Until(now.Truncate(time.Second).Add(time.Second))):
		}
	}
	raw, err := r.hub.r.Get(ctx, transferPrefix+"session:"+id).Bytes()
	var s transferSession
	if err != nil || json.Unmarshal(raw, &s) != nil || s.State != "active" || !s.Sender.Relay || !s.Receiver.Relay {
		return true // a final ACK can race cancellation or completion
	}
	same := func(p transferPeer) bool { return p.address() == r.peer.address() && p.Key == r.peer.Key }
	other := s.Receiver
	if !same(s.Sender) {
		if !same(s.Receiver) || frame[40] != 0 {
			return false
		}
		other = s.Sender
	}
	if other.User != r.peer.User && (id != r.checkedID || time.Now().After(r.checkedUntil)) {
		if !r.hub.friends(ctx, r.peer.User, other.User) {
			return false
		}
		r.checkedID, r.checkedUntil = id, time.Now().Add(10*time.Second)
	}
	return r.hub.r.Publish(ctx, transferPrefix+"push:"+other.address(), relayPrefix+string(frame)).Err() == nil
}
