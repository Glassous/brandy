param(
    [string]$Version = "1.0.0",
    [ValidateSet("amd64", "arm64")]
    [string]$Arch = "amd64",
    [string]$OutputDir = "",
    [switch]$SkipInstaller
)

$ErrorActionPreference = 'Stop'
$env:CGO_ENABLED = '0'

$DesktopDir = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
if ([string]::IsNullOrWhiteSpace($OutputDir)) {
    $OutputDir = Join-Path $DesktopDir "release-out"
}
New-Item -ItemType Directory -Force -Path $OutputDir | Out-Null
$OutputDir = (Resolve-Path $OutputDir).Path

$ArchSuffix = "-$Arch"

Write-Host "==> 构建 Brandy 桌面端 (windows/$Arch, version=$Version)"
Push-Location $DesktopDir
try {
    $env:MYGO_LDFLAGS = "-s -w"
    go tool mygo build -platform "windows/$Arch" -skip-installer -skip-dmg -version "$Version"
    if ($LASTEXITCODE -ne 0) { throw "桌面端构建失败，退出码 $LASTEXITCODE" }
} finally {
    Remove-Item Env:MYGO_LDFLAGS -ErrorAction SilentlyContinue
    Pop-Location
}

$DesktopExe = Join-Path $DesktopDir "dist\windows-$Arch\Brandy.exe"
if (-not (Test-Path $DesktopExe)) {
    throw "未找到桌面端输出：$DesktopExe"
}

$PortableZip = Join-Path $OutputDir "Brandy-$Version-windows$ArchSuffix-portable.zip"
Write-Host "==> 打包便携版：$PortableZip"
if (Test-Path -LiteralPath $PortableZip) { Remove-Item -LiteralPath $PortableZip }
Compress-Archive -LiteralPath $DesktopExe -DestinationPath $PortableZip -CompressionLevel Optimal

if ($SkipInstaller) {
    Write-Host "==> 已跳过安装包构建（-SkipInstaller）"
    exit 0
}

try {
    Write-Host "==> 构建图形化安装/卸载程序基础可执行文件"
    Push-Location $DesktopDir
    try {
        $env:MYGO_LDFLAGS = "-s -w -X main.version=$Version"
        go tool mygo build `
            -platform "windows/$Arch" `
            -skip-installer `
            -skip-dmg `
            -version "$Version" `
            packaging/windows/setup
        if ($LASTEXITCODE -ne 0) { throw "安装程序构建失败，退出码 $LASTEXITCODE" }
    } finally {
        Remove-Item Env:MYGO_LDFLAGS -ErrorAction SilentlyContinue
        Pop-Location
    }

    $RawSetup = Join-Path $DesktopDir "dist\winsetup\windows-$Arch\Brandy Setup.exe"
    if (-not (Test-Path $RawSetup)) {
        throw "未找到安装程序输出：$RawSetup"
    }

    $SetupExe = Join-Path $OutputDir "Brandy-$Version-windows$ArchSuffix-setup.exe"
    Write-Host "==> 打包安装引导程序：$SetupExe"
    Push-Location $DesktopDir
    try {
        go run ./cmd/packsetup $SetupExe $RawSetup $DesktopExe
        if ($LASTEXITCODE -ne 0) { throw "安装包打包失败，退出码 $LASTEXITCODE" }
    } finally {
        Pop-Location
    }
} finally {
    Remove-Item (Join-Path $DesktopDir "dist\winsetup") -Recurse -Force -ErrorAction SilentlyContinue
}

$SumFile = Join-Path $OutputDir "SHA256SUMS.txt"
$lines = @()
foreach ($file in @($SetupExe, $PortableZip)) {
    $hash = (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash.ToLowerInvariant()
    $lines += "$hash  $(Split-Path -Leaf $file)"
}
Set-Content -LiteralPath $SumFile -Value $lines -Encoding ASCII
Write-Host "==> 校验文件：$SumFile"
Write-Host "==> 发布包生成完成：$OutputDir"
