package main

import (
	"context"
	"os"
	"path/filepath"
	"testing"
)

func TestListFolderIncludesDotAndHiddenEntries(t *testing.T) {
	dir := t.TempDir()
	if err := os.Mkdir(filepath.Join(dir, ".config"), 0o755); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(dir, ".env"), []byte("secret=1"), 0o600); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(dir, "note.txt"), []byte("hello"), 0o600); err != nil {
		t.Fatal(err)
	}
	if err := os.Mkdir(filepath.Join(dir, "普通文件夹"), 0o755); err != nil {
		t.Fatal(err)
	}
	list, err := listFolder(context.Background(), dir)
	if err != nil {
		t.Fatal(err)
	}
	got := make(map[string]entry, len(list.Entries))
	for _, item := range list.Entries {
		got[item.Name] = item
	}
	for _, name := range []string{".config", ".env", "note.txt", "普通文件夹"} {
		if _, ok := got[name]; !ok {
			t.Fatalf("missing entry %q in %+v", name, list.Entries)
		}
	}
	if !got[".config"].Folder || got[".env"].Folder || !got["普通文件夹"].Folder {
		t.Fatalf("unexpected folder flags: %+v", got)
	}
	if got[".env"].Size != 8 || got["note.txt"].Size != 5 {
		t.Fatalf("unexpected sizes: %+v", got)
	}
}

func TestListFolderFollowsSymlink(t *testing.T) {
	dir := t.TempDir()
	target := filepath.Join(dir, "target.txt")
	if err := os.WriteFile(target, []byte("data"), 0o600); err != nil {
		t.Fatal(err)
	}
	link := filepath.Join(dir, ".link.txt")
	if err := os.Symlink(target, link); err != nil {
		t.Skipf("symlink unavailable: %v", err)
	}
	list, err := listFolder(context.Background(), dir)
	if err != nil {
		t.Fatal(err)
	}
	found := false
	for _, item := range list.Entries {
		if item.Name == ".link.txt" {
			found = true
			if item.Folder || item.Size != 4 {
				t.Fatalf("symlink entry not resolved: %+v", item)
			}
		}
	}
	if !found {
		t.Fatalf("symlink missing from %+v", list.Entries)
	}
	files, refs, err := prepareSources([]string{link})
	if err != nil || len(files) != 1 || len(refs) != 1 {
		t.Fatalf("prepareSources symlink: %v %v %v", files, refs, err)
	}
}
