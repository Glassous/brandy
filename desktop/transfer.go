package main

import (
	"crypto/rand"
	"crypto/sha256"
	"embed"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"regexp"
	"strings"
	"sync"
	"time"

	"github.com/zalando/go-keyring"
)

//go:embed transfer/*
var offlineFiles embed.FS
var transferID = regexp.MustCompile("^[a-f0-9-]{36}-[0-9]{1,2}$")

type transferBridge struct {
	onLogout  func()
	mu        sync.Mutex
	dir       string
	files     map[string]*os.File
	completed map[string]fs.FileInfo
	packets   chan string
	socket    *net.UDPConn
}
type bridgeRequest struct {
	Op, Account, Device, ID, Name, Bytes, Packet, Digest string
	Lan                                                  json.RawMessage
	Restored                                             bool
	Size, Offset                                         int64
}

func newTransferBridge() *transferBridge {
	home, err := os.UserHomeDir()
	b := &transferBridge{files: map[string]*os.File{}, completed: make(map[string]fs.FileInfo), packets: make(chan string, 64)}
	if err == nil {
		b.dir = filepath.Join(home, "Downloads", "Brandy")
	}
	return b
}
func (b *transferBridge) close() {
	b.mu.Lock()
	defer b.mu.Unlock()
	if b.socket != nil {
		b.socket.Close()
		b.socket = nil
	}
	for id, f := range b.files {
		f.Close()
		delete(b.files, id)
	}
}
func (b *transferBridge) Call(request string) (string, error) {
	if len(request) > 500000 {
		return "", errors.New("请求过大")
	}
	var q bridgeRequest
	if err := json.Unmarshal([]byte(request), &q); err != nil {
		return "", err
	}
	b.mu.Lock()
	defer b.mu.Unlock()
	result, err := b.run(q)
	if err != nil {
		return "", err
	}
	if result == nil {
		return "{}", nil
	}
	data, err := json.Marshal(result)
	return string(data), err
}

var group = &net.UDPAddr{IP: net.IPv4(239, 255, 68, 79), Port: 41679}

