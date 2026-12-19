package main

import (
	"encoding/base64"
	"os"
	"path/filepath"
	"testing"
)

func TestTransferPreviewPublishedOnly(t *testing.T) {
	bridge := newTransferBridge()
	defer bridge.close()
	bridge.dir = t.TempDir()
	q := bridgeRequest{ID: "00000000-0000-4000-8000-000000000001-0", Name: "note.txt", Size: 5}
	call := func(op string) (any, error) { q.Op = op; return bridge.run(q) }
	if _, err := call("open"); err != nil {
		t.Fatal(err)
	}
	q.Bytes = base64.StdEncoding.EncodeToString([]byte("hello"))
	if _, err := call("write"); err != nil {
		t.Fatal(err)
	}
	if _, err := call("preview"); err == nil {
		t.Fatal("pending file exposed")
	}
	if _, err := call("finish"); err != nil {
		t.Fatal(err)
	}
	q.Offset = 2
	value, err := call("preview")
	if err != nil || string(value.(map[string]any)["bytes"].([]byte)) != "llo" {
		t.Fatalf("preview chunk: %v %v", value, err)
	}
	if err := os.WriteFile(filepath.Join(bridge.dir, q.Name), []byte("changed"), 0600); err != nil {
		t.Fatal(err)
	}
	if _, err := call("preview"); err == nil {
		t.Fatal("changed file exposed")
	}
	q.ID = "../note.txt"
	if _, err := call("preview"); err == nil {
		t.Fatal("unsafe id accepted")
	}
}
