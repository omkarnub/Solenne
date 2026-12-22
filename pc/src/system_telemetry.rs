use crate::protocol::{ClipboardEntry, DriveInfo, MonitorInfo, ServerMessage, WindowItem};
use std::os::windows::process::CommandExt;
use std::process::Command;
use std::time::{Instant, SystemTime, UNIX_EPOCH};
use windows::core::{BOOL, PWSTR};
use windows::Win32::Foundation::{CloseHandle, FILETIME, HWND, LPARAM, WPARAM};
use windows::Win32::System::Threading::{
    GetSystemTimes, OpenProcess, QueryFullProcessImageNameW, PROCESS_NAME_WIN32,
    PROCESS_QUERY_LIMITED_INFORMATION,
};
use windows::Win32::UI::Input::KeyboardAndMouse::{
    SendInput, INPUT, INPUT_0, INPUT_KEYBOARD, KEYBDINPUT, KEYBD_EVENT_FLAGS, KEYEVENTF_KEYUP,
    VIRTUAL_KEY, VK_ADD, VK_BACK, VK_DECIMAL, VK_DIVIDE, VK_ESCAPE, VK_MULTIPLY, VK_NUMPAD0,
    VK_NUMPAD1, VK_NUMPAD2, VK_NUMPAD3, VK_NUMPAD4, VK_NUMPAD5, VK_NUMPAD6, VK_NUMPAD7,
    VK_NUMPAD8, VK_NUMPAD9, VK_RETURN, VK_SUBTRACT, VK_TAB,
};
use windows::Win32::UI::WindowsAndMessaging::{
    EnumWindows, GetWindowTextLengthW, GetWindowTextW, GetWindowThreadProcessId, IsWindowVisible,
    PostMessageW, SetForegroundWindow, ShowWindow, SW_RESTORE, WM_CLOSE,
};

const CREATE_NO_WINDOW: u32 = 0x0800_0000;

fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

fn ft_u64(ft: FILETIME) -> u64 {
    ((ft.dwHighDateTime as u64) << 32) | (ft.dwLowDateTime as u64)
}

pub struct SystemCpuSampler {
    last_idle: u64,
    last_kernel: u64,
    last_user: u64,
}

impl SystemCpuSampler {
    pub fn new() -> Self {
        let (idle, kernel, user) = Self::read_times();
        Self {
            last_idle: idle,
            last_kernel: kernel,
            last_user: user,
        }
    }

    fn read_times() -> (u64, u64, u64) {
        unsafe {
            let mut idle = FILETIME::default();
            let mut kernel = FILETIME::default();
            let mut user = FILETIME::default();
            if GetSystemTimes(Some(&mut idle), Some(&mut kernel), Some(&mut user)).is_ok() {
                (ft_u64(idle), ft_u64(kernel), ft_u64(user))
            } else {
                (0, 0, 0)
            }
        }
    }

    pub fn sample_pct(&mut self) -> f32 {
        let (idle, kernel, user) = Self::read_times();
        let d_idle = idle.saturating_sub(self.last_idle);
        let d_kernel = kernel.saturating_sub(self.last_kernel);
        let d_user = user.saturating_sub(self.last_user);
        self.last_idle = idle;
        self.last_kernel = kernel;
        self.last_user = user;

        let total = d_kernel.saturating_add(d_user);
        if total == 0 {
            return 0.0;
        }
        let busy = total.saturating_sub(d_idle);
        ((busy as f64 / total as f64) * 100.0).clamp(0.0, 100.0) as f32
    }
}

#[derive(Default)]
struct GpuSample {
    name: String,
    util_pct: f32,
    temp_c: Option<f32>,
    vram_used_mb: f32,
    vram_total_mb: f32,
    power_w: Option<f32>,
}

