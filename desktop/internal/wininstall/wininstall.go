// Package wininstall 集中封装 Windows 安装器与卸载器共用的注册表、快捷方式、
// 提权与进程处理逻辑。Brandy 桌面端固定安装到所有用户（Program Files + HKLM）。
package wininstall

import (
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"syscall"
	"time"
	"unsafe"

	"golang.org/x/sys/windows"
	"golang.org/x/sys/windows/registry"
)

const (
	// AppName 是应用名称、可执行文件名与快捷方式名。
	AppName = "Brandy"
	// AppID 是卸载注册表项的稳定标识。
	AppID = "com.glassous.brandy"
	// Publisher 写入卸载信息。
	Publisher = "Glassous"

	uninstallKey    = `Software\Microsoft\Windows\CurrentVersion\Uninstall\` + AppID
	uninstallKeyWow = `Software\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall\` + AppID
)

// Installed 描述一次已注册的安装。
type Installed struct {
	Dir         string
	Version     string
	Uninstaller string
}

func readString(root registry.Key, keyPath, name string) string {
	k, err := registry.OpenKey(root, keyPath, registry.QUERY_VALUE)
	if err != nil {
		return ""
	}
	defer k.Close()
	v, _, err := k.GetStringValue(name)
	if err != nil {
		return ""
	}
	return strings.TrimSpace(v)
}

// exeFromCommand 从「"C:\path\Uninstall.exe" /S」中取出可执行文件路径。
func exeFromCommand(cmd string) string {
	cmd = strings.TrimSpace(cmd)
	if cmd == "" {
		return ""
	}
	if cmd[0] == '"' {
		if end := strings.IndexByte(cmd[1:], '"'); end >= 0 {
			return cmd[1 : end+1]
		}
		return strings.Trim(cmd, `"`)
	}
	if i := strings.IndexAny(cmd, " "); i >= 0 {
		return cmd[:i]
	}
	return cmd
}

// DefaultDir 返回所有用户安装的默认目录（%ProgramFiles%\Brandy）。
func DefaultDir() string {
	if dir, err := windows.KnownFolderPath(windows.FOLDERID_ProgramFiles, windows.KF_FLAG_DEFAULT); err == nil && dir != "" {
		return filepath.Join(dir, AppName)
	}
	return filepath.Join(os.Getenv("ProgramFiles"), AppName)
}

// ExistingInstall 返回当前已注册的系统级安装信息。
func ExistingInstall() *Installed {
	location := readString(registry.LOCAL_MACHINE, uninstallKey, "InstallLocation")
	uninstaller := exeFromCommand(readString(registry.LOCAL_MACHINE, uninstallKey, "UninstallString"))
	if location == "" {
		if uninstaller == "" {
			return nil
		}
		location = filepath.Dir(uninstaller)
	}
	if location == "" {
		return nil
	}
	return &Installed{
		Dir:         filepath.Clean(location),
		Version:     readString(registry.LOCAL_MACHINE, uninstallKey, "DisplayVersion"),
		Uninstaller: uninstaller,
	}
}

// SamePath 判断两个目录是否为同一位置（忽略大小写与尾部分隔符）。
func SamePath(a, b string) bool {
	if a == "" || b == "" {
		return false
	}
	return strings.EqualFold(filepath.Clean(a), filepath.Clean(b))
}

