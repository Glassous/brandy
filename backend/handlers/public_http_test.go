package handlers

import (
	"net/http"
	"net/http/httptest"
	"net/netip"
	"testing"

	"github.com/gin-gonic/gin"
)

func TestTransferIPClassification(t *testing.T) {
	for _, tc := range []struct {
		ip      string
		allowed bool
	}{
		{"8.8.8.8", true}, {"2606:4700:4700::1111", true},
		{"127.0.0.1", false}, {"10.0.0.1", false}, {"172.16.1.1", false},
		{"169.254.169.254", false}, {"100.64.0.1", false}, {"192.0.2.1", false},
		{"::1", false}, {"fc00::1", false}, {"::ffff:127.0.0.1", false}, {"64:ff9b::a9fe:a9fe", false},
	} {
		if got := isPublicTransferIP(netip.MustParseAddr(tc.ip)); got != tc.allowed {
			t.Errorf("%s: got %v, want %v", tc.ip, got, tc.allowed)
		}
	}
}

func TestTransferStatusRestrictedToOwner(t *testing.T) {
	const id = "status-owner-test"
	transferTasksMu.Lock()
	transferTasks[id] = &TransferTask{ID: id, UserID: "owner", Status: "pending"}
	transferTasksMu.Unlock()
	defer func() { transferTasksMu.Lock(); delete(transferTasks, id); transferTasksMu.Unlock() }()
	for _, tc := range []struct {
		user string
		want int
	}{{"owner", http.StatusOK}, {"another", http.StatusNotFound}} {
		w := httptest.NewRecorder()
		c, _ := gin.CreateTestContext(w)
		c.Request = httptest.NewRequest(http.MethodGet, "/", nil)
		c.Params = gin.Params{{Key: "id", Value: id}}
		c.Set("userID", tc.user)
		GetURLTransferStatus(c)
		if w.Code != tc.want {
			t.Errorf("user %s: got %d, want %d", tc.user, w.Code, tc.want)
		}
	}
}

func TestTransferRejectsLoopbackBeforeConnecting(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		t.Error("transfer reached a loopback server")
	}))
	defer server.Close()
	response, err := publicTransferClient().Get(server.URL)
	if response != nil {
		response.Body.Close()
	}
	if err == nil {
		t.Fatal("expected loopback request to fail")
	}
}
