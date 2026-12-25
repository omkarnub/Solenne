<#
.SYNOPSIS
    Converts a screen recording into a sharp, lightweight README showcase GIF
    using ffmpeg 2-pass palettegen/paletteuse (sierra2_4a dithering).
#>
param(
    [Parameter(Mandatory = $true)]
    [string]$InputVideo,

    [Parameter(Mandatory = $true)]
    [string]$OutputGif,

    [int]$Fps = 30,
    [int]$Width = 960,
    [double]$MaxSizeMB = 8.0,
    [double]$StartSec = 0,
    [double]$DurationSec = 0
)

$ErrorActionPreference = "Stop"

if (-not (Test-Path -LiteralPath $InputVideo)) {
    throw "Input video not found: $InputVideo"
}

$ffmpeg = Get-Command ffmpeg -ErrorAction SilentlyContinue
if (-not $ffmpeg) {
    throw "ffmpeg not found in PATH."
}

$outDir = Split-Path -Parent $OutputGif
if ($outDir -and -not (Test-Path -LiteralPath $outDir)) {
    New-Item -ItemType Directory -Path $outDir -Force | Out-Null
}

$palette = Join-Path ([System.IO.Path]::GetTempPath()) ("solenne_palette_" + [guid]::NewGuid().ToString("N") + ".png")
$timeArgs = @()
if ($StartSec -gt 0) {
    $timeArgs += @("-ss", $StartSec.ToString([System.Globalization.CultureInfo]::InvariantCulture))
}
if ($DurationSec -gt 0) {
    $timeArgs += @("-t", $DurationSec.ToString([System.Globalization.CultureInfo]::InvariantCulture))
}

function Invoke-TwoPassGif {
    param(
        [int]$TargetFps,
        [int]$TargetWidth,
        [int]$MaxColors
    )

    $scaleFilter = "fps=$TargetFps,scale=${TargetWidth}:-1:flags=lanczos"
    $pgen = "${scaleFilter},palettegen=max_colors=${MaxColors}:stats_mode=diff"
    $puse = "${scaleFilter}[x];[x][1:v]paletteuse=dither=sierra2_4a:diff_mode=rectangle"

    Write-Host "Pass 1: generating palette (${TargetWidth}px, ${TargetFps}fps, ${MaxColors} colors)..."
    & $ffmpeg.Source -y -v warning @timeArgs -i $InputVideo -vf $pgen -frames:v 1 -update 1 $palette
    if ($LASTEXITCODE -ne 0) { throw "ffmpeg palettegen failed (exit $LASTEXITCODE)" }

    Write-Host "Pass 2: encoding GIF -> $OutputGif..."
    & $ffmpeg.Source -y -v warning @timeArgs -i $InputVideo -i $palette -filter_complex $puse -loop 0 $OutputGif
    if ($LASTEXITCODE -ne 0) { throw "ffmpeg paletteuse failed (exit $LASTEXITCODE)" }

    return (Get-Item -LiteralPath $OutputGif).Length
}

try {
    $attempts = @(
        @{ Fps = $Fps; Width = $Width; Colors = 256 },
        @{ Fps = $Fps; Width = $Width; Colors = 192 },
        @{ Fps = $Fps; Width = $Width; Colors = 128 },
        @{ Fps = $Fps; Width = [Math]::Min($Width, 840); Colors = 128 },
        @{ Fps = $Fps; Width = [Math]::Min($Width, 760); Colors = 128 },
        @{ Fps = [Math]::Min($Fps, 24); Width = [Math]::Min($Width, 720); Colors = 112 }
    )

    $maxBytes = [int64]($MaxSizeMB * 1024 * 1024)
    $finalBytes = 0

    foreach ($a in $attempts) {
        $finalBytes = Invoke-TwoPassGif -TargetFps $a.Fps -TargetWidth $a.Width -MaxColors $a.Colors
        $mb = [Math]::Round($finalBytes / 1MB, 2)
        Write-Host ("Result: {0} MB ({1} bytes) [width={2}, fps={3}, colors={4}]" -f $mb, $finalBytes, $a.Width, $a.Fps, $a.Colors)
        if ($finalBytes -le $maxBytes) {
            Write-Host "OK: within ${MaxSizeMB} MB budget."
            break
        }
        Write-Host "Exceeds ${MaxSizeMB} MB target; retrying with tighter palette/scale..."
    }

    if ($finalBytes -gt $maxBytes) {
        Write-Warning ("Final GIF is {0} MB, still above {1} MB target." -f ([Math]::Round($finalBytes / 1MB, 2)), $MaxSizeMB)
    }
} finally {
    if (Test-Path -LiteralPath $palette) {
        Remove-Item -LiteralPath $palette -Force -ErrorAction SilentlyContinue
    }
}