func (b *transferBridge) listen() error {
	if b.socket != nil {
		return nil
	}
	c, err := net.ListenMulticastUDP("udp4", nil, group)
	if err != nil {
		return err
	}
	b.socket = c
	go func() {
		buf := make([]byte, 48001)
		for {
			n, _, err := c.ReadFromUDP(buf)
			if err != nil {
				return
			}
			if n > 48000 {
				continue
			}
			select {
			case b.packets <- string(buf[:n]):
			default:
			}
		}
	}()
	return nil
}
func (b *transferBridge) run(q bridgeRequest) (any, error) {
	const service = "Brandy.Transfer"
	const key = "lan-v1"
	switch q.Op {
	case "config":
		v, err := keyring.Get(service, key)
		if err != nil {
			return nil, nil
		}
		return json.RawMessage(v), nil
	case "remember":
		if len(q.Lan) > 512 || len(q.Account) != 24 || len(q.Device) != 36 {
			return nil, errors.New("设备凭据无效")
		}
		if len(q.Name) > 96 {
			return nil, errors.New("设备名过长")
		}
		data, _ := json.Marshal(map[string]any{"account": q.Account, "device": q.Device, "lan": q.Lan, "nickname": q.Name})
		return nil, keyring.Set(service, key, string(data))
	case "logout":
		if b.onLogout != nil {
			b.onLogout()
		}
		clear(b.completed)
		for id, f := range b.files {
			f.Close()
			delete(b.files, id)
		}
		if b.socket != nil {
			b.socket.Close()
			b.socket = nil
		}
		return nil, keyring.Delete(service, key)
	case "poll":
		var packets []string
		for len(b.packets) > 0 {
			packets = append(packets, <-b.packets)
		}
		return map[string]any{"packets": packets}, nil
	case "send":
		if len(q.Packet) > 48000 {
			return nil, errors.New("发现消息过大")
		}
		if err := b.listen(); err != nil {
			return nil, err
		}
		_, err := b.socket.WriteToUDP([]byte(q.Packet), group)
		return nil, err
	}
	if b.dir == "" {
		return nil, errors.New("找不到下载目录")
	}
	if err := os.MkdirAll(b.dir, 0700); err != nil {
		return nil, err
	}
	if q.Op == "space" {
		return nil, checkTransferSpace(b.dir, q.Size)
	}
	if !transferID.MatchString(q.ID) {
		return nil, errors.New("传输编号无效")
	}
	path := filepath.Join(b.dir, ".brandy-"+q.ID+".part")
	f := b.files[q.ID]
	switch q.Op {
	case "preview":
		// Only files published by this process can be read. Never accept a path from the page.
		info := b.completed[q.ID]
		if info == nil {
			return nil, errors.New("请从下载目录重新选择此文件")
		}
		file, err := os.Open(filepath.Join(b.dir, info.Name()))
		if err != nil {
			return nil, errors.New("文件已被移走")
		}
		defer file.Close()
		st, err := file.Stat()
		if err != nil || !os.SameFile(info, st) || !st.ModTime().Equal(info.ModTime()) || st.Size() != info.Size() || q.Offset < 0 || q.Offset > st.Size() {
			return nil, errors.New("文件已更改")
		}
		data := make([]byte, min(256*1024, st.Size()-q.Offset))
		if _, err = file.ReadAt(data, q.Offset); err != nil {
			return nil, err
		}
		return map[string]any{"bytes": data}, nil
	case "open":
		if f != nil {
			f.Close()
			delete(b.files, q.ID)
		}
		flags := os.O_RDWR
		if st, err := os.Lstat(path); err != nil {
			if errors.Is(err, os.ErrNotExist) && q.Offset == 0 {
				flags |= os.O_CREATE | os.O_EXCL
			} else if errors.Is(err, os.ErrNotExist) {
				return nil, errors.New("本地断点文件已丢失")
			} else {
				return nil, err
			}
		} else if !st.Mode().IsRegular() || st.Size() < q.Offset {
			return nil, errors.New("本地断点不可用")
		}
		file, err := os.OpenFile(path, flags, 0600)
		if err != nil {
			return nil, err
		}
		b.files[q.ID] = file
		return nil, file.Truncate(q.Offset)
	case "write":
		if f == nil {
			return nil, errors.New("文件已关闭")
		}
		data, err := base64.StdEncoding.DecodeString(q.Bytes)
		if err != nil {
			return nil, err
		}
		st, err := f.Stat()
		if err != nil || q.Offset != st.Size() {
			return nil, errors.New("写入位置异常")
		}
		if _, err = f.WriteAt(data, q.Offset); err != nil {
			return nil, err
		}
		return nil, f.Sync()
	case "finish":
		if f == nil {
			return nil, errors.New("找不到临时文件")
		}
		st, err := f.Stat()
		if err != nil || st.Size() != q.Size {
			return nil, errors.New("文件长度不一致")
		}
		if q.Restored {
			digest := sha256.New()
			if _, err = io.Copy(digest, io.NewSectionReader(f, 0, q.Size)); err != nil || fmt.Sprintf("%x", digest.Sum(nil)) != q.Digest {
				return nil, errors.New("磁盘文件校验失败")
			}
		}
		if err = f.Close(); err != nil {
			return nil, err
		}
		delete(b.files, q.ID)
		name := strings.Trim(q.Name, ". ")
		if !filepath.IsLocal(name) || strings.ContainsAny(name, "/\\:") || strings.HasPrefix(name, ".brandy-") {
			return nil, errors.New("文件名无效")
		}
		ext := filepath.Ext(name)
		for n := 0; n < 10000; n++ {
			dest := name
			if n > 0 {
				dest = fmt.Sprintf("%s (%d)%s", strings.TrimSuffix(name, ext), n, ext)
			}
			// Link publishes an already complete file atomically without replacing an existing one.
			err = os.Link(path, filepath.Join(b.dir, dest))
			if errors.Is(err, fs.ErrExist) {
				continue
			}
			if err != nil {
				return nil, err
			}
			os.Remove(path)
			if info, err := os.Stat(filepath.Join(b.dir, dest)); err == nil && os.SameFile(st, info) {
				b.completed[q.ID] = info
			}
			return map[string]string{"name": "Downloads/Brandy/" + dest}, nil
		}
		return nil, errors.New("同名文件过多，请重命名后重试")
	case "discard", "close":
		if f != nil {
			f.Close()
			delete(b.files, q.ID)
		}
		if q.Op == "discard" {
			return nil, os.Remove(path)
		}
		return nil, nil
	}
	return nil, errors.New("不支持的传输操作")
}

// A loopback origin keeps WebCrypto available even if the configured website is down.
func offlinePage() (string, func()) {
	l, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return "", func() {}
	}
	dir, _ := fs.Sub(offlineFiles, "transfer")
	prefix := fmt.Sprintf("/%x/", rand.Text())
	mux := http.NewServeMux()
	mux.Handle(prefix, http.StripPrefix(prefix, http.FileServer(http.FS(dir))))
	srv := &http.Server{Handler: http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Host != l.Addr().String() {
			http.NotFound(w, r)
			return
		}
		w.Header().Set("Content-Security-Policy", "default-src 'self'; style-src 'unsafe-inline'; img-src 'self' blob:; media-src blob:; frame-src blob:; frame-ancestors 'none'")
		mux.ServeHTTP(w, r)
	}), ReadHeaderTimeout: 5 * time.Second}
	go srv.Serve(l)
	return "http://" + l.Addr().String() + prefix, func() { srv.Close() }
}
