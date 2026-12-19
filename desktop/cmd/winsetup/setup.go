package main

import (
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"sync"

	"github.com/egoist/mygo"

	"github.com/Glassous/brandy/desktop/internal/setupzip"
	"github.com/Glassous/brandy/desktop/internal/wininstall"
)

// Progress 通过事件推送给安装界面，用于更新步骤列表与进度条。
type Progress struct {
	Index    int     `json:"index"`
	Total    int     `json:"total"`
	Step     string  `json:"step"`
	State    string  `json:"state"` // active / done / failed
	Fraction float64 `json:"fraction"`
	Message  string  `json:"message"`
}

// ExistingInstall 描述当前已安装的 Brandy。
type ExistingInstall struct {
	Dir     string `json:"dir"`
	Version string `json:"version"`
}

// Info 是安装界面初始化时获取的环境信息。
type Info struct {
	Mode       string           `json:"mode"` // install / uninstall
	Version    string           `json:"version"`
	AppName    string           `json:"appName"`
	DefaultDir string           `json:"defaultDir"`
	Existing   *ExistingInstall `json:"existing,omitempty"`
	InstallDir string           `json:"installDir,omitempty"`
}

// InstallOptions 是用户在安装界面选择的选项。
type InstallOptions struct {
	Dir               string `json:"dir"`
	DesktopShortcut   bool   `json:"desktopShortcut"`
	StartMenuShortcut bool   `json:"startMenuShortcut"`
}

// UninstallOptions 是用户在卸载界面选择的选项。
type UninstallOptions struct {
	ClearData bool `json:"clearData"`
}

var progressEvent = mygo.NewEvent[Progress]("setup-progress")

// Setup 暴露给安装界面的方法集合。
type Setup struct {
	payload     *setupzip.Payload
	uninstaller bool
	version     string

	mu            sync.Mutex
	win           *mygo.Window
	installDir    string
	busy          bool
	uninstallDone bool
}

func newSetupService(payload *setupzip.Payload, uninstaller bool, installDir string) *Setup {
	return &Setup{
		payload:     payload,
		uninstaller: uninstaller,
		version:     version,
		installDir:  installDir,
	}
}

func (s *Setup) attachWindow(win *mygo.Window) {
	s.mu.Lock()
	s.win = win
	s.mu.Unlock()
}

// Busy 报告是否正在执行安装或卸载步骤。
func (s *Setup) Busy() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.busy
}

// UninstallCompleted 报告卸载是否已成功完成。
func (s *Setup) UninstallCompleted() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.uninstallDone
}

// InstallDir 返回当前安装目录（卸载模式下为卸载器所在目录）。
func (s *Setup) InstallDir() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.installDir
}

// Info 返回安装界面所需的初始信息。
func (s *Setup) Info() Info {
	info := Info{
		Mode:       "install",
		Version:    s.version,
		AppName:    wininstall.AppName,
		DefaultDir: wininstall.DefaultDir(),
	}
	if s.uninstaller {
		info.Mode = "uninstall"
		info.InstallDir = s.InstallDir()
		return info
	}
	if existing := wininstall.ExistingInstall(); existing != nil {
		info.Existing = &ExistingInstall{Dir: existing.Dir, Version: existing.Version}
		if existing.Dir != "" {
			info.DefaultDir = existing.Dir
		}
	}
	return info
}

// BrowseDir 打开系统文件夹选择对话框。
func (s *Setup) BrowseDir(current string) string {
	if s.Busy() {
		return ""
	}
	if strings.TrimSpace(current) == "" {
		current = wininstall.DefaultDir()
	}
	s.mu.Lock()
	win := s.win
	s.mu.Unlock()
	paths, err := mygo.Dialog.Open(mygo.OpenDialogOptions{
		Parent:      win,
		Title:       "选择 Brandy 安装目录",
		DefaultPath: current,
		ButtonLabel: "选择文件夹",
		Directory:   true,
	})
	if err != nil || len(paths) == 0 {
		return ""
	}
	return paths[0]
}

// Install 执行图形化安装流程，返回空字符串表示成功，否则返回错误信息。
func (s *Setup) Install(opts InstallOptions) string {
	if s.uninstaller {
		return "当前程序为卸载程序，无法执行安装"
	}
	if !s.begin() {
		return "正在执行操作，请稍候"
	}
	defer s.end()

	dir := strings.TrimSpace(opts.Dir)
	if dir == "" {
		dir = wininstall.DefaultDir()
	}
	dir = filepath.Clean(dir)
	if err := wininstall.ValidateInstallDir(dir); err != nil {
		return err.Error()
	}

	s.mu.Lock()
	s.installDir = dir
	s.mu.Unlock()

	steps := buildInstallSteps(s, dir, opts)
	return s.runSteps(steps)
}

