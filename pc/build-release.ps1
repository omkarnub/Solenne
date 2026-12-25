# Solenne PC v1.0.0 — All-in-One NSIS Installer Builder
# Bundles Solenne PC + standalone Face Studio + minimal ADB into a single Windows installer.
$ErrorActionPreference = "Stop"

$PcDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$RootDir = Split-Path -Parent $PcDir
$FaceStudioDir = Join-Path $RootDir "face-studio"
$BundleDir = Join-Path $PcDir "bundle-resources"
$FsOutDir = Join-Path $BundleDir "face-studio"
$AdbOutDir = Join-Path $BundleDir "adb"

Write-Host "[1/3] Building standalone Face Studio (--release)..." -ForegroundColor Cyan
Push-Location $FaceStudioDir
cargo build --release
Pop-Location

New-Item -ItemType Directory -Force -Path $FsOutDir | Out-Null
Copy-Item -Force (Join-Path $FaceStudioDir "target\release\solenne-face-studio.exe") (Join-Path $FsOutDir "solenne-face-studio.exe")
$FsAssetsSrc = Join-Path $FaceStudioDir "assets"
$FsAssetsDst = Join-Path $FsOutDir "assets"
if (Test-Path $FsAssetsDst) { Remove-Item -Recurse -Force $FsAssetsDst }
Copy-Item -Recurse -Force $FsAssetsSrc $FsAssetsDst
Write-Host "      Bundled Face Studio + assets." -ForegroundColor Green

Write-Host "[2/3] Staging minimal ADB (for zero-setup Wired USB)..." -ForegroundColor Cyan
$AdbCandidates = @(
    (Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"),
    "C:\platform-tools\adb.exe"
)
$WhereAdb = Get-Command adb -ErrorAction SilentlyContinue
if ($WhereAdb) { $AdbCandidates += $WhereAdb.Source }

$AdbExe = $AdbCandidates | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
if ($AdbExe) {
    $AdbDir = Split-Path -Parent $AdbExe
    New-Item -ItemType Directory -Force -Path $AdbOutDir | Out-Null
    foreach ($f in @("adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll")) {
        $src = Join-Path $AdbDir $f
        if (Test-Path $src) {
            Copy-Item -Force $src (Join-Path $AdbOutDir $f)
        }
    }
    Write-Host "      Bundled ADB from $AdbDir" -ForegroundColor Green
} else {
    Write-Warning "adb.exe not found on this PC — Wired USB will still work if Android Platform Tools are installed."
}

Write-Host "[3/3] Building Solenne PC NSIS Installer (cargo tauri build)..." -ForegroundColor Cyan
Push-Location $PcDir
cargo tauri build
Pop-Location

Write-Host "`nDone! Installer output:" -ForegroundColor Green
Get-ChildItem (Join-Path $PcDir "target\release\bundle\nsis\*.exe") -ErrorAction SilentlyContinue | ForEach-Object {
    Write-Host "  -> $($_.FullName)" -ForegroundColor White
}
