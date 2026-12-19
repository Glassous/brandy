package main

import (
	"errors"
	"golang.org/x/sys/windows"
)

func checkTransferSpace(dir string, size int64) error {
	path, err := windows.UTF16PtrFromString(dir)
	if err != nil {
		return err
	}
	var free uint64
	if err = windows.GetDiskFreeSpaceEx(path, &free, nil, nil); err != nil {
		return err
	}
	if size < 0 || uint64(size) > free {
		return errors.New("下载目录空间不足")
	}
	return nil
}
