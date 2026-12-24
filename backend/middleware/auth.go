package middleware

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"errors"
	"log"
	"net/http"
	"os"
	"strings"
	"time"

	"brandybackend/db"
	"brandybackend/models"

	"github.com/gin-gonic/gin"
	"github.com/golang-jwt/jwt/v4"
	"github.com/google/uuid"
	"go.mongodb.org/mongo-driver/bson"
	"go.mongodb.org/mongo-driver/bson/primitive"
)

var jwtSecret []byte

// InitJWT loads JWT_SECRET strictly from environment.
// If missing, it refuses to fall back to a hard-coded secret.
func InitJWT() {
	secret := strings.TrimSpace(os.Getenv("JWT_SECRET"))
	if secret == "" {
		log.Fatal("[SECURITY] JWT_SECRET environment variable is required and cannot be empty")
	}
	if secret == "brandy_super_secret_key_123!@#" {
		log.Println("[SECURITY WARN] JWT_SECRET is using the deprecated example value; please rotate it immediately in production")
	}
	jwtSecret = []byte(secret)
}

// SetJWTSecretForTest sets a temporary secret for unit tests.
func SetJWTSecretForTest(secret string) {
	jwtSecret = []byte(secret)
}

func RandomHex(nBytes int) (string, error) {
	b := make([]byte, nBytes)
	if _, err := rand.Read(b); err != nil {
		return "", err
	}
	return hex.EncodeToString(b), nil
}

type Claims struct {
	UserID       string `json:"user_id"`
	SessionID    string `json:"sid,omitempty"`
	TokenVersion int    `json:"tv,omitempty"`
	jwt.RegisteredClaims
}

// GenerateToken creates a JWT for userID (legacy signature kept for compatibility).
func GenerateToken(userID string) (string, error) {
	return GenerateTokenWithSession(userID, uuid.NewString(), 0)
}

// GenerateTokenWithSession creates a JWT bound to a session ID and token version.
func GenerateTokenWithSession(userID, sessionID string, tokenVersion int) (string, error) {
	if len(jwtSecret) == 0 {
		return "", errors.New("JWT secret not initialized")
	}
	if sessionID == "" {
		sessionID = uuid.NewString()
	}
	claims := Claims{
		UserID:       userID,
		SessionID:    sessionID,
		TokenVersion: tokenVersion,
		RegisteredClaims: jwt.RegisteredClaims{
			ID:        sessionID,
			ExpiresAt: jwt.NewNumericDate(time.Now().Add(30 * 24 * time.Hour)),
			IssuedAt:  jwt.NewNumericDate(time.Now()),
		},
	}
	token := jwt.NewWithClaims(jwt.SigningMethodHS256, claims)
	return token.SignedString(jwtSecret)
}

func ParseClaims(tokenString string) (*Claims, error) {
	if len(jwtSecret) == 0 {
		return nil, errors.New("JWT secret not initialized")
	}
	token, err := jwt.ParseWithClaims(tokenString, &Claims{}, func(token *jwt.Token) (interface{}, error) {
		if _, ok := token.Method.(*jwt.SigningMethodHMAC); !ok {
			return nil, errors.New("unexpected signing method")
		}
		return jwtSecret, nil
	})
	if err != nil {
		return nil, err
	}
	claims, ok := token.Claims.(*Claims)
	if !ok || !token.Valid || claims.UserID == "" {
		return nil, errors.New("invalid token")
	}
	return claims, nil
}

func ValidateToken(tokenString string) (string, error) {
	claims, err := ParseClaims(tokenString)
	if err != nil {
		return "", err
	}
	return claims.UserID, nil
}

func ValidateTokenAndSession(ctx context.Context, tokenString string) (*Claims, error) {
	claims, err := ParseClaims(tokenString)
	if err != nil {
		return nil, err
	}
	if db.MongoDB == nil {
		return claims, nil
	}
	// Check Redis revocation fast-path if session ID is present
	if claims.SessionID != "" && db.RedisClient != nil {
		revoked, err := db.RedisClient.Exists(ctx, "revoked_sid:"+claims.SessionID).Result()
		if err == nil && revoked > 0 {
			return nil, errors.New("session revoked")
		}
	}
	// Check token_version against user record (cached briefly in Redis)
	if db.RedisClient != nil {
		if tvStr, err := db.RedisClient.Get(ctx, "user_tv:"+claims.UserID).Result(); err == nil {
			var currentTV int
			if parseErr := parseSimpleInt(tvStr, &currentTV); parseErr == nil && currentTV > claims.TokenVersion {
				return nil, errors.New("token version expired")
			}
			return claims, nil
		}
	}
	uid, err := primitive.ObjectIDFromHex(claims.UserID)
	if err != nil {
		return nil, errors.New("invalid user id")
	}
	var user struct {
		TokenVersion int `bson:"token_version"`
	}
	err = db.MongoDB.Collection(db.CollUsers).FindOne(ctx, bson.M{"_id": uid}).Decode(&user)
	if err != nil {
		return nil, errors.New("user not found")
	}
	if db.RedisClient != nil {
		_ = db.RedisClient.Set(ctx, "user_tv:"+claims.UserID, user.TokenVersion, 5*time.Minute).Err()
	}
	if user.TokenVersion > claims.TokenVersion {
		return nil, errors.New("token version expired")
	}
	return claims, nil
}

func parseSimpleInt(s string, out *int) error {
	val := 0
	for _, r := range s {
		if r < '0' || r > '9' {
			return errors.New("not int")
		}
		val = val*10 + int(r-'0')
	}
	*out = val
	return nil
}

func AuthMiddleware() gin.HandlerFunc {
	return func(c *gin.Context) {
		authHeader := c.GetHeader("Authorization")
		if authHeader == "" {
			c.JSON(http.StatusUnauthorized, gin.H{"error": "Authorization header required"})
			c.Abort()
			return
		}

		parts := strings.SplitN(authHeader, " ", 2)
		if !(len(parts) == 2 && parts[0] == "Bearer") {
			c.JSON(http.StatusUnauthorized, gin.H{"error": "Authorization header format must be Bearer <token>"})
			c.Abort()
			return
		}

		ctx, cancel := context.WithTimeout(c.Request.Context(), 3*time.Second)
		defer cancel()

		claims, err := ValidateTokenAndSession(ctx, parts[1])
		if err != nil {
			c.JSON(http.StatusUnauthorized, gin.H{"error": "Invalid or expired token"})
			c.Abort()
			return
		}

		c.Set("userID", claims.UserID)
		c.Set("sessionID", claims.SessionID)
		c.Set("tokenVersion", claims.TokenVersion)
		c.Next()
	}
}

func AdminMiddleware() gin.HandlerFunc {
	return func(c *gin.Context) {
		userIDStr := c.GetString("userID")
		userID, err := primitive.ObjectIDFromHex(userIDStr)
		if err != nil {
			c.JSON(http.StatusBadRequest, gin.H{"error": "无效的用户 ID"})
			c.Abort()
			return
		}

		collection := db.MongoDB.Collection(db.CollUsers)
		ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
		defer cancel()

		var user models.User
		err = collection.FindOne(ctx, bson.M{"_id": userID}).Decode(&user)
		if err != nil {
			c.JSON(http.StatusUnauthorized, gin.H{"error": "用户不存在"})
			c.Abort()
			return
		}

		if user.Role != "admin" {
			c.JSON(http.StatusForbidden, gin.H{"error": "仅限管理员访问该接口"})
			c.Abort()
			return
		}

		c.Set("adminUser", &user)
		c.Next()
	}
}