// ValidateInstallDir 校验用户选择的安装目录。
func ValidateInstallDir(dir string) error {
	dir = strings.TrimSpace(dir)
	if dir == "" {
		return fmt.Errorf("请选择安装目录")
	}
	if !filepath.IsAbs(dir) {
		return fmt.Errorf("安装目录必须是完整路径")
	}
	clean := filepath.Clean(dir)
	vol := filepath.VolumeName(clean)
	if vol == "" || clean == vol || clean == vol+`\` {
		return fmt.Errorf("不能直接安装到磁盘根目录")
	}
	return nil
}

// WriteUninstallEntry 写入「应用和功能」中的卸载信息（HKLM，所有用户可见）。
func WriteUninstallEntry(dir, version string, sizeBytes int64) error {
	k, _, err := registry.CreateKey(registry.LOCAL_MACHINE, uninstallKey, registry.SET_VALUE|registry.QUERY_VALUE)
	if err != nil {
		return fmt.Errorf("打开卸载注册表项失败：%w", err)
	}
	defer k.Close()

	exe := filepath.Join(dir, AppName+".exe")
	uninstaller := filepath.Join(dir, "Uninstall.exe")
	values := map[string]string{
		"DisplayName":          AppName,
		"DisplayVersion":       version,
		"DisplayIcon":          exe,
		"Publisher":            Publisher,
		"InstallLocation":      dir,
		"InstallScope":         "all",
		"UninstallString":      `"` + uninstaller + `"`,
		"QuietUninstallString": `"` + uninstaller + `" /S`,
	}
	for name, v := range values {
		if err := k.SetStringValue(name, v); err != nil {
			return fmt.Errorf("写入 %s 失败：%w", name, err)
		}
	}
	for _, name := range []string{"NoModify", "NoRepair"} {
		if err := k.SetDWordValue(name, 1); err != nil {
			return fmt.Errorf("写入 %s 失败：%w", name, err)
		}
	}
	if sizeBytes > 0 {
		if err := k.SetDWordValue("EstimatedSize", uint32((sizeBytes+1023)/1024)); err != nil {
			return fmt.Errorf("写入 EstimatedSize 失败：%w", err)
		}
	}
	return nil
}

// RemoveUninstallEntry 清理卸载注册表项。
func RemoveUninstallEntry() {
	for _, root := range []registry.Key{registry.LOCAL_MACHINE, registry.CURRENT_USER} {
		for _, key := range []string{uninstallKey, uninstallKeyWow} {
			_ = registry.DeleteKey(root, key)
		}
	}
}

func startMenuDir() string {
	if dir, err := windows.KnownFolderPath(windows.FOLDERID_CommonPrograms, windows.KF_FLAG_DEFAULT); err == nil && dir != "" {
		return dir
	}
	return filepath.Join(os.Getenv("ProgramData"), `Microsoft\Windows\Start Menu\Programs`)
}

func desktopDir() string {
	if dir, err := windows.KnownFolderPath(windows.FOLDERID_PublicDesktop, windows.KF_FLAG_DEFAULT); err == nil && dir != "" {
		return dir
	}
	return filepath.Join(os.Getenv("PUBLIC"), "Desktop")
}

func userStartMenuDir() string {
	if dir, err := windows.KnownFolderPath(windows.FOLDERID_Programs, windows.KF_FLAG_DEFAULT); err == nil && dir != "" {
		return dir
	}
	return filepath.Join(os.Getenv("APPDATA"), `Microsoft\Windows\Start Menu\Programs`)
}

func userDesktopDir() string {
	if dir, err := windows.KnownFolderPath(windows.FOLDERID_Desktop, windows.KF_FLAG_DEFAULT); err == nil && dir != "" {
		return dir
	}
	return filepath.Join(os.Getenv("USERPROFILE"), "Desktop")
}

func hideWindow(cmd *exec.Cmd) {
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true, CreationFlags: windows.CREATE_NO_WINDOW}
}

func psQuote(s string) string {
	return "'" + strings.ReplaceAll(s, "'", "''") + "'"
}

// CreateShortcuts 为所有用户创建开始菜单与可选的桌面快捷方式。
func CreateShortcuts(dir string, desktop, startMenu bool) error {
	target := filepath.Join(dir, AppName+".exe")
	var lines []string
	lines = append(lines, "$ErrorActionPreference = 'Stop'")
	lines = append(lines, "$ws = New-Object -ComObject WScript.Shell")
	lines = append(lines, "function New-Shortcut([string]$path, [string]$target) {")
	lines = append(lines, "  $link = $ws.CreateShortcut($path)")
	lines = append(lines, "  $link.TargetPath = $target")
	lines = append(lines, "  $link.WorkingDirectory = Split-Path -Parent $target")
	lines = append(lines, "  $link.IconLocation = $target + ',0'")
	lines = append(lines, "  $link.Description = 'Brandy 即时通讯与云盘'")
	lines = append(lines, "  $link.Save()")
	lines = append(lines, "}")

	if startMenu {
		startPath := filepath.Join(startMenuDir(), AppName+".lnk")
		lines = append(lines, "New-Item -ItemType Directory -Force -Path "+psQuote(filepath.Dir(startPath))+" | Out-Null")
		lines = append(lines, "New-Shortcut "+psQuote(startPath)+" "+psQuote(target))
	}
	if desktop {
		desktopPath := filepath.Join(desktopDir(), AppName+".lnk")
		lines = append(lines, "New-Item -ItemType Directory -Force -Path "+psQuote(filepath.Dir(desktopPath))+" | Out-Null")
		lines = append(lines, "New-Shortcut "+psQuote(desktopPath)+" "+psQuote(target))
	}
	if len(lines) == 8 {
		return nil
	}
	return runPowerShell(lines)
}

func runPowerShell(lines []string) error {
	script := strings.Join(lines, "\r\n") + "\r\n"
	f, err := os.CreateTemp("", "brandy-setup-*.ps1")
	if err != nil {
		return err
	}
	path := f.Name()
	defer os.Remove(path)
	// Windows PowerShell 5.1 需要 BOM 才能正确读取含中文的 UTF-8 脚本。
	if _, err := f.WriteString("\ufeff" + script); err != nil {
		f.Close()
		return err
	}
	if err := f.Close(); err != nil {
		return err
	}

	cmd := exec.Command("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File", path)
	hideWindow(cmd)
	out, err := cmd.CombinedOutput()
	if err != nil {
		msg := strings.TrimSpace(string(out))
		if msg == "" {
			msg = err.Error()
		}
		return fmt.Errorf("创建快捷方式失败：%s", msg)
	}
	return nil
}

// RemoveShortcuts 删除所有用户与当前用户位置中的 Brandy 快捷方式（尽力而为）。
func RemoveShortcuts() {
	for _, path := range []string{
		filepath.Join(startMenuDir(), AppName+".lnk"),
		filepath.Join(desktopDir(), AppName+".lnk"),
		filepath.Join(userStartMenuDir(), AppName+".lnk"),
		filepath.Join(userDesktopDir(), AppName+".lnk"),
	} {
		_ = os.Remove(path)
	}
}

// KillRunning 结束可能占用安装目录的 Brandy 进程。
func KillRunning() {
	cmd := exec.Command("taskkill.exe", "/IM", AppName+".exe", "/F")
	hideWindow(cmd)
	_ = cmd.Run()
	time.Sleep(300 * time.Millisecond)
}

// RemoveProgramFiles 删除安装目录中的程序文件，保留正在运行的卸载程序。
func RemoveProgramFiles(dir string) error {
	entries, err := os.ReadDir(dir)
	if err != nil {
		if os.IsNotExist(err) {
			return nil
		}
		return fmt.Errorf("读取安装目录失败：%w", err)
	}
	var failed []string
	for _, entry := range entries {
		name := entry.Name()
		if strings.EqualFold(name, "Uninstall.exe") {
			continue
		}
		path := filepath.Join(dir, name)
		var removeErr error
		for attempt := 0; attempt < 5; attempt++ {
			if removeErr = os.RemoveAll(path); removeErr == nil {
				break
			}
			time.Sleep(300 * time.Millisecond)
		}
		if removeErr != nil {
			failed = append(failed, name)
		}
	}
	if len(failed) > 0 {
		return fmt.Errorf("无法删除文件：%s", strings.Join(failed, "、"))
	}
	return nil
}

// LaunchProgram 使用系统默认方式启动一个可执行程序。
func LaunchProgram(path string) error {
	file, err := windows.UTF16PtrFromString(path)
	if err != nil {
		return err
	}
	verb, _ := windows.UTF16PtrFromString("open")
	work, _ := windows.UTF16PtrFromString(filepath.Dir(path))
	return windows.ShellExecute(0, verb, file, nil, work, windows.SW_SHOWNORMAL)
}

// LaunchApp 启动已安装的桌面应用。
func LaunchApp(dir string) error {
	return LaunchProgram(filepath.Join(dir, AppName+".exe"))
}

var (
	user32          = syscall.NewLazyDLL("user32.dll")
	procMessageBoxW = user32.NewProc("MessageBoxW")
)

// MessageBoxError 显示一个系统级错误对话框。
func MessageBoxError(text, caption string) {
	t, _ := syscall.UTF16PtrFromString(text)
	c, _ := syscall.UTF16PtrFromString(caption)
	// MB_OK | MB_ICONERROR
	_, _, _ = procMessageBoxW.Call(0, uintptr(unsafe.Pointer(t)), uintptr(unsafe.Pointer(c)), 0x00000010)
}

// IsElevated 报告当前进程是否已获得管理员权限。
func IsElevated() bool {
	return windows.GetCurrentProcessToken().IsElevated()
}

// RelaunchElevated 以管理员权限重新启动自身（UAC）。
func RelaunchElevated() error {
	exe, err := os.Executable()
	if err != nil {
		return err
	}
	file, err := windows.UTF16PtrFromString(exe)
	if err != nil {
		return err
	}
	var params *uint16
	if len(os.Args) > 1 {
		escaped := make([]string, 0, len(os.Args)-1)
		for _, arg := range os.Args[1:] {
			escaped = append(escaped, syscall.EscapeArg(arg))
		}
		if params, err = windows.UTF16PtrFromString(strings.Join(escaped, " ")); err != nil {
			return err
		}
	}
	verb, _ := windows.UTF16PtrFromString("runas")
	work, _ := windows.UTF16PtrFromString(filepath.Dir(exe))
	return windows.ShellExecute(0, verb, file, params, work, windows.SW_SHOWNORMAL)
}

// ScheduleRemoveDir 等待当前卸载进程退出，删除卸载器自身与空的安装目录。
// 路径经环境变量传递，避免将用户指定的目录拼进脚本。
func ScheduleRemoveDir(dir string) {
	script := fmt.Sprintf(`Wait-Process -Id %d -ErrorAction SilentlyContinue
$d = $env:BRANDY_REMOVE_DIR
[IO.File]::Delete([IO.Path]::Combine($d, 'Uninstall.exe'))
try { [IO.Directory]::Delete($d, $false) } catch [IO.IOException] {}`, os.Getpid())
	cmd := exec.Command("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script)
	cmd.Dir = filepath.Dir(dir)
	cmd.Env = append(os.Environ(), "BRANDY_REMOVE_DIR="+dir)
	hideWindow(cmd)
	_ = cmd.Start()
}

// PurgeUserData 删除桌面端的本地数据、缓存与 WebView 数据目录。
// 该操作不可撤销，仅由用户在卸载器里显式选择「同时删除应用数据」时调用。
func PurgeUserData() {
	appData := strings.TrimSpace(os.Getenv("APPDATA"))
	localAppData := strings.TrimSpace(os.Getenv("LOCALAPPDATA"))
	var dirs []string
	if appData != "" {
		dirs = append(dirs,
			filepath.Join(appData, AppName),
			filepath.Join(appData, AppID),
		)
	}
	if localAppData != "" {
		dirs = append(dirs,
			filepath.Join(localAppData, AppName),
			filepath.Join(localAppData, AppID),
		)
	}
	for _, dir := range dirs {
		_ = os.RemoveAll(dir)
	}
}