fn sample_nvidia_gpu() -> GpuSample {
    let out = Command::new("nvidia-smi")
        .args([
            "--query-gpu=utilization.gpu,temperature.gpu,memory.used,memory.total,power.draw,name",
            "--format=csv,noheader,nounits",
        ])
        .creation_flags(CREATE_NO_WINDOW)
        .output();

    let Ok(output) = out else {
        return GpuSample::default();
    };
    if !output.status.success() {
        return GpuSample::default();
    }
    let line = String::from_utf8_lossy(&output.stdout)
        .lines()
        .next()
        .unwrap_or("")
        .trim()
        .to_string();
    let parts: Vec<&str> = line.split(',').map(|s| s.trim()).collect();
    if parts.len() < 6 {
        return GpuSample::default();
    }
    GpuSample {
        util_pct: parts[0].parse::<f32>().unwrap_or(0.0).clamp(0.0, 100.0),
        temp_c: parts[1].parse::<f32>().ok(),
        vram_used_mb: parts[2].parse::<f32>().unwrap_or(0.0),
        vram_total_mb: parts[3].parse::<f32>().unwrap_or(0.0),
        power_w: parts[4].parse::<f32>().ok(),
        name: parts[5..].join(", "),
    }
}

#[derive(Default)]
struct SlowHostSample {
    ram_used_gb: f32,
    ram_total_gb: f32,
    ram_pct: f32,
    rx_bytes: u64,
    tx_bytes: u64,
    drives: Vec<DriveInfo>,
    monitors: Vec<MonitorInfo>,
}

