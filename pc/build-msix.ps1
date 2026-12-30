# Solenne Deck — Microsoft Store MSIX Builder (OmkarSingh.SolenneDeck / 9NN7L4MWN5ZV)
# Output: pc\target\SolenneDeck_2.0.0.0_x64.msix (unsigned — Microsoft Store signs automatically on upload)
$ErrorActionPreference = "Stop"

$PcDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$RootDir = Split-Path -Parent $PcDir
$FaceStudioDir = Join-Path $RootDir "face-studio"
$FacesCoreFonts = Join-Path $RootDir "faces-core\fonts"
$BundleDir = Join-Path $PcDir "bundle-resources"
$FsOutDir = Join-Path $BundleDir "face-studio"
$StageDir = Join-Path $PcDir "target\msix-stage"
$OutMsix = Join-Path $PcDir "target\SolenneDeck_2.0.0.0_x64.msix"

# Stop running Solenne processes so Windows doesn't hit os error 32 file locks
Get-Process solenne-pc, solenne-face-studio -ErrorAction SilentlyContinue | Stop-Process -Force

Write-Host "[1/4] Building standalone Face Studio (--release)..." -ForegroundColor Cyan
Push-Location $FaceStudioDir
cargo build --release
if ($LASTEXITCODE -ne 0) { Pop-Location; throw "Face Studio build failed" }
Pop-Location

New-Item -ItemType Directory -Force -Path $FsOutDir | Out-Null
Copy-Item -Force (Join-Path $FaceStudioDir "target\release\solenne-face-studio.exe") (Join-Path $FsOutDir "solenne-face-studio.exe")
$FsAssetsSrc = Join-Path $FaceStudioDir "assets"
$FsAssetsDst = Join-Path $FsOutDir "assets"
if (Test-Path $FsAssetsDst) { Remove-Item -Recurse -Force $FsAssetsDst }
New-Item -ItemType Directory -Force -Path $FsAssetsDst | Out-Null
Get-ChildItem -Path $FsAssetsSrc -Force | Where-Object { $_.Name -ne "fonts" } | ForEach-Object {
    Copy-Item -Recurse -Force $_.FullName (Join-Path $FsAssetsDst $_.Name)
}
if (Test-Path $FacesCoreFonts) {
    Copy-Item -Recurse -Force $FacesCoreFonts (Join-Path $FsAssetsDst "fonts")
}

Write-Host "[2/4] Building Solenne PC (--release)..." -ForegroundColor Cyan
Push-Location $PcDir
Remove-Item -Recurse -Force .\target\release\build\solenne-pc-* -ErrorAction SilentlyContinue
cargo build --release
if ($LASTEXITCODE -ne 0) { Pop-Location; throw "Solenne PC build failed" }
Pop-Location

Write-Host "[3/4] Staging MSIX package layout..." -ForegroundColor Cyan
if (Test-Path $StageDir) { Remove-Item -Recurse -Force $StageDir }
New-Item -ItemType Directory -Force -Path $StageDir | Out-Null

Copy-Item -Force (Join-Path $PcDir "target\release\solenne-pc.exe") (Join-Path $StageDir "solenne-pc.exe")
Copy-Item -Force (Join-Path $PcDir "store-msix\AppxManifest.xml") (Join-Path $StageDir "AppxManifest.xml")
Copy-Item -Recurse -Force (Join-Path $PcDir "store-msix\Assets") (Join-Path $StageDir "Assets")

if (Test-Path $BundleDir) {
    Copy-Item -Recurse -Force $BundleDir (Join-Path $StageDir "bundle-resources")
    # Remove .gitkeep if present
    Get-ChildItem -Path (Join-Path $StageDir "bundle-resources") -Recurse -Filter ".gitkeep" -ErrorAction SilentlyContinue | Remove-Item -Force
}

Write-Host "[4/4] Packing MSIX via makeappx.exe..." -ForegroundColor Cyan
$MakeAppx = Get-ChildItem "C:\Program Files (x86)\Windows Kits\10\bin\*\x64\makeappx.exe" -ErrorAction SilentlyContinue |
    Sort-Object FullName -Descending |
    Select-Object -First 1 -ExpandProperty FullName

if (-not $MakeAppx) {
    $Cmd = Get-Command makeappx.exe -ErrorAction SilentlyContinue
    if ($Cmd) { $MakeAppx = $Cmd.Source }
}

if (-not $MakeAppx) {
    throw "makeappx.exe not found. Install Windows 10/11 SDK via Visual Studio Installer or run: winget install Microsoft.WindowsSDK.10.0.22621"
}

if (Test-Path $OutMsix) { Remove-Item -Force $OutMsix }
& $MakeAppx pack /d $StageDir /p $OutMsix /o
if ($LASTEXITCODE -ne 0) { throw "makeappx pack failed with exit code $LASTEXITCODE" }

Write-Host ""
Write-Host "MSIX READY FOR MICROSOFT PARTNER CENTER:" -ForegroundColor Green
Write-Host "  $OutMsix" -ForegroundColor White
Write-Host "Upload directly under Partner Center -> Solenne Deck (9NN7L4MWN5ZV) -> Start submission -> Packages" -ForegroundColor Gray
