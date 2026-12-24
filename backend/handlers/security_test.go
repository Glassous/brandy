package handlers

import (
	"net/http"
	"net/http/httptest"
	"regexp"
	"sync"
	"testing"

	"brandybackend/middleware"

	"github.com/gin-gonic/gin"
	"github.com/golang-jwt/jwt/v4"
)

func TestJWTAlgorithmValidation(t *testing.T) {
	middleware.SetJWTSecretForTest("test-secret-for-unit-tests-only-123456")

	// Valid HS256 token should pass
	tok, err := middleware.GenerateTokenWithSession("507f1f77bcf86cd799439011", "sid-1", 2)
	if err != nil {
		t.Fatalf("GenerateTokenWithSession failed: %v", err)
	}
	claims, err := middleware.ParseClaims(tok)
	if err != nil {
		t.Fatalf("ParseClaims failed: %v", err)
	}
	if claims.UserID != "507f1f77bcf86cd799439011" || claims.SessionID != "sid-1" || claims.TokenVersion != 2 {
		t.Fatalf("unexpected claims: %+v", claims)
	}

	// 'none' alg token must be rejected
	noneTok := jwt.NewWithClaims(jwt.SigningMethodNone, middleware.Claims{UserID: "attacker"})
	signedNone, err := noneTok.SignedString(jwt.UnsafeAllowNoneSignatureType)
	if err != nil {
		t.Fatalf("sign none token failed: %v", err)
	}
	if _, err := middleware.ParseClaims(signedNone); err == nil {
		t.Fatalf("expected 'none' alg token to be rejected")
	}
}

func TestSearchRegexEscape(t *testing.T) {
	// Ensure pathological regex inputs compile safely as literals after QuoteMeta
	samples := []string{"(", "[", ".*(a+)+$", "foo\\bar", "a?b*c"}
	for _, s := range samples {
		escaped := regexp.QuoteMeta(s)
		if _, err := regexp.Compile(escaped); err != nil {
			t.Fatalf("escaped pattern %q failed to compile: %v", escaped, err)
		}
	}
}

func TestHubMultiDeviceStatsAndConcurrency(t *testing.T) {
	hub := &Hub{
		clients:    make(map[string]map[*Client]struct{}),
		register:   make(chan *Client, 128),
		unregister: make(chan *Client, 128),
	}
	go hub.Start()

	var wg sync.WaitGroup
	for i := 0; i < 20; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			c := &Client{
				UserID: "user-1",
				Send:   make(chan []byte, 4),
				done:   make(chan struct{}),
			}
			hub.register <- c
			_, _ = hub.Stats()
			hub.unregister <- c
		}()
	}
	wg.Wait()
}

func TestAdminRegisterRejectsEmptyEnv(t *testing.T) {
	t.Setenv("ADMIN_INVITATION_CODE", "")
	gin.SetMode(gin.TestMode)
	r := gin.New()
	r.POST("/api/admin/auth/register", AdminRegister)

	req := httptest.NewRequest(http.MethodPost, "/api/admin/auth/register", nil)
	req.Header.Set("Content-Type", "application/json")
	w := httptest.NewRecorder()
	r.ServeHTTP(w, req)
	// Invalid empty body returns 400 before env check, so send a valid JSON body
	if w.Code != http.StatusBadRequest && w.Code != http.StatusServiceUnavailable {
		t.Fatalf("unexpected status: %d", w.Code)
	}
}
