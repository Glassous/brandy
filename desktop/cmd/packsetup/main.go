// packsetup 将桌面程序压缩后附加到安装程序基础可执行文件末尾。
package main

import (
	"archive/zip"
	"bytes"
	"fmt"
	"hash/crc32"
	"os"
	"path/filepath"

	"github.com/ulikunitz/xz"

	"github.com/Glassous/brandy/desktop/internal/setupzip"
)

func main() {
	if len(os.Args) != 4 {
		fmt.Fprintln(os.Stderr, "用法: packsetup <输出安装包.exe> <安装程序基础.exe> <Brandy.exe>")
		os.Exit(2)
	}
	outPath, stubPath, appPath := os.Args[1], os.Args[2], os.Args[3]
	if err := pack(outPath, stubPath, appPath); err != nil {
		fmt.Fprintln(os.Stderr, "打包失败:", err)
		os.Exit(1)
	}
	info, _ := os.Stat(outPath)
	fmt.Printf("已生成 %s（%.2f MB）\n", filepath.Base(outPath), float64(info.Size())/(1024*1024))
}

func pack(outPath, stubPath, appPath string) error {
	stub, err := os.ReadFile(stubPath)
	if err != nil {
		return fmt.Errorf("读取安装程序基础文件失败：%w", err)
	}
	appData, err := os.ReadFile(appPath)
	if err != nil {
		return fmt.Errorf("读取桌面程序失败：%w", err)
	}

	// 先压缩 XZ 流，再用 CreateRaw 写入 ZIP，保证压缩数据与本地文件头的顺序正确。
	var compressed bytes.Buffer
	xw, err := xz.NewWriter(&compressed)
	if err != nil {
		return err
	}
	if _, err := xw.Write(appData); err != nil {
		return err
	}
	if err := xw.Close(); err != nil {
		return err
	}

	var payload bytes.Buffer
	zw := zip.NewWriter(&payload)
	w, err := zw.CreateRaw(&zip.FileHeader{
		Name:               setupzip.AppExe,
		Method:             setupzip.MethodXZ,
		ReaderVersion:      63,
		CreatorVersion:     63,
		CRC32:              crc32.ChecksumIEEE(appData),
		UncompressedSize64: uint64(len(appData)),
		CompressedSize64:   uint64(compressed.Len()),
	})
	if err != nil {
		return err
	}
	if _, err := compressed.WriteTo(w); err != nil {
		return err
	}
	if err := zw.Close(); err != nil {
		return err
	}

	var out bytes.Buffer
	out.Write(stub)
	out.Write(payload.Bytes())
	out.Write(setupzip.InstallerTrailer(int64(len(stub)), int64(payload.Len())))

	if err := os.MkdirAll(filepath.Dir(outPath), 0o755); err != nil {
		return err
	}
	tmp, err := os.CreateTemp(filepath.Dir(outPath), ".brandy-setup-*.tmp")
	if err != nil {
		return err
	}
	tmpPath := tmp.Name()
	if _, err := tmp.Write(out.Bytes()); err != nil {
		tmp.Close()
		_ = os.Remove(tmpPath)
		return err
	}
	if err := tmp.Close(); err != nil {
		_ = os.Remove(tmpPath)
		return err
	}
	_ = os.Remove(outPath)
	if err := os.Rename(tmpPath, outPath); err != nil {
		_ = os.Remove(tmpPath)
		return err
	}

	// 使用安装包自身的解析逻辑校验签名、长度与 ZIP CRC。
	p, err := setupzip.Open(outPath)
	if err != nil {
		return fmt.Errorf("校验生成的安装包失败：%w", err)
	}
	defer p.Close()
	if p.IsUninstaller() {
		return fmt.Errorf("校验失败：被识别为卸载程序")
	}
	if err := p.Verify(); err != nil {
		return fmt.Errorf("校验生成的安装包失败：%w", err)
	}
	return nil
}
