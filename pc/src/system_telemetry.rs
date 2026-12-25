use crate::protocol::{ClipboardEntry, DriveInfo, MonitorInfo, ServerMessage, WindowItem};
use std::collections::HashSet;
use std::io::Read;
use std::os::windows::process::CommandExt;
use std::process::{Command, Stdio};
use std::sync::{Mutex, OnceLock};
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

static ALLOWED_HWNDS: OnceLock<Mutex<HashSet<isize>>> = OnceLock::new();
static NVIDIA_SMI_MISSING: AtomicBool = AtomicBool::new(false);

fn run_command_with_timeout(mut cmd: Command, timeout: Duration) -> Option<String> {
    const MAX_STDOUT_BYTES: u64 = 1024 * 1024; // 1 MiB cap
    cmd.stdout(Stdio::piped()).stderr(Stdio::null());
    let mut child = cmd.spawn().ok()?;
    let stdout = child.stdout.take()?;
    // Drain stdout concurrently on a helper thread to prevent pipe buffer deadlocks.
    let reader = std::thread::spawn(move || {
        let mut out = Vec::new();
        let _ = stdout.take(MAX_STDOUT_BYTES).read_to_end(&mut out);
        out
    });
    let deadline = Instant::now() + timeout;
    let status = loop {
        match child.try_wait() {
            Ok(Some(status)) => break Some(status),
            Ok(None) => {
                if Instant::now() >= deadline {
                    let _ = child.kill();
                    let _ = child.wait();
                    break None;
                }
                std::thread::sleep(Duration::from_millis(20));
            }
            Err(_) => {
                let _ = child.kill();
                let _ = child.wait();
                break None;
            }
        }
    };
    let out = reader.join().ok()?;
    if !status?.success() {
        return None;
    }
    Some(String::from_utf8_lossy(&out).into_owned())
}

pub fn is_allowed_window_hwnd(hwnd_raw: isize) -> bool {
    if hwnd_raw <= 0 || hwnd_raw == 0xFFFF {
        return false;
    }
    let allowed = ALLOWED_HWNDS
        .get_or_init(|| Mutex::new(HashSet::new()))
        .lock()
        .map(|g| g.contains(&hwnd_raw))
        .unwrap_or(false);
    if !allowed {
        return false;
    }
    #[cfg(target_os = "windows")]
    {
        let hwnd = HWND(hwnd_raw as *mut core::ffi::c_void);
        let mut pid = 0u32;
        unsafe {
            if !IsWindowVisible(hwnd).as_bool() {
                return false;
            }
            GetWindowThreadProcessId(hwnd, Some(&mut pid));
        }
        if pid == std::process::id() {
            return false;
        }
    }
    true
}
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

    /// Resets the baseline right after internal PowerShell calls so Solenne never measures its own spawn spike.
    pub fn reset_baseline(&mut self) {
        let (idle, kernel, user) = Self::read_times();
        self.last_idle = idle;
        self.last_kernel = kernel;
        self.last_user = user;
    }
}

