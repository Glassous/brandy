//go:build darwin || linux

package main

import (
	"errors"
	"golang.org/x/sys/unix"
)

func checkTransferSpace(dir string, size int64) error {
	var st unix.Statfs_t
	if err := unix.Statfs(dir, &st); err != nil {
		return err
	}
	if size < 0 || uint64(size) > uint64(st.Bavail)*uint64(st.Bsize) {
		return errors.New("下载目录空间不足")
	}
	return nil
}
