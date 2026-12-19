//go:build !windows

package main

import (
	"io/fs"
	"os"
	"path/filepath"
)

func pickerPlaces() []place {
	home, _ := os.UserHomeDir()
	var out []place
	for _, p := range []place{{"下载", "Downloads", "download"}, {"桌面", "Desktop", "desktop"}, {"文档", "Documents", "file"}, {"图片", "Pictures", "image"}, {"视频", "Videos", "video"}, {"音乐", "Music", "music"}, {"个人目录", "", "home"}} {
		p.Path = filepath.Join(home, p.Path)
		if info, err := os.Stat(p.Path); err == nil && info.IsDir() {
			out = append(out, p)
		}
	}
	return append(out, place{"文件系统", "/", "disk"})
}
func pickerHidden(info fs.FileInfo) bool { return false }
