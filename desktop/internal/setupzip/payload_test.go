package setupzip

import (
	"archive/zip"
	"bytes"
	"hash/crc32"
	"os"
	"path/filepath"
	"testing"

	"github.com/ulikunitz/xz"
)

func buildTestInstaller(t *testing.T, appData []byte) []byte {
	t.Helper()
	var compressed bytes.Buffer
	xw, err := xz.NewWriter(&compressed)
	if err != nil {
		t.Fatal(err)
	}
	if _, err := xw.Write(appData); err != nil {
		t.Fatal(err)
	}
	if err := xw.Close(); err != nil {
		t.Fatal(err)
	}

	var payload bytes.Buffer
	zw := zip.NewWriter(&payload)
	w, err := zw.CreateRaw(&zip.FileHeader{
		Name:               AppExe,
		Method:             MethodXZ,
		ReaderVersion:      63,
		CreatorVersion:     63,
		CRC32:              crc32.ChecksumIEEE(appData),
		UncompressedSize64: uint64(len(appData)),
		CompressedSize64:   uint64(compressed.Len()),
	})
	if err != nil {
		t.Fatal(err)
	}
	if _, err := compressed.WriteTo(w); err != nil {
		t.Fatal(err)
	}
	if err := zw.Close(); err != nil {
		t.Fatal(err)
	}

	stub := []byte("MZ-stub-prefix-data")
	var out bytes.Buffer
	out.Write(stub)
	out.Write(payload.Bytes())
	out.Write(InstallerTrailer(int64(len(stub)), int64(payload.Len())))
	return out.Bytes()
}

func TestInstallerAndUninstallerPayload(t *testing.T) {
	dir := t.TempDir()
	appData := bytes.Repeat([]byte("Brandy!"), 1024)
	installerPath := filepath.Join(dir, "Brandy-setup.exe")
	if err := os.WriteFile(installerPath, buildTestInstaller(t, appData), 0o755); err != nil {
		t.Fatal(err)
	}

	p, err := Open(installerPath)
	if err != nil {
		t.Fatalf("Open installer: %v", err)
	}
	if p.IsUninstaller() {
		p.Close()
		t.Fatal("installer recognized as uninstaller")
	}
	if err := p.Verify(); err != nil {
		p.Close()
		t.Fatalf("Verify: %v", err)
	}
	installDir := filepath.Join(dir, "Program Files", "Brandy")
	if err := p.Extract(AppExe, installDir); err != nil {
		p.Close()
		t.Fatalf("Extract app: %v", err)
	}
	if err := p.Extract(Uninstaller, installDir); err != nil {
		p.Close()
		t.Fatalf("Extract uninstaller: %v", err)
	}
	p.Close()

	got, err := os.ReadFile(filepath.Join(installDir, AppExe))
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.Equal(got, appData) {
		t.Fatal("extracted app data mismatch")
	}

	u, err := Open(filepath.Join(installDir, Uninstaller))
	if err != nil {
		t.Fatalf("Open uninstaller: %v", err)
	}
	defer u.Close()
	if !u.IsUninstaller() {
		t.Fatal("uninstaller not recognized")
	}
}
