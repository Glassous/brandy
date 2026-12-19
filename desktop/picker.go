package main

import (
	"context"
	"crypto/rand"
	"embed"
	"encoding/base64"
	"errors"
	"io/fs"
	"os"
	"path/filepath"
	"sync"

	"github.com/egoist/mygo"
)

// Only this bundled modal can browse the filesystem. The online page receives
// random handles for confirmed files, never a directory listing or local path.
//
//go:embed picker/*
var pickerAssets embed.FS

type pickedFile struct {
	ID       string `json:"id"`
	Name     string `json:"name"`
	Size     int64  `json:"size"`
	Modified int64  `json:"lastModified"`
}
type sourceFile struct {
	path string
	info fs.FileInfo
}
type pickerSession struct {
	window   *mygo.Window
	multiple bool
	dark     bool
	closed   chan struct{}
	result   []pickedFile
}
type filePicker struct {
	mu      sync.Mutex
	main    *mygo.Window
	active  *pickerSession
	files   map[string]sourceFile
	lastDir string
}

func installPicker() *filePicker {
	sub, err := fs.Sub(pickerAssets, "picker")
	if err != nil {
		panic(err)
	}
	mygo.SetFrontend(sub)
	p := &filePicker{files: make(map[string]sourceFile)}
	mygo.BindAs("FilePicker", p)
	return p
}

var errPicker = errors.New("请从本机文件选择器操作")
var errSource = errors.New("源文件不可用或已更改，请重新选择")

const readLimit = 256 * 1024

func (p *filePicker) reset() {
	p.mu.Lock()
	clear(p.files)
	p.lastDir = ""
	p.mu.Unlock()
}

func (p *filePicker) mainCaller(ctx context.Context) bool {
	p.mu.Lock()
	defer p.mu.Unlock()
	return p.main != nil && mygo.CallerWindow(ctx) == p.main
}

func (p *filePicker) modal(ctx context.Context) (*pickerSession, error) {
	p.mu.Lock()
	defer p.mu.Unlock()
	s := p.active
	if s == nil || s.window == nil || mygo.CallerWindow(ctx) != s.window {
		return nil, errPicker
	}
	return s, nil
}

func (p *filePicker) Open(ctx context.Context, multiple, dark bool) ([]pickedFile, error) {
	if !p.mainCaller(ctx) {
		return nil, errPicker
	}
	s := &pickerSession{multiple: multiple, dark: dark, closed: make(chan struct{})}
	p.mu.Lock()
	if p.active != nil {
		p.mu.Unlock()
		return nil, errors.New("已有文件选择窗口")
	}
	p.active = s
	p.mu.Unlock()
	defer func() { p.mu.Lock(); p.active = nil; p.mu.Unlock() }()
	background, pageURL := "#f5f6fb", "/"
	if dark {
		background, pageURL = "#12141d", "/?dark=1"
	}
	w := mygo.NewWindow(mygo.WindowOptions{
		Title: "选择文件 · Brandy", Parent: mygo.CallerWindow(ctx), Modal: true, SkipTaskbar: true,
		Width: 900, Height: 610, MinWidth: 670, MinHeight: 440, DisableMinimize: true,
		BackgroundColor: background, TitleBarStyle: mygo.TitleBarHidden, HideWindowButtons: true, Hidden: true,
	})
	p.mu.Lock()
	s.window = w
	p.mu.Unlock()
	w.OnReadyToShow(w.Show)
	w.OnClosed(func() { close(s.closed) })
	w.Page().OnWillNavigate(func(e *mygo.NavigateEvent) { e.PreventDefault() })
	w.Page().OnDidFailLoad(func(_ *mygo.LoadError) { w.Close() })
	if err := w.Page().LoadURL(pageURL); err != nil {
		w.Destroy()
		return nil, err
	}
	select {
	case <-ctx.Done():
		w.Destroy()
		return nil, ctx.Err()
	case <-s.closed:
		p.mu.Lock()
		defer p.mu.Unlock()
		return s.result, nil
	}
}

type place struct {
	Label string `json:"label"`
	Path  string `json:"path"`
	Icon  string `json:"icon"`
}
type entry struct {
	Name     string `json:"name"`
	Path     string `json:"path"`
	Folder   bool   `json:"folder"`
	Size     int64  `json:"size"`
	Modified int64  `json:"modified"`
}
type listing struct {
	Entries []entry `json:"entries"`
	Trail   []place `json:"trail"`
}

func (p *filePicker) Start(ctx context.Context) (map[string]any, error) {
	s, err := p.modal(ctx)
	if err != nil {
		return nil, err
	}
	p.mu.Lock()
	dir := p.lastDir
	p.mu.Unlock()
	return map[string]any{"places": pickerPlaces(), "last": dir, "multiple": s.multiple, "dark": s.dark}, nil
}

func (p *filePicker) List(ctx context.Context, dir string) (listing, error) {
	if _, err := p.modal(ctx); err != nil {
		return listing{}, err
	}
	return listFolder(ctx, dir)
}