// Uninstall 执行图形化卸载流程，返回空字符串表示成功，否则返回错误信息。
func (s *Setup) Uninstall(opts UninstallOptions) string {
	if !s.uninstaller {
		return "当前程序为安装程序，无法执行卸载"
	}
	if !s.begin() {
		return "正在执行操作，请稍候"
	}
	defer s.end()

	dir := s.InstallDir()
	steps := buildUninstallSteps(s, dir, opts.ClearData)
	if errMsg := s.runSteps(steps); errMsg != "" {
		return errMsg
	}
	s.mu.Lock()
	s.uninstallDone = true
	s.mu.Unlock()
	return ""
}

// Launch 启动已安装的 Brandy。
func (s *Setup) Launch() string {
	dir := s.InstallDir()
	if dir == "" {
		return "未找到安装目录"
	}
	exe := filepath.Join(dir, setupzip.AppExe)
	if _, err := os.Stat(exe); err != nil {
		return fmt.Sprintf("无法启动 Brandy：%s", err.Error())
	}
	if err := wininstall.LaunchApp(dir); err != nil {
		return fmt.Sprintf("无法启动 Brandy：%s", err.Error())
	}
	return ""
}

// Quit 结束安装程序。
func (s *Setup) Quit() {
	if s.Busy() {
		return
	}
	mygo.App.Quit()
}

func (s *Setup) begin() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.busy {
		return false
	}
	s.busy = true
	return true
}

func (s *Setup) end() {
	s.mu.Lock()
	s.busy = false
	s.mu.Unlock()
}

func (s *Setup) emit(p Progress) {
	progressEvent.Broadcast(p)
}

func buildInstallSteps(s *Setup, dir string, opts InstallOptions) []step {
	return []step{
		{"准备安装目录", func() error {
			if err := os.MkdirAll(dir, 0o755); err != nil {
				return fmt.Errorf("无法创建安装目录：%w", err)
			}
			return nil
		}},
		{"关闭正在运行的程序", func() error {
			wininstall.KillRunning()
			return nil
		}},
		{"写入程序文件", func() error {
			if err := s.payload.Extract(setupzip.AppExe, dir); err != nil {
				return fmt.Errorf("写入程序文件失败：%w", err)
			}
			return nil
		}},
		{"写入卸载程序", func() error {
			if err := s.payload.Extract(setupzip.Uninstaller, dir); err != nil {
				return fmt.Errorf("写入卸载程序失败：%w", err)
			}
			return nil
		}},
		{"创建快捷方式", func() error {
			return wininstall.CreateShortcuts(dir, opts.DesktopShortcut, opts.StartMenuShortcut)
		}},
		{"注册应用信息", func() error {
			return wininstall.WriteUninstallEntry(dir, s.version, installedSize(dir))
		}},
	}
}

func buildUninstallSteps(s *Setup, dir string, clearData bool) []step {
	steps := []step{
		{"关闭正在运行的程序", func() error {
			wininstall.KillRunning()
			return nil
		}},
		{"移除快捷方式", func() error {
			wininstall.RemoveShortcuts()
			return nil
		}},
		{"移除注册信息", func() error {
			wininstall.RemoveUninstallEntry()
			return nil
		}},
		{"删除程序文件", func() error {
			return wininstall.RemoveProgramFiles(dir)
		}},
	}
	if clearData {
		steps = append(steps, step{"清理应用数据", func() error {
			wininstall.PurgeUserData()
			return nil
		}})
	}
	return steps
}

func runInstallSilent(payload *setupzip.Payload, dir string, opts cliOptions) error {
	dir = strings.TrimSpace(dir)
	if err := wininstall.ValidateInstallDir(dir); err != nil {
		return err
	}
	wininstall.KillRunning()
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return fmt.Errorf("无法创建安装目录：%w", err)
	}
	if err := payload.Extract(setupzip.AppExe, dir); err != nil {
		return fmt.Errorf("写入程序文件失败：%w", err)
	}
	if err := payload.Extract(setupzip.Uninstaller, dir); err != nil {
		return fmt.Errorf("写入卸载程序失败：%w", err)
	}
	if err := wininstall.CreateShortcuts(dir, true, true); err != nil {
		return err
	}
	return wininstall.WriteUninstallEntry(dir, version, installedSize(dir))
}

func runUninstallSilent(dir string, clearData bool) error {
	wininstall.KillRunning()
	wininstall.RemoveShortcuts()
	wininstall.RemoveUninstallEntry()
	if err := wininstall.RemoveProgramFiles(dir); err != nil {
		return err
	}
	if clearData {
		wininstall.PurgeUserData()
	}
	return nil
}
