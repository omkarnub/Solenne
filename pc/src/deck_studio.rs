use crate::security::SecurityState;
use serde::{Deserialize, Serialize};
use std::fs;
use std::os::windows::process::CommandExt;
use std::path::PathBuf;
use std::process::Command;
use std::sync::{OnceLock, RwLock};

const CREATE_NO_WINDOW: u32 = 0x0800_0000;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct InstalledApp {
    pub name: String,
    pub target: String,
    pub icon_data_url: String,
}

static APPS_CACHE: OnceLock<RwLock<Vec<InstalledApp>>> = OnceLock::new();

fn cache_lock() -> &'static RwLock<Vec<InstalledApp>> {
    APPS_CACHE.get_or_init(|| RwLock::new(Vec::new()))
}

fn cache_file_path() -> PathBuf {
    SecurityState::data_dir().join("installed_apps_cache.json")
}

/// Scans Windows Start Menu shortcuts (.lnk) and extracts crisp 32x32 PNG icons
/// as base64 data URLs (MacDock-style searchable app picker).
/// Cached in memory + on disk so opening the Apps tab is instant.
pub fn scan_installed_apps(force_refresh: bool) -> Vec<InstalledApp> {
    if !force_refresh {
        if let Ok(g) = cache_lock().read() {
            if !g.is_empty() {
                return g.clone();
            }
        }
        if let Ok(raw) = fs::read_to_string(cache_file_path()) {
            if let Ok(parsed) = serde_json::from_str::<Vec<InstalledApp>>(&raw) {
                if !parsed.is_empty() {
                    if let Ok(mut g) = cache_lock().write() {
                        *g = parsed.clone();
                    }
                    return parsed;
                }
            }
        }
    }

    let script = r#"
Add-Type -AssemblyName System.Drawing
$shell = New-Object -ComObject WScript.Shell
$roots = @(
    [Environment]::GetFolderPath('CommonStartMenu') + '\Programs',
    [Environment]::GetFolderPath('StartMenu') + '\Programs'
)
$seen = @{}
$results = New-Object System.Collections.Generic.List[object]

foreach ($root in $roots) {
    if (-not (Test-Path $root)) { continue }
    Get-ChildItem -Path $root -Filter '*.lnk' -Recurse -ErrorAction SilentlyContinue | ForEach-Object {
        $name = $_.BaseName.Trim()
        if ([string]::IsNullOrWhiteSpace($name)) { return }
        if ($name -match '(?i)uninstall|readme|help|manual|website|license|setup|update|documentation|release notes') { return }
        $key = $name.ToLowerInvariant()
        if ($seen.ContainsKey($key)) { return }
        try {
            $sc = $shell.CreateShortcut($_.FullName)
            $target = $sc.TargetPath
            if ([string]::IsNullOrWhiteSpace($target) -or -not (Test-Path $target)) { return }
            if ($target -notmatch '(?i)\.(exe|cmd|bat|msc)$') { return }
            if ($target -match '(?i)unins|uninst|setup|updater|crash') { return }

            $iconB64 = ''
            try {
                $ico = [System.Drawing.Icon]::ExtractAssociatedIcon($target)
                if ($null -ne $ico) {
                    $bmp = New-Object System.Drawing.Bitmap 32, 32
                    $g = [System.Drawing.Graphics]::FromImage($bmp)
                    $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
                    $g.DrawIcon($ico, (New-Object System.Drawing.Rectangle 0, 0, 32, 32))
                    $ms = New-Object System.IO.MemoryStream
                    $bmp.Save($ms, [System.Drawing.Imaging.ImageFormat]::Png)
                    $iconB64 = 'data:image/png;base64,' + [Convert]::ToBase64String($ms.ToArray())
                    $ms.Dispose(); $g.Dispose(); $bmp.Dispose(); $ico.Dispose()
                }
            } catch {}

            $seen[$key] = $true
            $results.Add([PSCustomObject]@{
                name = $name
                target = $target
                icon_data_url = $iconB64
            })
        } catch {}
    }
}

$sorted = $results | Sort-Object -Property name
if ($sorted.Count -eq 0) { '[]' } else { ConvertTo-Json -InputObject @($sorted) -Compress -Depth 3 }
"#;

    let out = Command::new("powershell")
        .args(["-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", script])
        .creation_flags(CREATE_NO_WINDOW)
        .output();

    let apps: Vec<InstalledApp> = match out {
        Ok(o) if o.status.success() => {
            let stdout = String::from_utf8_lossy(&o.stdout).trim().to_string();
            serde_json::from_str::<Vec<InstalledApp>>(&stdout).unwrap_or_default()
        }
        _ => Vec::new(),
    };

    if !apps.is_empty() {
        if let Ok(mut g) = cache_lock().write() {
            *g = apps.clone();
        }
        if let Ok(json) = serde_json::to_string(&apps) {
            let _ = fs::write(cache_file_path(), json);
        }
    }

    apps
}