/// Reads real CPU/ACPI package temperature in °C (no admin required via Win32_PerfFormattedData thermal zones,
/// with LibreHardwareMonitor / OpenHardwareMonitor / MSAcpi fallback).
fn query_cpu_temp_c() -> Option<f32> {
    let ps = r#"
$t = $null
foreach ($ns in @('root/LibreHardwareMonitor', 'root/OpenHardwareMonitor')) {
  try {
    $s = Get-CimInstance -Namespace $ns -ClassName Sensor -ErrorAction Stop |
      Where-Object { $_.SensorType -eq 'Temperature' -and ($_.Name -match 'CPU Package|Core \(Tctl|Tdie|CPU \(Tctl|CPU Total|Core Average') } |
      Select-Object -First 1
    if ($s -and $s.Value -ge 20 -and $s.Value -le 115) { $t = [double]$s.Value; break }
  } catch {}
}
if ($null -eq $t) {
  try {
    $tz = Get-CimInstance -Namespace root/cimv2 -ClassName Win32_PerfFormattedData_Counters_ThermalZoneInformation -ErrorAction Stop |
      Where-Object { $_.Temperature -ge 293 -and $_.Temperature -le 388 } |
      Sort-Object Temperature -Descending | Select-Object -First 1
    if ($tz) { $t = [double]$tz.Temperature - 273.15 }
  } catch {}
}
if ($null -eq $t) {
  try {
    $ac = Get-CimInstance -Namespace root/wmi -ClassName MSAcpi_ThermalZoneTemperature -ErrorAction Stop |
      Where-Object { $_.CurrentTemperature -ge 2930 -and $_.CurrentTemperature -le 3880 } |
      Sort-Object CurrentTemperature -Descending | Select-Object -First 1
    if ($ac) { $t = ([double]$ac.CurrentTemperature / 10.0) - 273.15 }
  } catch {}
}
if ($null -ne $t) { [math]::Round($t, 1) }
"#;
    let mut cmd = Command::new(crate::pc_settings::resolve_powershell_binary());
    cmd.args(["-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", ps])
        .creation_flags(CREATE_NO_WINDOW);
    let stdout = run_command_with_timeout(cmd, Duration::from_secs(5))?;
    let val = stdout.trim().parse::<f32>().ok()?;
    if (20.0..=115.0).contains(&val) {
        Some(val)
    } else {
        None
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

fn resolve_nvidia_smi_path() -> Option<std::path::PathBuf> {
    let sys_root = std::env::var_os("SystemRoot")
        .map(std::path::PathBuf::from)
        .unwrap_or_else(|| std::path::PathBuf::from(r"C:\Windows"));
    let sys32 = sys_root.join("System32").join("nvidia-smi.exe");
    if sys32.is_file() {
        return Some(sys32);
    }
    let pf = std::env::var_os("ProgramFiles")
        .map(std::path::PathBuf::from)
        .unwrap_or_else(|| std::path::PathBuf::from(r"C:\Program Files"));
    let nvsmi = pf.join("NVIDIA Corporation").join("NVSMI").join("nvidia-smi.exe");
    if nvsmi.is_file() {
        return Some(nvsmi);
    }
    None
}

fn sample_nvidia_gpu() -> GpuSample {
    if NVIDIA_SMI_MISSING.load(Ordering::Relaxed) {
        return GpuSample::default();
    }
    let Some(smi_path) = resolve_nvidia_smi_path() else {
        NVIDIA_SMI_MISSING.store(true, Ordering::Relaxed);
        return GpuSample::default();
    };
    let mut cmd = Command::new(smi_path);
    cmd.args([
        "--query-gpu=utilization.gpu,temperature.gpu,memory.used,memory.total,power.draw,name",
        "--format=csv,noheader,nounits",
    ])
    .creation_flags(CREATE_NO_WINDOW);
    let output = match cmd.output() {
        Ok(o) => o,
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => {
            NVIDIA_SMI_MISSING.store(true, Ordering::Relaxed);
            return GpuSample::default();
        }
        Err(_) => return GpuSample::default(),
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
    drives: Vec<DriveInfo>,
    monitors: Vec<MonitorInfo>,
}

fn sample_host_snapshot() -> SlowHostSample {
    let ps_script = r#"
$os = Get-CimInstance Win32_OperatingSystem
$totalGb = [math]::Round($os.TotalVisibleMemorySize / 1MB, 2)
$freeGb = [math]::Round($os.FreePhysicalMemory / 1MB, 2)
$usedGb = [math]::Round(($totalGb - $freeGb), 2)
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
  drives = $drives
  monitors = $mons
} | ConvertTo-Json -Compress -Depth 4
"#;

    let mut cmd = Command::new(crate::pc_settings::resolve_powershell_binary());
    cmd.args(["-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", ps_script])
        .creation_flags(CREATE_NO_WINDOW);
    let Some(raw) = run_command_with_timeout(cmd, Duration::from_secs(8)) else {
        return SlowHostSample::default();
    };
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
        drives: parse_drives(v.get("drives")),
        monitors: parse_monitors(v.get("monitors")),
    }
}

pub struct FullTelemetryCollector {
    cpu: SystemCpuSampler,
    cached_host: SlowHostSample,
    tick_count: u64,
    ema_cpu: Option<f32>,
    ema_gpu: Option<f32>,
    cached_cpu_temp: Option<f32>,
    cached_top_cpu: (String, f32),
    cached_top_ram: (String, String),
}

impl FullTelemetryCollector {
    pub fn new() -> Self {
        let host = sample_host_snapshot();
        let cpu_temp = query_cpu_temp_c();
        Self {
            cpu: SystemCpuSampler::new(),
            cached_host: host,
            tick_count: 0,
            ema_cpu: None,
            ema_gpu: None,
            cached_cpu_temp: cpu_temp,
            cached_top_cpu: (String::new(), 0.0),
            cached_top_ram: (String::new(), String::new()),
        }
    }

    pub fn sample_message(&mut self) -> ServerMessage {
        self.tick_count = self.tick_count.wrapping_add(1);

        // 1. Sample true CPU BEFORE any internal PowerShell calls, then apply smooth EMA (alpha = 0.42)
        let raw_cpu = self.cpu.sample_pct();
        let smooth_cpu = match self.ema_cpu {
            Some(prev) => prev * 0.58 + raw_cpu * 0.42,
            None => raw_cpu,
        };
        self.ema_cpu = Some(smooth_cpu);
        let cpu_pct = (smooth_cpu * 10.0).round() / 10.0;

        let gpu = sample_nvidia_gpu();
        let smooth_gpu = match self.ema_gpu {
            Some(prev) => prev * 0.55 + gpu.util_pct * 0.45,
            None => gpu.util_pct,
        };
        self.ema_gpu = Some(smooth_gpu);
        let gpu_pct = (smooth_gpu * 10.0).round() / 10.0;

        // 2. Native Win32 RAM (<0.01ms) + Native PDH Network & Disk Read/Write (<0.2ms) EVERY tick
        let (ram_used_gb, ram_total_gb, ram_pct) = crate::deck_controls::sample_ram_native();
        let (down_mbps, up_mbps, disk_read_mbps, disk_write_mbps) =
            crate::deck_controls::sample_io_rates_native();

        // 3. Lightweight native Win32 #1 RAM & CPU culprit every 4 ticks (~10s)
        if self.tick_count == 1 || self.tick_count % 4 == 2 {
            if let Some(top_ram) = crate::deck_controls::sample_top_processes("ram").into_iter().next() {
                self.cached_top_ram = (top_ram.name, top_ram.display);
            }
            if let Some(top_cpu) = crate::deck_controls::sample_top_processes("cpu").into_iter().next() {
                self.cached_top_cpu = (top_cpu.name, top_cpu.value);
            }
        }

        // 4. Slow PowerShell tasks (drives/monitors every ~90s, CPU temp every ~15s) -> reset CPU baseline after!
        let mut ran_ps = false;
        if self.tick_count % 36 == 18 {
            self.cached_host = sample_host_snapshot();
            ran_ps = true;
        }
        if self.tick_count % 6 == 3 {
            if let Some(t) = query_cpu_temp_c() {
                self.cached_cpu_temp = Some(t);
            }
            ran_ps = true;
        }
        if ran_ps {
            self.cpu.reset_baseline();
        }

        let mut monitors = self.cached_host.monitors.clone();
        crate::deck_controls::enrich_monitors(&mut monitors);
        let (recycle_bin_bytes, recycle_bin_items) = query_recycle_bin_stats();
        let (battery_pct, battery_charging) = query_battery_status();
        let foreground_hwnd = query_foreground_hwnd();
        let obs = crate::obs_sync::snapshot();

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
            gpu_pct,
            gpu_temp_c: gpu.temp_c,
            gpu_vram_used_mb: gpu.vram_used_mb,
            gpu_vram_total_mb: gpu.vram_total_mb,
            gpu_power_w: gpu.power_w,
            cpu_temp_c: self.cached_cpu_temp,
            net_down_mbps: down_mbps,
            net_up_mbps: up_mbps,
            disk_read_mbps,
            disk_write_mbps,
            drives: self.cached_host.drives.clone(),
            monitors,
            recycle_bin_bytes,
            recycle_bin_items,
            battery_pct,
            battery_charging,
            foreground_hwnd,
            obs_connected: obs.connected,
            obs_recording: obs.recording,
            obs_recording_ms: obs.recording_ms,
            obs_streaming: obs.streaming,
            obs_scene: obs.current_scene,
            top_cpu_name: self.cached_top_cpu.0.clone(),
            top_cpu_pct: self.cached_top_cpu.1,
            top_ram_name: self.cached_top_ram.0.clone(),
            top_ram_display: self.cached_top_ram.1.clone(),
        }
    }
}