func listFolder(ctx context.Context, dir string) (listing, error) {
	var result listing
	if !filepath.IsAbs(dir) {
		return result, errors.New("无效的文件夹")
	}
	dir = filepath.Clean(dir)
	items, err := os.ReadDir(dir)
	if err != nil {
		return result, errors.New("无法访问这个文件夹，可尝试系统选择器")
	}
	for current := dir; ; current = filepath.Dir(current) {
		name := filepath.Base(current)
		if filepath.Dir(current) == current {
			name = current
		}
		result.Trail = append(result.Trail, place{name, current, "folder"})
		if current == filepath.Dir(current) {
			break
		}
	}
	result.Entries = make([]entry, 0, len(items))
	for _, item := range items {
		if err := ctx.Err(); err != nil {
			return listing{}, err
		}
		name := item.Name()
		path := filepath.Join(dir, name)
		// 跟随符号链接与目录联接，按目标类型展示文件夹或文件，不隐藏点开头和系统隐藏项。
		info, err := os.Stat(path)
		if err != nil || (!info.IsDir() && !info.Mode().IsRegular()) {
			continue
		}
		result.Entries = append(result.Entries, entry{name, path, info.IsDir(), info.Size(), info.ModTime().UnixMilli()})
	}
	return result, nil
}

func (p *filePicker) Browse(ctx context.Context, dir string) ([]entry, error) {
	s, err := p.modal(ctx)
	if err != nil {
		return nil, err
	}
	paths, err := mygo.Dialog.Open(mygo.OpenDialogOptions{Parent: s.window, Title: "选择文件", Multiple: s.multiple, DefaultPath: dir})
	if err != nil {
		return nil, err
	}
	var entries []entry
	for _, path := range paths {
		info, err := os.Stat(path)
		if err != nil || !info.Mode().IsRegular() {
			return nil, errSource
		}
		entries = append(entries, entry{info.Name(), path, false, info.Size(), info.ModTime().UnixMilli()})
	}
	return entries, nil
}

func (p *filePicker) Confirm(ctx context.Context, paths []string) error {
	s, err := p.modal(ctx)
	if err != nil {
		return err
	}
	if !s.multiple && len(paths) != 1 {
		return errors.New("请选择一个文件")
	}
	files, refs, err := prepareSources(paths)
	if err != nil {
		return err
	}
	p.mu.Lock()
	if p.active != s || s.result != nil || ctx.Err() != nil {
		p.mu.Unlock()
		return errPicker
	}
	for id, ref := range refs {
		p.files[id] = ref
	}
	p.lastDir = filepath.Dir(paths[0])
	s.result = files
	p.mu.Unlock()
	s.window.Close()
	return nil
}

// A batch is published only after all files have been checked. Nothing is
// copied into a web buffer here, and no descriptor stays open while idle.
func prepareSources(paths []string) ([]pickedFile, map[string]sourceFile, error) {
	if len(paths) == 0 || len(paths) > 64 {
		return nil, nil, errors.New("每次可选择 1 至 64 个文件")
	}
	refs := make(map[string]sourceFile, len(paths))
	files := make([]pickedFile, 0, len(paths))
	for _, path := range paths {
		if !filepath.IsAbs(path) {
			return nil, nil, errSource
		}
		info, err := os.Stat(path)
		if err != nil || !info.Mode().IsRegular() {
			return nil, nil, errSource
		}
		f, err := os.Open(path)
		if err != nil {
			return nil, nil, errSource
		}
		st, err := f.Stat()
		f.Close()
		if err != nil || !st.Mode().IsRegular() || !os.SameFile(info, st) {
			return nil, nil, errSource
		}
		id := rand.Text()
		refs[id] = sourceFile{path, st}
		files = append(files, pickedFile{id, st.Name(), st.Size(), st.ModTime().UnixMilli()})
	}
	return files, refs, nil
}

func (p *filePicker) Read(ctx context.Context, id string, offset, length int64) (string, error) {
	if !p.mainCaller(ctx) {
		return "", errPicker
	}
	p.mu.Lock()
	ref := p.files[id]
	p.mu.Unlock()
	return ref.read(offset, length)
}

func (ref sourceFile) read(offset, length int64) (string, error) {
	if ref.info == nil || offset < 0 || length < 0 || length > readLimit || offset > ref.info.Size()-length {
		return "", errSource
	}
	f, err := os.Open(ref.path)
	if err != nil {
		return "", errSource
	}
	defer f.Close()
	info, err := f.Stat()
	if err != nil || !os.SameFile(info, ref.info) || info.Size() != ref.info.Size() || !info.ModTime().Equal(ref.info.ModTime()) {
		return "", errSource
	}
	data := make([]byte, length)
	if _, err = f.ReadAt(data, offset); err != nil {
		return "", errSource
	}
	return base64.StdEncoding.EncodeToString(data), nil
}

func (p *filePicker) Release(ctx context.Context, ids []string) error {
	if !p.mainCaller(ctx) {
		return errPicker
	}
	p.mu.Lock()
	defer p.mu.Unlock()
	for _, id := range ids {
		delete(p.files, id)
	}
	return nil
}
