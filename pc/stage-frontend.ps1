# Solenne PC — Slim Frontend Staging Script
# Stages ONLY runtime-required UI assets into pc/frontend-dist/ so Tauri never
# embeds orphaned fonts (fonts/user/) or duplicate Face Studio media (face-studio/bgs, fonts).
# Never deletes any local files under pc/frontend/.
$ErrorActionPreference = "Stop"

$PcDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$SrcDir = Join-Path $PcDir "frontend"
$SrcDirFull = [System.IO.Path]::GetFullPath($SrcDir).TrimEnd('\') + '\'
$DstDir = Join-Path $PcDir "frontend-dist"

if (-not (Test-Path $SrcDir)) {
    throw "Source frontend directory not found: $SrcDir"
}

if (Test-Path $DstDir) {
    Remove-Item -Recurse -Force $DstDir
}
New-Item -ItemType Directory -Force -Path $DstDir | Out-Null

# 1. Core HTML, JS, and CSS files
Copy-Item -Force (Join-Path $SrcDir "index.html") (Join-Path $DstDir "index.html")
Get-ChildItem -Path $SrcDir -File | Where-Object { $_.Extension -in @(".js", ".css", ".svg", ".png", ".ico", ".webp") } | ForEach-Object {
    Copy-Item -Force $_.FullName (Join-Path $DstDir $_.Name)
}

# 2. Only font files explicitly referenced by url(...) in pc/frontend/*.css (with strict containment check)
$FontRefs = New-Object 'System.Collections.Generic.HashSet[string]' ([System.StringComparer]::OrdinalIgnoreCase)
Get-ChildItem -Path $SrcDir -Filter "*.css" -File | ForEach-Object {
    $cssText = Get-Content -Raw $_.FullName
    foreach ($m in [regex]::Matches($cssText, 'url\(\s*["'']?([^"''\)]+)["'']?\s*\)')) {
        $rel = $m.Groups[1].Value.Trim()
        if ($rel -and $rel -notmatch '^(https?:|data:|//)') {
            [void]$FontRefs.Add($rel.Replace('/', '\'))
        }
    }
}
foreach ($rel in $FontRefs) {
    $srcAsset = [System.IO.Path]::GetFullPath((Join-Path $SrcDir $rel))
    if (-not $srcAsset.StartsWith($SrcDirFull, [System.StringComparison]::OrdinalIgnoreCase)) {
        throw "Refusing to stage CSS asset outside frontend directory: $rel"
    }
    if (Test-Path $srcAsset -PathType Leaf) {
        $dstAsset = Join-Path $DstDir $rel
        $parent = Split-Path -Parent $dstAsset
        if (-not (Test-Path $parent)) { New-Item -ItemType Directory -Force -Path $parent | Out-Null }
        Copy-Item -Force $srcAsset $dstAsset
    } else {
        Write-Warning "Referenced CSS asset missing: $rel"
    }
}

# 3. Required Faces gallery preset metadata JSON
$PresetsRel = "face-studio\presets\default_presets.json"
$PresetsSrc = Join-Path $SrcDir $PresetsRel
if (Test-Path $PresetsSrc -PathType Leaf) {
    $PresetsDst = Join-Path $DstDir $PresetsRel
    $PresetsParent = Split-Path -Parent $PresetsDst
    New-Item -ItemType Directory -Force -Path $PresetsParent | Out-Null
    Copy-Item -Force $PresetsSrc $PresetsDst
} else {
    Write-Warning "Optional presets JSON not found: $PresetsRel (Faces gallery will show custom/IDB presets only)"
}

$Files = Get-ChildItem -Recurse -File -Path $DstDir
$TotalBytes = ($Files | Measure-Object -Property Length -Sum).Sum
$TotalMb = [math]::Round($TotalBytes / 1MB, 2)
Write-Host ("[stage-frontend] Staged {0} files ({1} MB / {2} bytes) into pc/frontend-dist/" -f $Files.Count, $TotalMb, $TotalBytes) -ForegroundColor Green