// =========================================================================

fn query_recycle_bin_stats() -> (u64, u64) {
    #[repr(C)]
    struct ShQueryRbInfo {
        cb_size: u32,
        i64_size: i64,
        i64_num_items: i64,
    }
    #[link(name = "shell32")]
    extern "system" {
        fn SHQueryRecycleBinW(psz_root_path: *const u16, p_info: *mut ShQueryRbInfo) -> i32;
    }
    let mut info = ShQueryRbInfo {
        cb_size: std::mem::size_of::<ShQueryRbInfo>() as u32,
        i64_size: 0,
        i64_num_items: 0,
    };
    let hr = unsafe { SHQueryRecycleBinW(std::ptr::null(), &mut info) };
    if hr >= 0 {
        (info.i64_size.max(0) as u64, info.i64_num_items.max(0) as u64)
    } else {
        (0, 0)
    }
}

fn query_battery_status() -> (Option<u8>, bool) {
    #[repr(C)]
    struct SystemPowerStatus {
        ac_line_status: u8,
        battery_flag: u8,
        battery_life_percent: u8,
        system_status_flag: u8,
        battery_life_time: u32,
        battery_full_life_time: u32,
    }
    #[link(name = "kernel32")]
    extern "system" {
        fn GetSystemPowerStatus(lp_status: *mut SystemPowerStatus) -> i32;
    }
    let mut s = SystemPowerStatus {
        ac_line_status: 255,
        battery_flag: 255,
        battery_life_percent: 255,
        system_status_flag: 0,
        battery_life_time: 0,
        battery_full_life_time: 0,
    };
    if unsafe { GetSystemPowerStatus(&mut s) } != 0 {
        let pct = if s.battery_life_percent <= 100 && (s.battery_flag & 128) == 0 {
            Some(s.battery_life_percent)
        } else {
            None
        };
        (pct, s.ac_line_status == 1)
    } else {
        (None, false)
    }
}

