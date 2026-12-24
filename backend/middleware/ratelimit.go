package middleware

import (
	"context"
	"fmt"
	"net/http"
	"strings"
	"time"

	"brandybackend/db"

	"github.com/gin-gonic/gin"
	"github.com/go-redis/redis/v8"
	"github.com/google/uuid"
)

type RateLimitConfig struct {
	KeyPrefix   string
	MaxRequests int
	Window      time.Duration
}

var (
	DefaultRateLimit = RateLimitConfig{
		KeyPrefix:   "api",
		MaxRequests: 240,
		Window:      time.Minute,
	}
	AuthRateLimit = RateLimitConfig{
		KeyPrefix:   "auth",
		MaxRequests: 15,
		Window:      time.Minute,
	}
	UploadRateLimit = RateLimitConfig{
		KeyPrefix:   "upload",
		MaxRequests: 30,
		Window:      time.Minute,
	}
)

func RateLimitMiddleware(config RateLimitConfig) gin.HandlerFunc {
	return func(c *gin.Context) {
		if isWhitelistedRoute(c) {
			c.Next()
			return
		}
		if db.RedisClient == nil {
			c.Next()
			return
		}

		ctx, cancel := context.WithTimeout(c.Request.Context(), 3*time.Second)
		defer cancel()

		key := getRateLimitKey(c, config)

		allowed, err := checkRateLimit(ctx, db.RedisClient, key, config)
		if err != nil {
			c.Next()
			return
		}

		if !allowed {
			c.JSON(http.StatusTooManyRequests, gin.H{
				"error":       "请求过于频繁，请稍后再试",
				"retry_after": int(config.Window.Seconds()),
			})
			c.Abort()
			return
		}

		c.Next()
	}
}

func isWhitelistedRoute(c *gin.Context) bool {
	path := c.Request.URL.Path
	method := c.Request.Method
	if method != "GET" {
		return false
	}
	if strings.HasPrefix(path, "/api/chats/") && strings.HasSuffix(path, "/messages") {
		return true
	}
	if strings.HasPrefix(path, "/api/groups/") && strings.HasSuffix(path, "/messages") {
		return true
	}
	if path == "/api/auth/qr/status" {
		return true
	}
	return false
}

func getRateLimitKey(c *gin.Context, config RateLimitConfig) string {
	prefix := config.KeyPrefix
	if prefix == "" {
		prefix = "default"
	}
	if userID, exists := c.Get("userID"); exists {
		return fmt.Sprintf("rate_limit:%s:user:%s", prefix, userID)
	}
	return fmt.Sprintf("rate_limit:%s:ip:%s", prefix, c.ClientIP())
}

func checkRateLimit(ctx context.Context, client *redis.Client, key string, config RateLimitConfig) (bool, error) {
	now := time.Now()
	windowStart := now.Add(-config.Window)
	member := fmt.Sprintf("%d:%s", now.UnixNano(), uuid.NewString())

	pipe := client.Pipeline()
	pipe.ZRemRangeByScore(ctx, key, "0", fmt.Sprintf("%d", windowStart.UnixNano()))
	pipe.ZAdd(ctx, key, &redis.Z{
		Score:  float64(now.UnixNano()),
		Member: member,
	})
	countCmd := pipe.ZCard(ctx, key)
	pipe.Expire(ctx, key, config.Window)

	_, err := pipe.Exec(ctx)
	if err != nil {
		return false, err
	}

	return countCmd.Val() <= int64(config.MaxRequests), nil
}
