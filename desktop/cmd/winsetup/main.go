package main

import (
	"embed"
	"fmt"
	"io/fs"
	"log"
	"os"
	"path/filepath"
	"strings"

	"github.com/egoist/mygo"

	"github.com/Glassous/brandy/desktop/internal/setupzip"
	"github.com/Glassous/brandy/desktop/internal/windowcontrols"
	"github.com/Glassous/brandy/desktop/internal/wininstall"
)

// version 在构建时通过 -ldflags "-X main.version=..." 注入。
var version = "1.0.0"

//go:embed web
var webAssets embed.FS

type cliOptions struct {
	silent    bool
	dir       string
	clearData bool
}

func parseArgs(args []string) cliOptions {
	var o cliOptions
	for _, a := range args {
		lower := strings.ToLower(a)
		switch {
		case lower == "/s" || lower == "--silent":
			o.silent = true
		case strings.HasPrefix(lower, "/d="):
			o.dir = strings.TrimSpace(a[3:])
		case lower == "/cleardata":
			o.clearData = true
		}
	}
	return o
}

func fail(silent bool, title, text string) {
	if !silent {
		wininstall.MessageBoxError(text, title)
	}
	fmt.Fprintln(os.Stderr, text)
}

func fileExists(path string) bool {
	info, err := os.Stat(path)
	return err == nil && !info.IsDir()
}

func installedSize(dir string) int64 {
	var total int64
	for _, name := range []string{setupzip.AppExe, setupzip.Uninstaller} {
		if info, err := os.Stat(filepath.Join(dir, name)); err == nil {
			total += info.Size()
		}
	}
	return total
}

func main() {
	exe, err := os.Executable()
	if err != nil {
		fail(false, "Brandy 安装程序", "无法定位安装程序："+err.Error())
		os.Exit(1)
	}
	opts := parseArgs(os.Args[1:])

	payload, err := setupzip.Open(exe)
	if err != nil {
		fail(opts.silent, "Brandy 安装程序", "安装包不完整或已损坏，请重新下载："+err.Error())
		os.Exit(1)
	}

	if !wininstall.IsElevated() {
		payload.Close()
		if err := wininstall.RelaunchElevated(); err != nil {
			fail(opts.silent, "Brandy 安装程序", "安装到所有用户需要管理员权限，请允许以管理员身份运行。")
			os.Exit(1)
		}
		return
	}

	uninstaller := payload.IsUninstaller()
	title := "Brandy 安装程序"
	if uninstaller {
		title = "Brandy 卸载程序"
	}

	if uninstaller {
		dir := filepath.Clean(filepath.Dir(exe))
		registered := wininstall.ExistingInstall()
		if (registered == nil || !wininstall.SamePath(registered.Dir, dir)) && !fileExists(filepath.Join(dir, setupzip.AppExe)) {
			payload.Close()
			fail(opts.silent, title, "请在 Brandy 的安装目录中运行卸载程序。")
			os.Exit(1)
		}
		if opts.silent {
			err := runUninstallSilent(dir, opts.clearData)
			payload.Close()
			if err != nil {
				fail(true, title, "卸载失败："+err.Error())
				os.Exit(1)
			}
			wininstall.ScheduleRemoveDir(dir)
			return
		}
		code, removeDir := runGUI(payload, true, dir, title)
		payload.Close()
		if removeDir != "" {
			wininstall.ScheduleRemoveDir(removeDir)
		}
		os.Exit(code)
	}

	if opts.silent {
		dir := opts.dir
		if dir == "" {
			dir = wininstall.DefaultDir()
		}
		if existing := wininstall.ExistingInstall(); existing != nil && opts.dir == "" {
			dir = existing.Dir
		}
		err := runInstallSilent(payload, dir, opts)
		payload.Close()
		if err != nil {
			fail(true, title, "安装失败："+err.Error())
			os.Exit(1)
		}
		return
	}

	code, _ := runGUI(payload, false, "", title)
	payload.Close()
	os.Exit(code)
}

// runGUI 启动图形化安装/卸载窗口，返回退出码与需要在退出后清理的目录。
func runGUI(payload *setupzip.Payload, uninstaller bool, installDir, title string) (int, string) {
	mygo.App.SetName("Brandy Setup")

	sub, err := fs.Sub(webAssets, "web")
	if err != nil {
		wininstall.MessageBoxError("无法加载安装界面："+err.Error(), title)
		return 1, ""
	}
	mygo.SetFrontend(sub)

	svc := newSetupService(payload, uninstaller, installDir)
	mygo.Bind(svc)

	mygo.App.WhenReady(func() {
		win := mygo.NewWindow(mygo.WindowOptions{
			Title:             title,
			URL:               "/",
			Width:             960,
			Height:            660,
			MinWidth:          860,
			MinHeight:         600,
			BackgroundColor:   "#f5f6fa",
			TitleBarStyle:     mygo.TitleBarHidden,
			HideWindowButtons: true,
			Hidden:            true,
			Page: mygo.PageOptions{
				PreloadScript: windowcontrols.Script,
			},
		})
		svc.attachWindow(win)
		win.OnReadyToShow(func() {
			win.Center()
			win.Show()
		})
		win.OnClose(func(e *mygo.CloseEvent) {
			if svc.Busy() {
				e.PreventDefault()
			}
		})
	})

	if err := mygo.App.Run(); err != nil {
		log.Println(err)
		return 1, ""
	}
	if svc.UninstallCompleted() {
		return 0, svc.InstallDir()
	}
	return 0, ""
}