fn query_foreground_hwnd() -> isize {
    #[link(name = "user32")]
    extern "system" {
        fn GetForegroundWindow() -> isize;
    }
    unsafe { GetForegroundWindow() }
}

// WINDOW SWITCHER (Native Win32 EnumWindows + Focus + Close)
// =========================================================================

unsafe fn process_info_for_pid(pid: u32) -> (String, String) {
    if pid == 0 {
        return (String::new(), String::new());
    }
    let Ok(handle) = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid) else {
        return (String::new(), String::new());
    };
    let mut cap = 1024usize;
    let mut buf = vec![0u16; cap];
    let full_opt = loop {
        let mut len = buf.len() as u32;
        if QueryFullProcessImageNameW(
            handle,
            PROCESS_NAME_WIN32,
            PWSTR(buf.as_mut_ptr()),
            &mut len,
        )
        .is_ok()
        {
            break Some(String::from_utf16_lossy(&buf[..len as usize]));
        }
        if cap >= 32768 {
            break None;
        }
        cap *= 2;
        buf.resize(cap, 0);
    };
    let _ = CloseHandle(handle);
    let Some(full) = full_opt else {
        return (String::new(), String::new());
    };
    let stem = std::path::Path::new(&full)
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or("")
        .to_string();
    (stem, full)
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
    let (proc_name, exe_path) = process_info_for_pid(pid);
    if proc_name.eq_ignore_ascii_case("TextInputHost")
        || proc_name.eq_ignore_ascii_case("ApplicationFrameHost")
    {
        return BOOL(1);
    }

    let list = &mut *(lparam.0 as *mut Vec<(WindowItem, String)>);
    list.push((
        WindowItem {
            hwnd: hwnd.0 as isize,
            title,
            process: proc_name,
            icon: String::new(),
        },
        exe_path,
    ));
    BOOL(1)
}