fn sample_host_snapshot() -> SlowHostSample {
    let ps_script = r#"
$os = Get-CimInstance Win32_OperatingSystem
$totalGb = [math]::Round($os.TotalVisibleMemorySize / 1MB, 2)
$freeGb = [math]::Round($os.FreePhysicalMemory / 1MB, 2)
$usedGb = [math]::Round(($totalGb - $freeGb), 2)
$rx = 0; $tx = 0
foreach ($nic in [System.Net.NetworkInformation.NetworkInterface]::GetAllNetworkInterfaces()) {
  if ($nic.OperationalStatus -eq 'Up' -and $nic.NetworkInterfaceType -ne 'Loopback') {
    $st = $nic.GetIPv4Statistics()
    $rx += $st.BytesReceived; $tx += $st.BytesSent
  }
}
$drives = @([System.IO.DriveInfo]::GetDrives() | Where-Object { $_.IsReady -and $_.DriveType -eq 'Fixed' } | ForEach-Object {
  @{
    letter = $_.Name.TrimEnd('\')
    label = $_.VolumeLabel
    total_gb = [math]::Round($_.TotalSize / 1GB, 1)
    used_gb = [math]::Round(($_.TotalSize - $_.TotalFreeSpace) / 1GB, 1)
  }
})
Add-Type -AssemblyName System.Windows.Forms
$mons = @([System.Windows.Forms.Screen]::AllScreens | ForEach-Object {
  @{
    name = $_.DeviceName.Replace('\\.\','')
    width = $_.Bounds.Width
    height = $_.Bounds.Height
    primary = $_.Primary
  }
})
@{
  ram_used_gb = $usedGb
  ram_total_gb = $totalGb
  rx = $rx
  tx = $tx
  drives = $drives
  monitors = $mons
} | ConvertTo-Json -Compress -Depth 4
"#;

    let out = Command::new("powershell")
        .args(["-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", ps_script])
        .creation_flags(CREATE_NO_WINDOW)
        .output();

    let Ok(output) = out else {
        return SlowHostSample::default();
    };
    if !output.status.success() {
        return SlowHostSample::default();
    }
    let raw = String::from_utf8_lossy(&output.stdout);
    let Ok(v) = serde_json::from_str::<serde_json::Value>(raw.trim()) else {
        return SlowHostSample::default();
    };

    let ram_used_gb = v.get("ram_used_gb").and_then(|x| x.as_f64()).unwrap_or(0.0) as f32;
    let ram_total_gb = v.get("ram_total_gb").and_then(|x| x.as_f64()).unwrap_or(0.0) as f32;
    let ram_pct = if ram_total_gb > 0.0 {
        ((ram_used_gb / ram_total_gb) * 100.0).clamp(0.0, 100.0)
    } else {
        0.0
    };
    let rx_bytes = v.get("rx").and_then(|x| x.as_u64()).unwrap_or(0);
    let tx_bytes = v.get("tx").and_then(|x| x.as_u64()).unwrap_or(0);

    let parse_drives = |val: Option<&serde_json::Value>| -> Vec<DriveInfo> {
        let mut res = Vec::new();
        let Some(node) = val else { return res };
        let arr: Vec<&serde_json::Value> = if let Some(a) = node.as_array() {
            a.iter().collect()
        } else if node.is_object() {
            vec![node]
        } else {
            vec![]
        };
        for item in arr {
            let letter = item.get("letter").and_then(|x| x.as_str()).unwrap_or("").to_string();
            if letter.is_empty() {
                continue;
            }
            res.push(DriveInfo {
                letter,
                label: item.get("label").and_then(|x| x.as_str()).unwrap_or("").to_string(),
                used_gb: item.get("used_gb").and_then(|x| x.as_f64()).unwrap_or(0.0) as f32,
                total_gb: item.get("total_gb").and_then(|x| x.as_f64()).unwrap_or(0.0) as f32,
            });
        }
        res
    };

    let parse_monitors = |val: Option<&serde_json::Value>| -> Vec<MonitorInfo> {
        let mut res = Vec::new();
        let Some(node) = val else { return res };
        let arr: Vec<&serde_json::Value> = if let Some(a) = node.as_array() {
            a.iter().collect()
        } else if node.is_object() {
            vec![node]
        } else {
            vec![]
        };
        for item in arr {
            let name = item.get("name").and_then(|x| x.as_str()).unwrap_or("Display").to_string();
            res.push(MonitorInfo {
                name,
                width: item.get("width").and_then(|x| x.as_u64()).unwrap_or(0) as u32,
                height: item.get("height").and_then(|x| x.as_u64()).unwrap_or(0) as u32,
                primary: item.get("primary").and_then(|x| x.as_bool()).unwrap_or(false),
                brightness: 75,
                backend: "DDC/CI".to_string(),
                is_internal: false,
            });
        }
        crate::deck_controls::enrich_monitors(&mut res);
        res
    };

    SlowHostSample {
        ram_used_gb,
        ram_total_gb,
        ram_pct,
        rx_bytes,
        tx_bytes,
        drives: parse_drives(v.get("drives")),
        monitors: parse_monitors(v.get("monitors")),
    }
}

pub struct FullTelemetryCollector {
    cpu: SystemCpuSampler,
    last_rx: u64,
    last_tx: u64,
    last_net_wall: Instant,
    cached_host: SlowHostSample,
    tick_count: u64,
}

impl FullTelemetryCollector {
    pub fn new() -> Self {
        let host = sample_host_snapshot();
        Self {
            cpu: SystemCpuSampler::new(),
            last_rx: host.rx_bytes,
            last_tx: host.tx_bytes,
            last_net_wall: Instant::now(),
            cached_host: host,
            tick_count: 0,
        }
    }

    pub fn sample_message(&mut self) -> ServerMessage {
        self.tick_count = self.tick_count.wrapping_add(1);
        let cpu_pct = (self.cpu.sample_pct() * 10.0).round() / 10.0;
        let gpu = sample_nvidia_gpu();

        // Native Win32 RAM (<0.01ms) + Native PDH Network & Disk Read/Write (<0.2ms) EVERY tick (zero sawtooth!)
        let (ram_used_gb, ram_total_gb, ram_pct) = crate::deck_controls::sample_ram_native();
        let (down_mbps, up_mbps, disk_read_mbps, disk_write_mbps) =
            crate::deck_controls::sample_io_rates_native();

        // Only refresh slow fixed-drive capacity every 15 ticks (~30s)
        if self.tick_count % 15 == 1 {
            let next = sample_host_snapshot();
            self.last_rx = next.rx_bytes;
            self.last_tx = next.tx_bytes;
            self.last_net_wall = Instant::now();
            self.cached_host = next;
        }

        let mut monitors = self.cached_host.monitors.clone();
        crate::deck_controls::enrich_monitors(&mut monitors);

        ServerMessage::SystemStats {
            cpu_pct,
            ram_used_gb: if ram_total_gb > 0.0 { ram_used_gb } else { self.cached_host.ram_used_gb },
            ram_total_gb: if ram_total_gb > 0.0 { ram_total_gb } else { self.cached_host.ram_total_gb },
            ram_pct: if ram_total_gb > 0.0 { ram_pct } else { (self.cached_host.ram_pct * 10.0).round() / 10.0 },
            gpu_name: if gpu.name.is_empty() {
                "GPU".into()
            } else {
                gpu.name
            },
            gpu_pct: gpu.util_pct,
            gpu_temp_c: gpu.temp_c,
            gpu_vram_used_mb: gpu.vram_used_mb,
            gpu_vram_total_mb: gpu.vram_total_mb,
            gpu_power_w: gpu.power_w,
            cpu_temp_c: None,
            net_down_mbps: down_mbps,
            net_up_mbps: up_mbps,
            disk_read_mbps,
            disk_write_mbps,
            drives: self.cached_host.drives.clone(),
            monitors,
        }
    }
}

// =========================================================================
// WINDOW SWITCHER (Native Win32 EnumWindows + Focus + Close)
// =========================================================================

unsafe fn process_name_for_pid(pid: u32) -> String {
    if pid == 0 {
        return String::new();
    }
    let Ok(handle) = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid) else {
        return String::new();
    };
    let mut buf = [0u16; 260];
    let mut len = buf.len() as u32;
    let ok = QueryFullProcessImageNameW(
        handle,
        PROCESS_NAME_WIN32,
        PWSTR(buf.as_mut_ptr()),
        &mut len,
    )
    .is_ok();
    let _ = CloseHandle(handle);
    if !ok {
        return String::new();
    }
    let full = String::from_utf16_lossy(&buf[..len as usize]);
    std::path::Path::new(&full)
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or("")
        .to_string()
}

unsafe extern "system" fn enum_windows_cb(hwnd: HWND, lparam: LPARAM) -> BOOL {
    if !IsWindowVisible(hwnd).as_bool() {
        return BOOL(1);
    }
    let len = GetWindowTextLengthW(hwnd);
    if len <= 0 {
        return BOOL(1);
    }
    let mut buf = vec![0u16; (len + 1) as usize];
    let copied = GetWindowTextW(hwnd, &mut buf);
    if copied <= 0 {
        return BOOL(1);
    }
    let title = String::from_utf16_lossy(&buf[..copied as usize]).trim().to_string();
    if title.is_empty()
        || title == "Program Manager"
        || title == "Windows Input Experience"
        || title == "Settings"
    {
        return BOOL(1);
    }

    let mut pid = 0u32;
    GetWindowThreadProcessId(hwnd, Some(&mut pid));
    let proc_name = process_name_for_pid(pid);
    if proc_name.eq_ignore_ascii_case("TextInputHost")
        || proc_name.eq_ignore_ascii_case("ApplicationFrameHost")
    {
        return BOOL(1);
    }

    let list = &mut *(lparam.0 as *mut Vec<WindowItem>);
    list.push(WindowItem {
        hwnd: hwnd.0 as isize,
        title,
        process: proc_name,
    });
    BOOL(1)
}

pub fn list_open_windows() -> Vec<WindowItem> {
    let mut list: Vec<WindowItem> = Vec::new();
    unsafe {
        let _ = EnumWindows(
            Some(enum_windows_cb),
            LPARAM(&mut list as *mut Vec<WindowItem> as isize),
        );
    }
    list.truncate(24);
    list
}

pub fn focus_window(hwnd_raw: isize) {
    unsafe {
        let hwnd = HWND(hwnd_raw as *mut core::ffi::c_void);
        let _ = ShowWindow(hwnd, SW_RESTORE);
        let _ = SetForegroundWindow(hwnd);
    }
}

pub fn close_window(hwnd_raw: isize) {
    unsafe {
        let hwnd = HWND(hwnd_raw as *mut core::ffi::c_void);
        let _ = PostMessageW(Some(hwnd), WM_CLOSE, WPARAM(0), LPARAM(0));
    }
}

// =========================================================================
// MULTI-MONITOR DISPLAY SWITCHER (Native Windows DisplaySwitch.exe)
// =========================================================================

pub fn switch_display_mode(mode: &str) -> Result<(), String> {
    let arg = match mode.trim().to_lowercase().as_str() {
        "internal" | "1" | "pc_only" => "/internal",
        "external" | "2" | "second_only" => "/external",
        "extend" => "/extend",
        "clone" | "duplicate" => "/clone",
        other => return Err(format!("Unknown display mode: {other}")),
    };
    Command::new("DisplaySwitch.exe")
        .arg(arg)
        .creation_flags(CREATE_NO_WINDOW)
        .spawn()
        .map_err(|e| format!("DisplaySwitch failed: {e}"))?;
    Ok(())
}

// =========================================================================
// QUICK NUMPAD (Native Win32 SendInput)
// =========================================================================

pub fn send_numpad_key(key: &str) -> bool {
    let vk: VIRTUAL_KEY = match key.trim().to_lowercase().as_str() {
        "0" => VK_NUMPAD0,
        "1" => VK_NUMPAD1,
        "2" => VK_NUMPAD2,
        "3" => VK_NUMPAD3,
        "4" => VK_NUMPAD4,
        "5" => VK_NUMPAD5,
        "6" => VK_NUMPAD6,
        "7" => VK_NUMPAD7,
        "8" => VK_NUMPAD8,
        "9" => VK_NUMPAD9,
        "." | "dot" => VK_DECIMAL,
        "+" | "add" => VK_ADD,
        "-" | "sub" => VK_SUBTRACT,
        "*" | "mul" => VK_MULTIPLY,
        "/" | "div" => VK_DIVIDE,
        "enter" => VK_RETURN,
        "backspace" | "bksp" => VK_BACK,
        "tab" => VK_TAB,
        "esc" | "escape" => VK_ESCAPE,
        _ => return false,
    };

    unsafe {
        let inputs = [
            INPUT {
                r#type: INPUT_KEYBOARD,
                Anonymous: INPUT_0 {
                    ki: KEYBDINPUT {
                        wVk: vk,
                        wScan: 0,
                        dwFlags: KEYBD_EVENT_FLAGS(0),
                        time: 0,
                        dwExtraInfo: 0,
                    },
                },
            },
            INPUT {
                r#type: INPUT_KEYBOARD,
                Anonymous: INPUT_0 {
                    ki: KEYBDINPUT {
                        wVk: vk,
                        wScan: 0,
                        dwFlags: KEYEVENTF_KEYUP,
                        time: 0,
                        dwExtraInfo: 0,
                    },
                },
            },
        ];
        SendInput(&inputs, std::mem::size_of::<INPUT>() as i32) > 0
    }
}

// =========================================================================
// 2-WAY CLIPBOARD SYNC
// =========================================================================

pub fn read_pc_clipboard_text() -> Option<String> {
    let out = Command::new("powershell")
        .args([
            "-NoProfile",
            "-NonInteractive",
            "-WindowStyle",
            "Hidden",
            "-Command",
            "Get-Clipboard -Format Text -Raw",
        ])
        .creation_flags(CREATE_NO_WINDOW)
        .output()
        .ok()?;
    if !out.status.success() {
        return None;
    }
    let s = String::from_utf8_lossy(&out.stdout).trim().to_string();
    if s.is_empty() {
        None
    } else {
        Some(s.chars().take(600).collect())
    }
}

pub fn set_pc_clipboard_text(text: &str) {
    let clean = text.trim();
    if clean.is_empty() {
        return;
    }
    let escaped = clean.replace('\'', "''");
    let cmd = format!("Set-Clipboard -Value '{escaped}'");
    let _ = Command::new("powershell")
        .args(["-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", &cmd])
        .creation_flags(CREATE_NO_WINDOW)
        .spawn();
}

pub fn push_clipboard_history(history: &mut Vec<ClipboardEntry>, text: String) -> bool {
    if history.first().map(|e| e.text.as_str()) == Some(text.as_str()) {
        return false;
    }
    history.retain(|e| e.text != text);
    history.insert(
        0,
        ClipboardEntry {
            text,
            ts_ms: now_ms(),
        },
    );
    history.truncate(8);
    true
}
