# Solenne PC v1.0.0 — All-in-One NSIS Installer Builder
# Bundles Solenne PC + standalone Face Studio (with OFL fonts only) + verified minimal ADB.
$ErrorActionPreference = "Stop"

$PcDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$RootDir = Split-Path -Parent $PcDir
$FaceStudioDir = Join-Path $RootDir "face-studio"
$FacesCoreFonts = Join-Path $RootDir "faces-core\fonts"
$BundleDir = Join-Path $PcDir "bundle-resources"
$FsOutDir = Join-Path $BundleDir "face-studio"
$AdbOutDir = Join-Path $BundleDir "adb"
$PinnedTauriCli = "@tauri-apps/cli@2.10.0"

Write-Host "[1/4] Building standalone Face Studio (--release)..." -ForegroundColor Cyan
Push-Location $FaceStudioDir
cargo build --release
$FsExit = $LASTEXITCODE
Pop-Location
if ($FsExit -ne 0) {
    throw "Face Studio release build failed with exit code $FsExit"
}

New-Item -ItemType Directory -Force -Path $FsOutDir | Out-Null
Copy-Item -Force (Join-Path $FaceStudioDir "target\release\solenne-face-studio.exe") (Join-Path $FsOutDir "solenne-face-studio.exe")
$FsAssetsSrc = Join-Path $FaceStudioDir "assets"
$FsAssetsDst = Join-Path $FsOutDir "assets"
if (Test-Path $FsAssetsDst) { Remove-Item -Recurse -Force $FsAssetsDst }
New-Item -ItemType Directory -Force -Path $FsAssetsDst | Out-Null

# Stage Face Studio assets WITHOUT proprietary local fonts; source fonts strictly from faces-core/fonts/
Get-ChildItem -Path $FsAssetsSrc -Force | Where-Object { $_.Name -ne "fonts" } | ForEach-Object {
    Copy-Item -Recurse -Force $_.FullName (Join-Path $FsAssetsDst $_.Name)
}
if (Test-Path $FacesCoreFonts) {
    $DstFonts = Join-Path $FsAssetsDst "fonts"
    Copy-Item -Recurse -Force $FacesCoreFonts $DstFonts
    $BlockedFonts = Get-ChildItem -Recurse -File -Path $DstFonts | Where-Object {
        $_.Name -match '^(SF-Pro|GoogleSansFlex)'
    }
    if ($BlockedFonts) {
        throw "Blocked proprietary font(s) found during staging: $($BlockedFonts.Name -join ', ')"
    }
}
Write-Host "      Bundled Face Studio + assets (OFL fonts only)." -ForegroundColor Green

Write-Host "[2/4] Staging verified minimal ADB (for zero-setup Wired USB)..." -ForegroundColor Cyan
$AdbCandidates = @(
    (Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"),
    "C:\platform-tools\adb.exe"
)
$WhereAdb = Get-Command adb -ErrorAction SilentlyContinue
if ($WhereAdb) { $AdbCandidates += $WhereAdb.Source }

$AdbExe = $AdbCandidates | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
if ($AdbExe) {
    $AdbDir = Split-Path -Parent $AdbExe
    $Verified = $true
    foreach ($f in @("adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll")) {
        $src = Join-Path $AdbDir $f
        if (Test-Path $src) {
            $sig = Get-AuthenticodeSignature -FilePath $src
            if ($sig.Status -ne "Valid" -or ($sig.SignerCertificate.Subject -notmatch "CN=Google LLC")) {
                Write-Warning "Skipping unverified ADB binary ($f): Status=$($sig.Status)"
                $Verified = $false
                break
            }
        }
    }
    if ($Verified) {
        New-Item -ItemType Directory -Force -Path $AdbOutDir | Out-Null
        foreach ($f in @("adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll")) {
            $src = Join-Path $AdbDir $f
            if (Test-Path $src) {
                Copy-Item -Force $src (Join-Path $AdbOutDir $f)
            }
        }
        Write-Host "      Bundled Google-signed ADB from $AdbDir" -ForegroundColor Green
    } else {
        Write-Warning "No verified Google-signed ADB staged — Wired USB will use system Platform Tools if installed."
    }
} else {
    Write-Warning "adb.exe not found on this PC — Wired USB will still work if Android Platform Tools are installed."
}

Write-Host "[3/4] Staging slim frontend into pc/frontend-dist/..." -ForegroundColor Cyan
& (Join-Path $PcDir "stage-frontend.ps1")
if ($LASTEXITCODE -and $LASTEXITCODE -ne 0) {
    throw "Frontend staging failed with exit code $LASTEXITCODE"
}

Write-Host "[4/4] Building Solenne PC NSIS Installer..." -ForegroundColor Cyan
Push-Location $PcDir
$HasCargoTauri = $false
try {
    cargo tauri --version 2>$null | Out-Null
    if ($LASTEXITCODE -eq 0) { $HasCargoTauri = $true }
} catch {}
if ($HasCargoTauri) {
    cargo tauri build
} else {
    Write-Host "      cargo-tauri not found; using pinned npx $PinnedTauriCli build..." -ForegroundColor Yellow
    npx --yes $PinnedTauriCli build
}
$BuildExit = $LASTEXITCODE
Pop-Location
if ($BuildExit -ne 0) {
    throw "Tauri NSIS build failed with exit code $BuildExit"
}

Write-Host "`nGenerating SHA256SUMS.txt..." -ForegroundColor Cyan
$NsisDir = Join-Path $PcDir "target\release\bundle\nsis"
$Installers = Get-ChildItem (Join-Path $NsisDir "*.exe") -ErrorAction SilentlyContinue | Sort-Object Name
if (-not $Installers) {
    throw "No NSIS installer .exe found in $NsisDir"
}
$ChecksumLines = foreach ($inst in $Installers) {
    $hash = (Get-FileHash -Path $inst.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    "$hash  $($inst.Name)"
}
$ChecksumsPath = Join-Path $NsisDir "SHA256SUMS.txt"
[System.IO.File]::WriteAllText($ChecksumsPath, ($ChecksumLines -join "`n") + "`n", [System.Text.Encoding]::ASCII)

Write-Host "`nDone! Installer output:" -ForegroundColor Green
foreach ($inst in $Installers) {
    Write-Host "  -> $($inst.FullName)" -ForegroundColor White
}
Write-Host "  -> $ChecksumsPath" -ForegroundColor White
Write-Host "NOTE: Sign SHA256SUMS.txt with your Ed25519 release key (SHA256SUMS.txt.sig) before publishing!" -ForegroundColor Yellow