pub fn list_open_windows() -> Vec<WindowItem> {
    let mut raw: Vec<(WindowItem, String)> = Vec::new();
    unsafe {
        let _ = EnumWindows(
            Some(enum_windows_cb),
            LPARAM(&mut raw as *mut Vec<(WindowItem, String)> as isize),
        );
    }
    raw.truncate(24);
    if let Ok(mut guard) = ALLOWED_HWNDS.get_or_init(|| Mutex::new(HashSet::new())).lock() {
        guard.clear();
        for (item, _) in &raw {
            if item.hwnd > 0 && item.hwnd != 0xFFFF {
                guard.insert(item.hwnd);
            }
        }
    }
    raw.into_iter()
        .map(|(mut item, exe_path)| {
            if !exe_path.is_empty() {
                item.icon = crate::deck_studio::apps::extract_exe_icon_png_cached(&exe_path);
            }
            item
        })
        .collect()
}

pub fn focus_window(hwnd_raw: isize) {
    #[link(name = "user32")]
    extern "system" {
        fn GetForegroundWindow() -> isize;
        fn AttachThreadInput(id_attach: u32, id_attach_to: u32, f_attach: i32) -> i32;
        fn BringWindowToTop(hwnd: isize) -> i32;
        fn IsIconic(hwnd: isize) -> i32;
        fn SwitchToThisWindow(hwnd: isize, f_alt_tab: i32);
    }
    #[link(name = "kernel32")]
    extern "system" {
        fn GetCurrentThreadId() -> u32;
    }

    unsafe {
        let hwnd = HWND(hwnd_raw as *mut core::ffi::c_void);
        if IsIconic(hwnd_raw) != 0 {
            let _ = ShowWindow(hwnd, SW_RESTORE);
        }

        let fg_raw = GetForegroundWindow();
        let fg_hwnd = HWND(fg_raw as *mut core::ffi::c_void);
        let fg_tid = if fg_raw != 0 {
            GetWindowThreadProcessId(fg_hwnd, None)
        } else {
            0
        };
        let target_tid = GetWindowThreadProcessId(hwnd, None);
        let cur_tid = GetCurrentThreadId();

        let attached_fg = fg_tid != 0 && fg_tid != cur_tid && AttachThreadInput(cur_tid, fg_tid, 1) != 0;
        let attached_target =
            target_tid != 0 && target_tid != cur_tid && target_tid != fg_tid && AttachThreadInput(cur_tid, target_tid, 1) != 0;

        let _ = BringWindowToTop(hwnd_raw);
        let _ = SetForegroundWindow(hwnd);
        SwitchToThisWindow(hwnd_raw, 1);

        if attached_target {
            let _ = AttachThreadInput(cur_tid, target_tid, 0);
        }
        if attached_fg {
            let _ = AttachThreadInput(cur_tid, fg_tid, 0);
        }
    }
}

pub fn close_window(hwnd_raw: isize) {
    if !is_allowed_window_hwnd(hwnd_raw) {
        return;
    }
    unsafe {
        let hwnd = HWND(hwnd_raw as *mut core::ffi::c_void);
        let _ = PostMessageW(Some(hwnd), WM_CLOSE, WPARAM(0), LPARAM(0));
    }
}

fn norm_app_token(s: &str) -> String {
    s.chars()
        .filter(|c| c.is_ascii_alphanumeric())
        .map(|c| c.to_ascii_lowercase())
        .collect()
}

unsafe extern "system" fn enum_app_windows_cb(hwnd: HWND, lparam: LPARAM) -> BOOL {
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
    if title.is_empty() || title == "Program Manager" || title == "Windows Input Experience" {
        return BOOL(1);
    }
    let mut pid = 0u32;
    GetWindowThreadProcessId(hwnd, Some(&mut pid));
    let (proc_name, exe_path) = process_info_for_pid(pid);
    if proc_name.eq_ignore_ascii_case("TextInputHost") {
        return BOOL(1);
    }
    let list = &mut *(lparam.0 as *mut Vec<(isize, String, String, String)>);
    list.push((hwnd.0 as isize, title, proc_name, exe_path));
    BOOL(1)
}

