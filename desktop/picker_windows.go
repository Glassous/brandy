package main

import (
	"golang.org/x/sys/windows"
	"io/fs"
	"syscall"
)

func pickerPlaces() []place {
	var out []place
	for _, k := range []struct {
		title, icon string
		id          *windows.KNOWNFOLDERID
	}{
		{"下载", "download", windows.FOLDERID_Downloads},
		{"桌面", "desktop", windows.FOLDERID_Desktop},
		{"文档", "file", windows.FOLDERID_Documents},
		{"图片", "image", windows.FOLDERID_Pictures},
		{"视频", "video", windows.FOLDERID_Videos},
		{"音乐", "music", windows.FOLDERID_Music},
		{"个人目录", "home", windows.FOLDERID_Profile},
	} {
		if path, err := windows.KnownFolderPath(k.id, 0); err == nil {
			out = append(out, place{k.title, path, k.icon})
		}
	}
	drives, _ := windows.GetLogicalDrives()
	for i := 0; i < 26; i++ {
		if drives&(1<<i) != 0 {
			drive := string(rune('A'+i)) + ":"
			out = append(out, place{drive, drive + "\\", "disk"})
		}
	}
	return out
}
func pickerHidden(info fs.FileInfo) bool {
	data, ok := info.Sys().(*syscall.Win32FileAttributeData)
	return ok && data.FileAttributes&(syscall.FILE_ATTRIBUTE_HIDDEN|syscall.FILE_ATTRIBUTE_SYSTEM) != 0
}