/// Smart App Toggle:
/// - If a matching window is already the active foreground window -> minimize it.
/// - If a matching window exists in background / minimized -> focus it (Alt+Tab style).
/// - If no matching window is running -> return false so caller launches the app.
pub fn smart_toggle_app_window(target: &str, label: &str) -> bool {
    #[link(name = "user32")]
    extern "system" {
        fn GetForegroundWindow() -> isize;
    }

    let target_clean = target.trim();
    let target_lower = target_clean.to_lowercase();
    let is_apps_folder = target_lower.starts_with(r"shell:appsfolder\");

    let target_stem = if !is_apps_folder && !target_clean.is_empty() {
        std::path::Path::new(target_clean)
            .file_stem()
            .and_then(|s| s.to_str())
            .map(norm_app_token)
            .unwrap_or_default()
    } else {
        String::new()
    };

    let label_norm = norm_app_token(label);
    let label_first_word = label
        .split_whitespace()
        .next()
        .map(norm_app_token)
        .filter(|w| w.len() >= 3)
        .unwrap_or_default();

    let mut windows: Vec<(isize, String, String, String)> = Vec::new();
    unsafe {
        let _ = EnumWindows(
            Some(enum_app_windows_cb),
            LPARAM(&mut windows as *mut Vec<(isize, String, String, String)> as isize),
        );
    }

    let matches_win = |title: &str, proc_name: &str, exe_path: &str| -> bool {
        if !is_apps_folder && !target_clean.is_empty() && exe_path.eq_ignore_ascii_case(target_clean) {
            return true;
        }
        let proc_norm = norm_app_token(proc_name);
        if !target_stem.is_empty() && !proc_norm.is_empty() && proc_norm == target_stem {
            return true;
        }
        if !label_norm.is_empty()
            && !proc_norm.is_empty()
            && (proc_norm == label_norm
                || (label_norm.len() >= 4 && proc_norm.contains(&label_norm)))
        {
            return true;
        }
        if !label_first_word.is_empty() && !proc_norm.is_empty() && proc_norm == label_first_word {
            return true;
        }
        let title_norm = norm_app_token(title);
        if !label_norm.is_empty() && label_norm.len() >= 4 && title_norm == label_norm {
            return true;
        }
        if !label.trim().is_empty() && label.trim().len() >= 4 {
            let suffix = format!(" - {}", label.trim().to_lowercase());
            if title.to_lowercase().ends_with(&suffix) {
                return true;
            }
        }
        false
    };

    let matched: Vec<isize> = windows
        .iter()
        .filter(|(_, title, proc_name, exe_path)| matches_win(title, proc_name, exe_path))
        .map(|(hwnd, _, _, _)| *hwnd)
        .collect();

    if matched.is_empty() {
        return false;
    }

    let fg_raw = unsafe { GetForegroundWindow() };
    if matched.contains(&fg_raw) {
        unsafe {
            let hwnd = HWND(fg_raw as *mut core::ffi::c_void);
            let _ = ShowWindow(hwnd, windows::Win32::UI::WindowsAndMessaging::SW_MINIMIZE);
        }
        return true;
    }

    focus_window(matched[0]);
    true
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
    Command::new(crate::pc_settings::resolve_system_binary("DisplaySwitch.exe"))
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

const CF_UNICODETEXT: u32 = 13;
const GMEM_MOVEABLE: u32 = 0x0002;

#[link(name = "user32")]
extern "system" {
    fn GetClipboardSequenceNumber() -> u32;
    fn OpenClipboard(hwnd_new_owner: *mut core::ffi::c_void) -> i32;
    fn EmptyClipboard() -> i32;
    fn GetClipboardData(u_format: u32) -> *mut core::ffi::c_void;
    fn SetClipboardData(
        u_format: u32,
        h_mem: *mut core::ffi::c_void,
    ) -> *mut core::ffi::c_void;
    fn CloseClipboard() -> i32;
}

#[link(name = "kernel32")]
extern "system" {
    fn GlobalAlloc(u_flags: u32, dw_bytes: usize) -> *mut core::ffi::c_void;
    fn GlobalLock(h_mem: *mut core::ffi::c_void) -> *mut core::ffi::c_void;
    fn GlobalUnlock(h_mem: *mut core::ffi::c_void) -> i32;
    fn GlobalSize(h_mem: *mut core::ffi::c_void) -> usize;
    fn GlobalFree(h_mem: *mut core::ffi::c_void) -> *mut core::ffi::c_void;
}

pub fn read_pc_clipboard_text() -> Option<String> {
    use std::sync::atomic::AtomicU32;

    #[link(name = "user32")]
    extern "system" {
        fn RegisterClipboardFormatW(lpsz_format: *const u16) -> u32;
        fn IsClipboardFormatAvailable(format: u32) -> i32;
    }

    static LAST_CLIP_SEQ: AtomicU32 = AtomicU32::new(0);
    let seq = unsafe { GetClipboardSequenceNumber() };
    if seq != 0 && seq == LAST_CLIP_SEQ.load(Ordering::Relaxed) {
        return None;
    }

    // Honor Windows & password-manager exclusion markers (KeePass, Bitwarden, 1Password, Win+V ignore).
    unsafe {
        for fmt_name in [
            "ExcludeClipboardContentFromMonitorProcessing\0",
            "Clipboard Viewer Ignore\0",
            "CanIncludeInClipboardHistory\0",
        ] {
            let wide: Vec<u16> = fmt_name.encode_utf16().collect();
            let fmt = RegisterClipboardFormatW(wide.as_ptr());
            if fmt != 0 && IsClipboardFormatAvailable(fmt) != 0 {
                // Skip sensitive clipboard content marked excluded.
                LAST_CLIP_SEQ.store(seq, Ordering::Relaxed);
                return None;
            }
        }
    }

    unsafe {
        if OpenClipboard(std::ptr::null_mut()) == 0 {
            return None;
        }
        let handle = GetClipboardData(CF_UNICODETEXT);
        let result = if !handle.is_null() {
            let ptr = GlobalLock(handle) as *const u16;
            let max_u16 = (GlobalSize(handle) / 2).min(4096);
            let text = if !ptr.is_null() && max_u16 > 0 {
                let slice = std::slice::from_raw_parts(ptr, max_u16);
                let len = slice.iter().position(|&c| c == 0).unwrap_or(slice.len());
                let s = String::from_utf16_lossy(&slice[..len]).trim().to_string();
                let _ = GlobalUnlock(handle);
                if s.is_empty() {
                    None
                } else {
                    Some(s.chars().take(600).collect())
                }
            } else {
                if !ptr.is_null() {
                    let _ = GlobalUnlock(handle);
                }
                None
            };
            text
        } else {
            None
        };
        let _ = CloseClipboard();
        LAST_CLIP_SEQ.store(seq, Ordering::Relaxed);
        result
    }
}

pub fn set_pc_clipboard_text(text: &str) {
    const MAX_CLIP_SET_BYTES: usize = 64 * 1024;
    if text.len() > MAX_CLIP_SET_BYTES || text.contains('\0') {
        return;
    }
    let clean = text.trim();
    if clean.is_empty() {
        return;
    }

    let wide: Vec<u16> = clean.encode_utf16().chain(std::iter::once(0)).collect();
    let Some(byte_len) = wide.len().checked_mul(std::mem::size_of::<u16>()) else {
        return;
    };

    unsafe {
        if OpenClipboard(std::ptr::null_mut()) == 0 {
            return;
        }
        if EmptyClipboard() == 0 {
            let _ = CloseClipboard();
            return;
        }
        let hmem = GlobalAlloc(GMEM_MOVEABLE, byte_len);
        if hmem.is_null() {
            let _ = CloseClipboard();
            return;
        }
        let dst = GlobalLock(hmem) as *mut u16;
        if dst.is_null() {
            let _ = GlobalFree(hmem);
            let _ = CloseClipboard();
            return;
        }
        std::ptr::copy_nonoverlapping(wide.as_ptr(), dst, wide.len());
        let _ = GlobalUnlock(hmem);
        // On success, the system takes ownership of hmem; only free on failure.
        if SetClipboardData(CF_UNICODETEXT, hmem).is_null() {
            let _ = GlobalFree(hmem);
        }
        let _ = CloseClipboard();
    }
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
