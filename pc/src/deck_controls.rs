use crate::pc_settings::lock_windows_workstation;
use crate::protocol::MonitorInfo;
use std::collections::HashMap;
use std::ffi::c_void;
use std::os::windows::process::CommandExt;
use std::process::Command;
use std::sync::atomic::{AtomicI32, AtomicU64, Ordering};
use std::sync::{Condvar, Mutex, OnceLock};
use std::time::{Duration, Instant};
use windows::core::{BOOL, GUID, HRESULT, PCWSTR};
use windows::Win32::Foundation::{LPARAM, RECT};
use windows::Win32::Media::Audio::{
    eCommunications, eConsole, eMultimedia, eRender, IMMDeviceEnumerator, MMDeviceEnumerator,
    DEVICE_STATE_ACTIVE,
};
use windows::Win32::System::Com::{
    CoCreateInstance, CoInitializeEx, CoUninitialize, CLSCTX_ALL, COINIT_MULTITHREADED,
};
use windows::Win32::UI::Input::KeyboardAndMouse::{
    MapVirtualKeyW, SendInput, INPUT, INPUT_0, INPUT_KEYBOARD, KEYBDINPUT, KEYBD_EVENT_FLAGS,
    KEYEVENTF_EXTENDEDKEY, KEYEVENTF_KEYUP, MAPVK_VK_TO_VSC, VIRTUAL_KEY, VK_LWIN, VK_S, VK_SHIFT,
};

const CREATE_NO_WINDOW: u32 = 0x08000000;
const MAX_MONITORS: usize = 8;

// =========================================================================
// RAW WIN32 FFI (dxva2, user32 DisplayConfig, kernel32 \\.\LCD + powrprof)
// Ultra-low-latency brightness + zero extra crate dependencies
// =========================================================================

#[repr(C)]
#[derive(Clone, Copy)]
struct PhysicalMonitor {
    handle: *mut c_void,
    description: [u16; 128],
}

#[repr(C)]
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Hash)]
pub struct Luid {
    low_part: u32,
    high_part: i32,
}

#[repr(C)]
#[derive(Clone, Copy)]
struct MonitorInfoExW {
    cb_size: u32,
    rc_monitor: RECT,
    rc_work: RECT,
    dw_flags: u32,
    sz_device: [u16; 32],
}

#[repr(C)]
#[derive(Clone, Copy)]
struct DisplayConfigDeviceInfoHeader {
    info_type: u32,
    size: u32,
    adapter_id: Luid,
    id: u32,
}

#[repr(C)]
#[derive(Clone, Copy)]
struct DisplayConfigPathSourceInfo {
    adapter_id: Luid,
    id: u32,
    mode_info_idx: u32,
    status_flags: u32,
}

#[repr(C)]
#[derive(Clone, Copy)]
struct DisplayConfigRational {
    numerator: u32,
    denominator: u32,
}

#[repr(C)]
#[derive(Clone, Copy)]
struct DisplayConfigPathTargetInfo {
    adapter_id: Luid,
    id: u32,
    mode_info_idx: u32,
    output_technology: u32,
    rotation: u32,
    scaling: u32,
    refresh_rate: DisplayConfigRational,
    scan_line_ordering: u32,
    target_available: i32,
    status_flags: u32,
}

#[repr(C)]
#[derive(Clone, Copy)]
struct DisplayConfigPathInfo {
    source_info: DisplayConfigPathSourceInfo,
    target_info: DisplayConfigPathTargetInfo,
    flags: u32,
}

#[repr(C)]
#[derive(Clone, Copy)]
struct DisplayConfigModeInfo {
    info_type: u32,
    id: u32,
    adapter_id: Luid,
    raw: [u8; 48],
}

#[repr(C)]
#[derive(Clone, Copy)]
struct DisplayConfigSourceDeviceName {
    header: DisplayConfigDeviceInfoHeader,
    view_gdi_device_name: [u16; 32],
}

#[repr(C)]
#[derive(Clone, Copy)]
struct DisplayConfigTargetDeviceName {
    header: DisplayConfigDeviceInfoHeader,
    flags: u32,
    output_technology: u32,
    edid_manufacture_id: u16,
    edid_product_code_id: u16,
    connector_instance: u32,
    monitor_friendly_device_name: [u16; 64],
    monitor_device_path: [u16; 128],
}

#[repr(C)]
#[derive(Clone, Copy)]
struct DisplayConfigGetAdvancedColorInfo {
    header: DisplayConfigDeviceInfoHeader,
    value: u32,
    color_encoding: u32,
    bits_per_color_channel: u32,
}

#[repr(C)]
#[derive(Clone, Copy)]
struct DisplayConfigSdrWhiteLevel {
    header: DisplayConfigDeviceInfoHeader,
    sdr_white_level: u32,
}

#[repr(C)]
#[derive(Clone, Copy)]
struct DisplayConfigSetSdrWhiteLevel {
    header: DisplayConfigDeviceInfoHeader,
    sdr_white_level: u32,
    final_value: u8,
    _pad: [u8; 3],
}

#[repr(C)]
#[derive(Clone, Copy)]
struct DisplayBrightness {
    uc_display_policy: u8,
    uc_ac_brightness: u8,
    uc_dc_brightness: u8,
}

#[repr(C)]
#[derive(Clone, Copy)]
struct LastInputInfo {
    cb_size: u32,
    dw_time: u32,
}

const DESKTOP_SWITCHDESKTOP: u32 = 0x0100;

const QDC_ONLY_ACTIVE_PATHS: u32 = 0x00000002;
const DISPLAYCONFIG_PATH_ACTIVE: u32 = 0x00000001;
const DISPLAYCONFIG_DEVICE_INFO_GET_SOURCE_NAME: u32 = 1;
const DISPLAYCONFIG_DEVICE_INFO_GET_TARGET_NAME: u32 = 2;
const DISPLAYCONFIG_DEVICE_INFO_GET_ADVANCED_COLOR_INFO: u32 = 9;
const DISPLAYCONFIG_DEVICE_INFO_GET_SDR_WHITE_LEVEL: u32 = 11;
const DISPLAYCONFIG_DEVICE_INFO_SET_SDR_WHITE_LEVEL: u32 = 0xFFFFFFEE;

const OUTPUT_TECH_INTERNAL: u32 = 0x80000000;
const OUTPUT_TECH_DISPLAYPORT_EMBEDDED: u32 = 11;
const OUTPUT_TECH_UDI_EMBEDDED: u32 = 13;

const GENERIC_READ: u32 = 0x80000000;
const GENERIC_WRITE: u32 = 0x40000000;
const FILE_SHARE_READ: u32 = 0x00000001;
const FILE_SHARE_WRITE: u32 = 0x00000002;
const OPEN_EXISTING: u32 = 3;
const INVALID_HANDLE_VALUE: *mut c_void = -1isize as *mut c_void;
const IOCTL_VIDEO_QUERY_DISPLAY_BRIGHTNESS: u32 = 0x00230498;
const IOCTL_VIDEO_SET_DISPLAY_BRIGHTNESS: u32 = 0x0023049C;

type MonitorEnumProc = unsafe extern "system" fn(*mut c_void, *mut c_void, *mut RECT, LPARAM) -> BOOL;

#[link(name = "user32")]
extern "system" {
    fn EnumDisplayMonitors(
        hdc: *mut c_void,
        lprc_clip: *const RECT,
        lpfn_enum: MonitorEnumProc,
        dw_data: LPARAM,
    ) -> BOOL;
    fn GetMonitorInfoW(hmonitor: *mut c_void, lpmi: *mut MonitorInfoExW) -> BOOL;
    fn GetDisplayConfigBufferSizes(
        flags: u32,
        num_path_array_elements: *mut u32,
        num_mode_info_array_elements: *mut u32,
    ) -> i32;
    fn QueryDisplayConfig(
        flags: u32,
        num_path_array_elements: *mut u32,
        path_array: *mut DisplayConfigPathInfo,
        num_mode_info_array_elements: *mut u32,
        mode_info_array: *mut DisplayConfigModeInfo,
        current_topology_id: *mut u32,
    ) -> i32;
    fn DisplayConfigGetDeviceInfo(request_packet: *mut DisplayConfigDeviceInfoHeader) -> i32;
    fn DisplayConfigSetDeviceInfo(set_packet: *mut DisplayConfigDeviceInfoHeader) -> i32;
    fn OpenInputDesktop(dw_flags: u32, f_inherit: i32, dw_desired_access: u32) -> *mut c_void;
    fn CloseDesktop(h_desktop: *mut c_void) -> i32;
    fn GetLastInputInfo(plii: *mut LastInputInfo) -> i32;
}

#[link(name = "dxva2")]
extern "system" {
    fn GetNumberOfPhysicalMonitorsFromHMONITOR(hmonitor: *mut c_void, count: *mut u32) -> BOOL;
    fn GetPhysicalMonitorsFromHMONITOR(
        hmonitor: *mut c_void,
        array_size: u32,
        array: *mut PhysicalMonitor,
    ) -> BOOL;
    fn GetMonitorBrightness(
        hmonitor: *mut c_void,
        min_brightness: *mut u32,
        current_brightness: *mut u32,
        max_brightness: *mut u32,
    ) -> BOOL;
    fn SetMonitorBrightness(hmonitor: *mut c_void, new_brightness: u32) -> BOOL;
    fn DestroyPhysicalMonitors(array_size: u32, array: *mut PhysicalMonitor) -> BOOL;
}

#[link(name = "kernel32")]
extern "system" {
    fn GetTickCount() -> u32;
    fn GetProcAddress(h_module: *mut c_void, lp_proc_name: *const u8) -> *const c_void;
    fn CreateFileW(
        lp_file_name: *const u16,
        dw_desired_access: u32,
        dw_share_mode: u32,
        lp_security_attributes: *mut c_void,
        dw_creation_disposition: u32,
        dw_flags_and_attributes: u32,
        h_template_file: *mut c_void,
    ) -> *mut c_void;
    fn DeviceIoControl(
        h_device: *mut c_void,
        dw_io_control_code: u32,
        lp_in_buffer: *const c_void,
        n_in_buffer_size: u32,
        lp_out_buffer: *mut c_void,
        n_out_buffer_size: u32,
        lp_bytes_returned: *mut u32,
        lp_overlapped: *mut c_void,
    ) -> BOOL;
    fn CloseHandle(h_object: *mut c_void) -> BOOL;
}

// =========================================================================
// DYNAMIC ACTIVE MONITOR DISCOVERY + PERSISTENT LOW-LATENCY BRIGHTNESS
// =========================================================================

#[derive(Debug, Clone)]
pub struct DiscoveredDisplay {
    #[allow(dead_code)]
    pub gdi_name: String,
    pub friendly_name: String,
    pub hmonitor: isize,
    pub adapter_id: Luid,
    pub target_id: u32,
    pub width: u32,
    pub height: u32,
    pub is_internal: bool,
    pub is_hdr: bool,
    pub backend: String,
    pub brightness: u8,
    pub primary: bool,
}

struct DisplayCacheState {
    displays: Vec<DiscoveredDisplay>,
    last_refresh: Option<Instant>,
    last_drag_write: Option<Instant>,
    known_brightness: HashMap<(Luid, u32), u8>,
}

struct CachedDdcHandle {
    mons: Vec<PhysicalMonitor>,
    min_b: u32,
    max_b: u32,
}

impl Drop for CachedDdcHandle {
    fn drop(&mut self) {
        if !self.mons.is_empty() {
            unsafe {
                let _ = DestroyPhysicalMonitors(self.mons.len() as u32, self.mons.as_mut_ptr());
            }
        }
    }
}

static DDC_LOCK: OnceLock<Mutex<()>> = OnceLock::new();
static DISPLAY_CACHE: OnceLock<Mutex<DisplayCacheState>> = OnceLock::new();
static CACHE_EPOCH: AtomicU64 = AtomicU64::new(1);

struct BrightnessWorkerState {
    targets: [AtomicI32; MAX_MONITORS],
    signal: (Mutex<bool>, Condvar),
}

static BRIGHTNESS_WORKER: OnceLock<BrightnessWorkerState> = OnceLock::new();

fn ddc_mutex() -> &'static Mutex<()> {
    DDC_LOCK.get_or_init(|| Mutex::new(()))
}

fn display_cache() -> &'static Mutex<DisplayCacheState> {
    DISPLAY_CACHE.get_or_init(|| {
        Mutex::new(DisplayCacheState {
            displays: Vec::new(),
            last_refresh: None,
            last_drag_write: None,
            known_brightness: HashMap::new(),
        })
    })
}

/// Forces the next monitor query / telemetry tick & brightness worker to re-enumerate active Windows displays immediately.
pub fn invalidate_display_cache() {
    CACHE_EPOCH.fetch_add(1, Ordering::AcqRel);
    if let Ok(mut guard) = display_cache().lock() {
        guard.last_refresh = None;
    }
}

fn utf16_z_to_string(buf: &[u16]) -> String {
    let end = buf.iter().position(|&c| c == 0).unwrap_or(buf.len());
    String::from_utf16_lossy(&buf[..end]).trim().to_string()
}

struct GdiMonitorEntry {
    hmon: isize,
    gdi_name: String,
    width: u32,
    height: u32,
    primary: bool,
}

unsafe extern "system" fn enum_monitors_cb(
    hmon: *mut c_void,
    _hdc: *mut c_void,
    _rc: *mut RECT,
    lparam: LPARAM,
) -> BOOL {
    let out = &mut *(lparam.0 as *mut Vec<GdiMonitorEntry>);
    let mut info = MonitorInfoExW {
        cb_size: std::mem::size_of::<MonitorInfoExW>() as u32,
        rc_monitor: RECT::default(),
        rc_work: RECT::default(),
        dw_flags: 0,
        sz_device: [0u16; 32],
    };
    if GetMonitorInfoW(hmon, &mut info).as_bool() {
        let name = utf16_z_to_string(&info.sz_device);
        let primary = (info.dw_flags & 1) != 0;
        let width = (info.rc_monitor.right - info.rc_monitor.left).max(0) as u32;
        let height = (info.rc_monitor.bottom - info.rc_monitor.top).max(0) as u32;
        out.push(GdiMonitorEntry {
            hmon: hmon as isize,
            gdi_name: name,
            width,
            height,
            primary,
        });
    }
    BOOL(1)
}

/// Direct kernel-mode laptop backlight read via \\.\LCD (< 1ms).
fn read_lcd_ioctl_brightness() -> Option<u8> {
    let path: Vec<u16> = "\\\\.\\LCD\0".encode_utf16().collect();
    unsafe {
        let h = CreateFileW(
            path.as_ptr(),
            GENERIC_READ | GENERIC_WRITE,
            FILE_SHARE_READ | FILE_SHARE_WRITE,
            std::ptr::null_mut(),
            OPEN_EXISTING,
            0,
            std::ptr::null_mut(),
        );
        if h.is_null() || h == INVALID_HANDLE_VALUE {
            return None;
        }
        let mut cur = DisplayBrightness {
            uc_display_policy: 0,
            uc_ac_brightness: 0,
            uc_dc_brightness: 0,
        };
        let mut ret = 0u32;
        let ok = DeviceIoControl(
            h,
            IOCTL_VIDEO_QUERY_DISPLAY_BRIGHTNESS,
            std::ptr::null(),
            0,
            &mut cur as *mut DisplayBrightness as *mut c_void,
            std::mem::size_of::<DisplayBrightness>() as u32,
            &mut ret,
            std::ptr::null_mut(),
        )
        .as_bool();
        let _ = CloseHandle(h);
        if ok {
            let val = if cur.uc_ac_brightness > 0 {
                cur.uc_ac_brightness
            } else {
                cur.uc_dc_brightness
            };
            Some(val.min(100))
        } else {
            None
        }
    }
}

/// Direct kernel-mode laptop backlight write via \\.\LCD (< 1ms — zero PowerShell lag!).
fn write_lcd_ioctl_brightness(pct: u8) -> bool {
    let path: Vec<u16> = "\\\\.\\LCD\0".encode_utf16().collect();
    let v = pct.min(100);
    unsafe {
        let h = CreateFileW(
            path.as_ptr(),
            GENERIC_READ | GENERIC_WRITE,
            FILE_SHARE_READ | FILE_SHARE_WRITE,
            std::ptr::null_mut(),
            OPEN_EXISTING,
            0,
            std::ptr::null_mut(),
        );
        if h.is_null() || h == INVALID_HANDLE_VALUE {
            return false;
        }
        let pkt = DisplayBrightness {
            uc_display_policy: 3, // apply to both AC and DC
            uc_ac_brightness: v,
            uc_dc_brightness: v,
        };
        let mut ret = 0u32;
        let ok = DeviceIoControl(
            h,
            IOCTL_VIDEO_SET_DISPLAY_BRIGHTNESS,
            &pkt as *const DisplayBrightness as *const c_void,
            std::mem::size_of::<DisplayBrightness>() as u32,
            std::ptr::null_mut(),
            0,
            &mut ret,
            std::ptr::null_mut(),
        )
        .as_bool();
        let _ = CloseHandle(h);
        ok
    }
}

fn read_wmi_brightness() -> Option<u8> {
    if let Some(v) = read_lcd_ioctl_brightness() {
        return Some(v);
    }
    let out = Command::new(crate::pc_settings::resolve_powershell_binary())
        .args([
            "-NoProfile",
            "-NonInteractive",
            "-Command",
            "(Get-CimInstance -Namespace root/WMI -ClassName WmiMonitorBrightness | Select-Object -First 1).CurrentBrightness",
        ])
        .creation_flags(CREATE_NO_WINDOW)
        .output()
        .ok()?;
    let s = String::from_utf8_lossy(&out.stdout).trim().to_string();
    s.parse::<u8>().ok().map(|v| v.min(100))
}

fn write_wmi_brightness(pct: u8) -> bool {
    if write_lcd_ioctl_brightness(pct) {
        return true;
    }
    let cmd = format!(
        "(Get-CimInstance -Namespace root/WMI -ClassName WmiMonitorBrightnessMethods | Select-Object -First 1) | Invoke-CimMethod -MethodName WmiSetBrightness -Arguments @{{Timeout=0;Brightness={}}}",
        pct.min(100)
    );
    Command::new(crate::pc_settings::resolve_powershell_binary())
        .args(["-NoProfile", "-NonInteractive", "-Command", &cmd])
        .creation_flags(CREATE_NO_WINDOW)
        .status()
        .map(|s| s.success())
        .unwrap_or(false)
}

fn read_hdr_sdr_brightness(adapter_id: Luid, target_id: u32) -> Option<u8> {
    unsafe {
        let mut sdr = DisplayConfigSdrWhiteLevel {
            header: DisplayConfigDeviceInfoHeader {
                info_type: DISPLAYCONFIG_DEVICE_INFO_GET_SDR_WHITE_LEVEL,
                size: std::mem::size_of::<DisplayConfigSdrWhiteLevel>() as u32,
                adapter_id,
                id: target_id,
            },
            sdr_white_level: 0,
        };
        if DisplayConfigGetDeviceInfo(&mut sdr.header) == 0 && sdr.sdr_white_level >= 1000 {
            let pct = ((sdr.sdr_white_level.saturating_sub(1000)) / 50).min(100) as u8;
            return Some(pct);
        }
    }
    None
}

fn write_hdr_sdr_brightness(adapter_id: Luid, target_id: u32, pct: u8) -> bool {
    unsafe {
        let mut set_pkt = DisplayConfigSetSdrWhiteLevel {
            header: DisplayConfigDeviceInfoHeader {
                info_type: DISPLAYCONFIG_DEVICE_INFO_SET_SDR_WHITE_LEVEL,
                size: std::mem::size_of::<DisplayConfigSetSdrWhiteLevel>() as u32,
                adapter_id,
                id: target_id,
            },
            sdr_white_level: 1000 + 50 * (pct.min(100) as u32),
            final_value: 1,
            _pad: [0; 3],
        };
        DisplayConfigSetDeviceInfo(&mut set_pkt.header) == 0
    }
}

fn open_ddc_handle(hmonitor: isize) -> Option<CachedDdcHandle> {
    unsafe {
        let hmon = hmonitor as *mut c_void;
        let mut count = 0u32;
        if !GetNumberOfPhysicalMonitorsFromHMONITOR(hmon, &mut count).as_bool() || count == 0 {
            return None;
        }
        let mut mons = vec![
            PhysicalMonitor {
                handle: std::ptr::null_mut(),
                description: [0u16; 128],
            };
            count as usize
        ];
        if !GetPhysicalMonitorsFromHMONITOR(hmon, count, mons.as_mut_ptr()).as_bool() {
            return None;
        }
        let mut min_b = 0u32;
        let mut cur_b = 0u32;
        let mut max_b = 100u32;
        let ok = GetMonitorBrightness(mons[0].handle, &mut min_b, &mut cur_b, &mut max_b).as_bool();
        if !ok || max_b <= min_b {
            min_b = 0;
            max_b = 100;
        }
        Some(CachedDdcHandle { mons, min_b, max_b })
    }
}

fn read_ddc_brightness(hmonitor: isize) -> Option<u8> {
    let _guard = ddc_mutex().lock().ok()?;
    unsafe {
        let hmon = hmonitor as *mut c_void;
        let mut count = 0u32;
        if !GetNumberOfPhysicalMonitorsFromHMONITOR(hmon, &mut count).as_bool() || count == 0 {
            return None;
        }
        let mut mons = vec![
            PhysicalMonitor {
                handle: std::ptr::null_mut(),
                description: [0u16; 128],
            };
            count as usize
        ];
        if !GetPhysicalMonitorsFromHMONITOR(hmon, count, mons.as_mut_ptr()).as_bool() {
            return None;
        }
        let mut min_b = 0u32;
        let mut cur_b = 0u32;
        let mut max_b = 100u32;
        let ok = GetMonitorBrightness(mons[0].handle, &mut min_b, &mut cur_b, &mut max_b).as_bool();
        let _ = DestroyPhysicalMonitors(count, mons.as_mut_ptr());
        if ok && max_b > min_b {
            let range = (max_b - min_b) as u64;
            let pct = ((cur_b.saturating_sub(min_b) as u64 * 100) / range).min(100) as u8;
            Some(pct)
        } else {
            None
        }
    }
}

/// Fast DDC/CI write using a persistent cached PhysicalMonitor handle (single I2C call instead of 5!).
fn write_ddc_brightness_cached(
    cache: &mut HashMap<isize, CachedDdcHandle>,
    hmonitor: isize,
    pct: u8,
) -> bool {
    let Ok(_guard) = ddc_mutex().lock() else {
        return false;
    };
    let v = pct.min(100) as u32;

    if let Some(entry) = cache.get(&hmonitor) {
        let range = (entry.max_b.saturating_sub(entry.min_b)) as u64;
        let target = entry.min_b.saturating_add(((v as u64 * range + 50) / 100) as u32);
        let ok = unsafe { SetMonitorBrightness(entry.mons[0].handle, target).as_bool() };
        if ok {
            return true;
        }
        cache.remove(&hmonitor);
    }

    if let Some(entry) = open_ddc_handle(hmonitor) {
        let range = (entry.max_b.saturating_sub(entry.min_b)) as u64;
        let target = entry.min_b.saturating_add(((v as u64 * range + 50) / 100) as u32);
        let ok = unsafe { SetMonitorBrightness(entry.mons[0].handle, target).as_bool() };
        cache.insert(hmonitor, entry);
        return ok;
    }
    false
}

/// Discovers ONLY currently active Windows displays (matching mac_dock's QDC_ONLY_ACTIVE_PATHS logic).
pub fn discover_active_displays() -> Vec<DiscoveredDisplay> {
    let known_map = display_cache()
        .lock()
        .map(|g| g.known_brightness.clone())
        .unwrap_or_default();

    let mut gdi_mons: Vec<GdiMonitorEntry> = Vec::new();
    unsafe {
        let _ = EnumDisplayMonitors(
            std::ptr::null_mut(),
            std::ptr::null(),
            enum_monitors_cb,
            LPARAM(&mut gdi_mons as *mut Vec<GdiMonitorEntry> as isize),
        );
    }

    let mut path_count = 0u32;
    let mut mode_count = 0u32;
    let mut result: Vec<DiscoveredDisplay> = Vec::new();
    let mut seen_targets: Vec<(Luid, u32)> = Vec::new();

    unsafe {
        if GetDisplayConfigBufferSizes(QDC_ONLY_ACTIVE_PATHS, &mut path_count, &mut mode_count) == 0
            && path_count > 0
        {
            let mut paths = vec![std::mem::zeroed::<DisplayConfigPathInfo>(); path_count as usize];
            let mut modes = vec![std::mem::zeroed::<DisplayConfigModeInfo>(); mode_count as usize];
            if QueryDisplayConfig(
                QDC_ONLY_ACTIVE_PATHS,
                &mut path_count,
                paths.as_mut_ptr(),
                &mut mode_count,
                modes.as_mut_ptr(),
                std::ptr::null_mut(),
            ) == 0
            {
                for path in paths.iter().take(path_count as usize) {
                    if (path.flags & DISPLAYCONFIG_PATH_ACTIVE) == 0
                        || path.target_info.target_available == 0
                    {
                        continue;
                    }
                    let key = (path.target_info.adapter_id, path.target_info.id);
                    if seen_targets.contains(&key) {
                        continue;
                    }

                    let mut src = DisplayConfigSourceDeviceName {
                        header: DisplayConfigDeviceInfoHeader {
                            info_type: DISPLAYCONFIG_DEVICE_INFO_GET_SOURCE_NAME,
                            size: std::mem::size_of::<DisplayConfigSourceDeviceName>() as u32,
                            adapter_id: path.source_info.adapter_id,
                            id: path.source_info.id,
                        },
                        view_gdi_device_name: [0u16; 32],
                    };
                    if DisplayConfigGetDeviceInfo(&mut src.header) != 0 {
                        continue;
                    }
                    let gdi_name = utf16_z_to_string(&src.view_gdi_device_name);
                    let Some(gdi) = gdi_mons
                        .iter()
                        .find(|m| m.gdi_name.eq_ignore_ascii_case(&gdi_name))
                    else {
                        continue;
                    };

                    let mut tgt = DisplayConfigTargetDeviceName {
                        header: DisplayConfigDeviceInfoHeader {
                            info_type: DISPLAYCONFIG_DEVICE_INFO_GET_TARGET_NAME,
                            size: std::mem::size_of::<DisplayConfigTargetDeviceName>() as u32,
                            adapter_id: path.target_info.adapter_id,
                            id: path.target_info.id,
                        },
                        flags: 0,
                        output_technology: 0,
                        edid_manufacture_id: 0,
                        edid_product_code_id: 0,
                        connector_instance: 0,
                        monitor_friendly_device_name: [0u16; 64],
                        monitor_device_path: [0u16; 128],
                    };
                    let mut friendly = format!("Display {}", result.len() + 1);
                    let mut tech = path.target_info.output_technology;
                    if DisplayConfigGetDeviceInfo(&mut tgt.header) == 0 {
                        let parsed = utf16_z_to_string(&tgt.monitor_friendly_device_name);
                        if !parsed.is_empty() {
                            friendly = parsed;
                        }
                        tech = tgt.output_technology;
                    }

                    let is_internal = tech == OUTPUT_TECH_INTERNAL
                        || tech == OUTPUT_TECH_DISPLAYPORT_EMBEDDED
                        || tech == OUTPUT_TECH_UDI_EMBEDDED;

                    let mut color_info = DisplayConfigGetAdvancedColorInfo {
                        header: DisplayConfigDeviceInfoHeader {
                            info_type: DISPLAYCONFIG_DEVICE_INFO_GET_ADVANCED_COLOR_INFO,
                            size: std::mem::size_of::<DisplayConfigGetAdvancedColorInfo>() as u32,
                            adapter_id: path.target_info.adapter_id,
                            id: path.target_info.id,
                        },
                        value: 0,
                        color_encoding: 0,
                        bits_per_color_channel: 0,
                    };
                    let is_hdr = DisplayConfigGetDeviceInfo(&mut color_info.header) == 0
                        && (color_info.value & 0x2) != 0;

                    let backend = if is_hdr {
                        "HDR".to_string()
                    } else if is_internal {
                        "WMI".to_string()
                    } else {
                        "DDC/CI".to_string()
                    };

                    // Use cached brightness if already known for this active monitor; read hardware only once
                    let brightness = if let Some(&cached_b) = known_map.get(&key) {
                        cached_b
                    } else if is_hdr {
                        read_hdr_sdr_brightness(path.target_info.adapter_id, path.target_info.id)
                            .unwrap_or(75)
                    } else if is_internal {
                        read_wmi_brightness().unwrap_or(75)
                    } else {
                        read_ddc_brightness(gdi.hmon).unwrap_or(75)
                    };

                    seen_targets.push(key);
                    result.push(DiscoveredDisplay {
                        gdi_name,
                        friendly_name: friendly,
                        hmonitor: gdi.hmon,
                        adapter_id: path.target_info.adapter_id,
                        target_id: path.target_info.id,
                        width: gdi.width,
                        height: gdi.height,
                        is_internal,
                        is_hdr,
                        backend,
                        brightness,
                        primary: gdi.primary,
                    });
                }
            }
        }
    }

    // Sort internal/primary display first so monitor order is deterministic
    result.sort_by_key(|d| (!d.is_internal, !d.primary));

    if let Ok(mut guard) = display_cache().lock() {
        for d in &result {
            guard
                .known_brightness
                .insert((d.adapter_id, d.target_id), d.brightness);
        }
        guard.displays = result.clone();
        guard.last_refresh = Some(Instant::now());
    }
    result
}

fn get_active_displays_fresh(max_age: Duration) -> Vec<DiscoveredDisplay> {
    let (needs_refresh, cached) = display_cache()
        .lock()
        .map(|g| {
            // Never stall an active slider drag with topology re-enumeration unless cache is empty/invalidated
            let dragging_recently = g
                .last_drag_write
                .map(|t| t.elapsed() < Duration::from_millis(1500))
                .unwrap_or(false);
            let expired = g
                .last_refresh
                .map(|t| t.elapsed() >= max_age)
                .unwrap_or(true);
            let should_refresh = g.displays.is_empty() || (expired && !dragging_recently);
            (should_refresh, g.displays.clone())
        })
        .unwrap_or((true, Vec::new()));

    if needs_refresh {
        discover_active_displays()
    } else {
        cached
    }
}

fn write_display_brightness_3tier(
    ddc_cache: &mut HashMap<isize, CachedDdcHandle>,
    disp: &DiscoveredDisplay,
    pct: u8,
) {
    if disp.is_hdr && write_hdr_sdr_brightness(disp.adapter_id, disp.target_id, pct) {
        return;
    }
    if disp.is_internal && write_wmi_brightness(pct) {
        return;
    }
    let _ = write_ddc_brightness_cached(ddc_cache, disp.hmonitor, pct);
}

fn ensure_brightness_worker() -> &'static BrightnessWorkerState {
    BRIGHTNESS_WORKER.get_or_init(|| {
        let state = BrightnessWorkerState {
            targets: std::array::from_fn(|_| AtomicI32::new(-1)),
            signal: (Mutex::new(false), Condvar::new()),
        };
        std::thread::Builder::new()
            .name("solenne-brightness-worker".into())
            .spawn(|| {
                let worker = BRIGHTNESS_WORKER.wait();
                let mut ddc_cache: HashMap<isize, CachedDdcHandle> = HashMap::new();
                let mut last_epoch = CACHE_EPOCH.load(Ordering::Acquire);

                loop {
                    {
                        let (lock, cv) = &worker.signal;
                        let mut wake = lock.lock().unwrap_or_else(|e| e.into_inner());
                        while !*wake {
                            wake = cv.wait(wake).unwrap_or_else(|e| e.into_inner());
                        }
                        *wake = false;
                    }

                    // Drain latest atomic targets continuously while user is sliding (zero queued lag)
                    loop {
                        let cur_epoch = CACHE_EPOCH.load(Ordering::Acquire);
                        if cur_epoch != last_epoch {
                            ddc_cache.clear();
                            last_epoch = cur_epoch;
                        }

                        // Grab cached displays immediately; only discover if empty
                        let snapshot = {
                            let cached = display_cache()
                                .lock()
                                .map(|g| g.displays.clone())
                                .unwrap_or_default();
                            if cached.is_empty() {
                                discover_active_displays()
                            } else {
                                cached
                            }
                        };

                        let mut did_work = false;
                        for idx in 0..snapshot.len().min(MAX_MONITORS) {
                            let pending = worker.targets[idx].swap(-1, Ordering::AcqRel);
                            if (0..=100).contains(&pending) {
                                did_work = true;
                                write_display_brightness_3tier(
                                    &mut ddc_cache,
                                    &snapshot[idx],
                                    pending as u8,
                                );
                                if let Ok(mut guard) = display_cache().lock() {
                                    let key = (snapshot[idx].adapter_id, snapshot[idx].target_id);
                                    guard.known_brightness.insert(key, pending as u8);
                                    if let Some(d) = guard.displays.get_mut(idx) {
                                        d.brightness = pending as u8;
                                    }
                                }
                            }
                        }
                        if !did_work {
                            break;
                        }
                    }
                }
            })
            .ok();
        state
    })
}

/// Queue a coalesced dual-monitor brightness update without EVER blocking the WebSocket thread.
/// (`target`: "m1" | "m2" | "both", `linked_mode`: "sync" | "offset").
pub fn step_monitor_brightness(delta: i32) -> bool {
    let displays = discover_active_displays();
    let cur = displays.first().map(|d| d.brightness as i32).unwrap_or(65);
    let next = (cur + delta).clamp(5, 100) as u8;
    set_monitor_brightness("both", next, "sync")
}

fn parse_monitor_slot(target: &str) -> Option<usize> {
    let norm = target.trim().to_lowercase();
    if let Some(rest) = norm.strip_prefix('m') {
        rest.parse::<usize>().ok().and_then(|n| n.checked_sub(1)).filter(|&i| i < MAX_MONITORS)
    } else {
        norm.parse::<usize>().ok().filter(|&i| i < MAX_MONITORS)
    }
}

pub fn set_monitor_brightness(target: &str, pct: u8, linked_mode: &str) -> bool {
    let pct = pct.min(100);
    let worker = ensure_brightness_worker();

    // Fast non-blocking read of cached active displays + optimistic update
    let mut displays_len = 0usize;
    let mut target_values: Vec<(usize, u8)> = Vec::new();
    let norm_target = target.trim().to_lowercase();
    let parsed_slot = parse_monitor_slot(&norm_target);

    if let Ok(mut guard) = display_cache().lock() {
        guard.last_drag_write = Some(Instant::now());
        displays_len = guard.displays.len();
        if displays_len > 0 {
            if let Some(slot) = parsed_slot {
                let idx = slot.min(displays_len.saturating_sub(1)).min(MAX_MONITORS - 1);
                target_values.push((idx, pct));
            } else if matches!(norm_target.as_str(), "both" | "all") {
                    if linked_mode.eq_ignore_ascii_case("sync") || displays_len < 2 {
                        for idx in 0..displays_len.min(MAX_MONITORS) {
                            target_values.push((idx, pct));
                        }
                    } else {
                        let avg: f32 = guard
                            .displays
                            .iter()
                            .map(|d| d.brightness as f32)
                            .sum::<f32>()
                            / displays_len as f32;
                        let delta = (pct as f32) - avg;
                        for (idx, d) in guard.displays.iter().enumerate().take(MAX_MONITORS) {
                            let next =
                                ((d.brightness as f32) + delta).round().clamp(0.0, 100.0) as u8;
                            target_values.push((idx, next));
                        }
                    }
            } else {
                return false;
            }

            // Optimistically update cache so concurrent telemetry never snaps slider back
            for &(idx, val) in &target_values {
                if let Some(d) = guard.displays.get_mut(idx) {
                    d.brightness = val;
                    let key = (d.adapter_id, d.target_id);
                    guard.known_brightness.insert(key, val);
                }
            }
        }
    }

    if displays_len == 0 {
        // First call before telemetry ran: queue on slot and let worker discover
        if let Some(slot) = parsed_slot {
            worker.targets[slot].store(pct as i32, Ordering::Release);
        } else if matches!(norm_target.as_str(), "both" | "all") {
            for target in &worker.targets {
                target.store(pct as i32, Ordering::Release);
            }
        } else {
            return false;
        }
    } else {
        for (idx, val) in target_values {
            worker.targets[idx].store(val as i32, Ordering::Release);
        }
    }

    let (lock, cv) = &worker.signal;
    if let Ok(mut wake) = lock.lock() {
        *wake = true;
        cv.notify_one();
    }
    true
}

/// Replaces telemetry MonitorInfo list with strictly the currently active displays (1 when single, 2 when dual).
pub fn enrich_monitors(monitors: &mut Vec<MonitorInfo>) {
    let active = get_active_displays_fresh(Duration::from_secs(2));
    if active.is_empty() {
        return;
    }
    monitors.clear();
    for d in &active {
        monitors.push(MonitorInfo {
            name: d.friendly_name.clone(),
            width: d.width,
            height: d.height,
            primary: d.primary,
            brightness: d.brightness,
            backend: d.backend.clone(),
            is_internal: d.is_internal,
        });
    }
}

// =========================================================================
// SYSTEM TOGGLES & QUICK ACTIONS (NIGHT LIGHT, DND, POWER, AUDIO OUT, SNIP)
// =========================================================================

pub fn handle_deck_system_command(action: &str) -> bool {
    match action.trim().to_lowercase().as_str() {
        "night_light_toggle" => toggle_night_light(),
        "dnd_toggle" => toggle_dnd(),
        "power_mode_cycle" => cycle_power_mode(),
        "audio_output_cycle" => cycle_audio_output(),
        "screen_snip" => send_win_shift_s(),
        "lock_pc" => {
            lock_windows_workstation();
            true
        }
        _ => false,
    }
}

fn send_win_shift_s() -> bool {
    unsafe {
        let mk = |vk: VIRTUAL_KEY, up: bool| INPUT {
            r#type: INPUT_KEYBOARD,
            Anonymous: INPUT_0 {
                ki: KEYBDINPUT {
                    wVk: vk,
                    wScan: 0,
                    dwFlags: if up { KEYEVENTF_KEYUP } else { Default::default() },
                    time: 0,
                    dwExtraInfo: 0,
                },
            },
        };
        let inputs = [
            mk(VK_LWIN, false),
            mk(VK_SHIFT, false),
            mk(VK_S, false),
            mk(VK_S, true),
            mk(VK_SHIFT, true),
            mk(VK_LWIN, true),
        ];
        SendInput(&inputs, std::mem::size_of::<INPUT>() as i32) > 0
    }
}

const LOAD_LIBRARY_SEARCH_SYSTEM32: u32 = 0x0000_0800;

unsafe fn load_system32_dll(name: &str) -> *mut c_void {
    #[link(name = "kernel32")]
    extern "system" {
        fn LoadLibraryExW(lp_lib_file_name: *const u16, h_file: *mut c_void, dw_flags: u32) -> *mut c_void;
    }
    let wide: Vec<u16> = name.encode_utf16().chain(std::iter::once(0)).collect();
    LoadLibraryExW(wide.as_ptr(), std::ptr::null_mut(), LOAD_LIBRARY_SEARCH_SYSTEM32)
}

type GetOverlaySchemeFn = unsafe extern "system" fn(*mut GUID) -> u32;
type SetOverlaySchemeFn = unsafe extern "system" fn(*const GUID) -> u32;

struct PowrProfFns {
    get: Option<GetOverlaySchemeFn>,
    set: Option<SetOverlaySchemeFn>,
}

static POWRPROF_FNS: OnceLock<PowrProfFns> = OnceLock::new();

fn powrprof_fns() -> &'static PowrProfFns {
    POWRPROF_FNS.get_or_init(|| unsafe {
        let hmod = load_system32_dll("powrprof.dll");
        if hmod.is_null() {
            return PowrProfFns { get: None, set: None };
        }
        let get_ptr = GetProcAddress(hmod, c"PowerGetEffectiveOverlayScheme".as_ptr().cast());
        let set_ptr = GetProcAddress(hmod, c"PowerSetEffectiveOverlayScheme".as_ptr().cast());
        PowrProfFns {
            get: if get_ptr.is_null() {
                None
            } else {
                Some(std::mem::transmute::<
                    *const std::ffi::c_void,
                    unsafe extern "system" fn(*mut GUID) -> u32,
                >(get_ptr))
            },
            set: if set_ptr.is_null() {
                None
            } else {
                Some(std::mem::transmute::<
                    *const std::ffi::c_void,
                    unsafe extern "system" fn(*const GUID) -> u32,
                >(set_ptr))
            },
        }
    })
}

/// Cycles Windows 11 Power Overlay (Better Battery -> Balanced -> Best Performance) via System32 powrprof.dll
fn cycle_power_mode() -> bool {
    let better_battery = GUID::from_u128(0x961cc777_2547_4f9d_8174_7d86181b8a7a);
    let balanced = GUID::from_u128(0x00000000_0000_0000_0000_000000000000);
    let best_perf = GUID::from_u128(0xded574b5_45a0_4f42_8737_46345c09c238);

    let fns = powrprof_fns();
    let (Some(get_fn), Some(set_fn)) = (fns.get, fns.set) else {
        return false;
    };
    unsafe {
        let mut cur = GUID::zeroed();
        let _ = get_fn(&mut cur);
        let next = if cur == better_battery {
            balanced
        } else if cur == best_perf {
            better_battery
        } else {
            best_perf
        };
        set_fn(&next) == 0
    }
}

/// Sets Windows 11 Power Overlay (saver / balanced / performance) via System32 powrprof.dll,
/// with legacy `powercfg.exe /setactive` fallback.
pub fn set_power_mode(mode: &str) {
    let (overlay_guid, legacy_guid) = match mode.trim().to_lowercase().as_str() {
        "saver" | "power_saver" | "battery" => (
            GUID::from_u128(0x961cc777_2547_4f9d_8174_7d86181b8a7a),
            "a1841308-3541-4fab-bc81-f71556f20b4a",
        ),
        "performance" | "power_performance" | "high" => (
            GUID::from_u128(0xded574b5_45a0_4f42_8737_46345c09c238),
            "8c5e7fda-e8bf-4a96-9a85-a6e23a8c635c",
        ),
        _ => (
            GUID::from_u128(0x00000000_0000_0000_0000_000000000000),
            "381b4222-f694-41f0-9685-ff5bb260df2e",
        ),
    };

    let overlay_ok = powrprof_fns()
        .set
        .map(|set_fn| unsafe { set_fn(&overlay_guid) == 0 })
        .unwrap_or(false);

    if !overlay_ok {
        let _ = Command::new(crate::pc_settings::resolve_system_binary("powercfg.exe"))
            .args(["/setactive", legacy_guid])
            .creation_flags(CREATE_NO_WINDOW)
            .spawn();
    }
}

/// Toggles Windows Night Light via CloudStore binary registry state
fn toggle_night_light() -> bool {
    let ps = r#"
$key = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\CloudStore\Store\DefaultAccount\Current\default$windows.data.bluelightreduction.bluelightreductionstate\windows.data.bluelightreduction.bluelightreductionstate'
$data = (Get-ItemProperty -Path $key -Name Data -ErrorAction Stop).Data
if (-not $data -or $data.Length -lt 21) { exit 1 }
if ($data[18] -eq 0x15) {
    $newData = New-Object byte[] ($data.Length - 2)
    [Array]::Copy($data, 0, $newData, 0, 18)
    $newData[18] = 0x13
    [Array]::Copy($data, 20, $newData, 19, $data.Length - 20)
    $newData[10] = ($data[10] + 1) -band 0xFF
} else {
    $newData = New-Object byte[] ($data.Length + 2)
    [Array]::Copy($data, 0, $newData, 0, 18)
    $newData[18] = 0x15; $newData[19] = 0x10; $newData[20] = 0x00
    [Array]::Copy($data, 19, $newData, 21, $data.Length - 19)
    $newData[10] = ($data[10] + 1) -band 0xFF
}
Set-ItemProperty -Path $key -Name Data -Value $newData -Type Binary
"#;
    Command::new(crate::pc_settings::resolve_powershell_binary())
        .args(["-NoProfile", "-NonInteractive", "-Command", ps])
        .creation_flags(CREATE_NO_WINDOW)
        .spawn()
        .is_ok()
}

/// Toggles Windows Do Not Disturb / Quiet Hours profile
fn toggle_dnd() -> bool {
    let ps = r#"
$k = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Notifications\Settings'
$cur = (Get-ItemProperty -Path $k -Name NOC_GLOBAL_SETTING_TOASTS_ENABLED -ErrorAction SilentlyContinue).NOC_GLOBAL_SETTING_TOASTS_ENABLED
$next = if ($cur -eq 0) { 1 } else { 0 }
Set-ItemProperty -Path $k -Name NOC_GLOBAL_SETTING_TOASTS_ENABLED -Value $next -Type DWord -Force
"#;
    Command::new(crate::pc_settings::resolve_powershell_binary())
        .args(["-NoProfile", "-NonInteractive", "-Command", ps])
        .creation_flags(CREATE_NO_WINDOW)
        .spawn()
        .is_ok()
}

#[repr(C)]
struct IPolicyConfigVtbl {
    query_interface: unsafe extern "system" fn(*mut c_void, *const GUID, *mut *mut c_void) -> HRESULT,
    add_ref: unsafe extern "system" fn(*mut c_void) -> u32,
    release: unsafe extern "system" fn(*mut c_void) -> u32,
    _pad: [*const c_void; 10],
    set_default_endpoint: unsafe extern "system" fn(*mut c_void, PCWSTR, u32) -> HRESULT,
}

#[repr(C)]
struct IPolicyConfigRaw {
    vtbl: *const IPolicyConfigVtbl,
}

fn cycle_audio_output() -> bool {
    unsafe {
        struct ComGuard(bool);
        impl Drop for ComGuard {
            fn drop(&mut self) {
                if self.0 {
                    unsafe { CoUninitialize() };
                }
            }
        }
        let com_hr = CoInitializeEx(None, COINIT_MULTITHREADED);
        let _com = ComGuard(com_hr.is_ok());

        let res = (|| -> Option<bool> {
            let enumerator: IMMDeviceEnumerator =
                CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL).ok()?;
            let current_id = enumerator
                .GetDefaultAudioEndpoint(eRender, eMultimedia)
                .ok()
                .and_then(|d| d.GetId().ok())
                .and_then(|p| {
                    let s = p.to_string().ok();
                    windows::Win32::System::Com::CoTaskMemFree(Some(p.0 as *const _));
                    s
                })
                .unwrap_or_default();

            let col = enumerator
                .EnumAudioEndpoints(eRender, DEVICE_STATE_ACTIVE)
                .ok()?;
            let count = col.GetCount().ok()?;
            if count < 2 {
                return Some(false);
            }

            let mut ids = Vec::new();
            for i in 0..count {
                if let Ok(dev) = col.Item(i) {
                    if let Ok(pw) = dev.GetId() {
                        if let Ok(s) = pw.to_string() {
                            ids.push(s);
                        }
                        windows::Win32::System::Com::CoTaskMemFree(Some(pw.0 as *const _));
                    }
                }
            }
            if ids.len() < 2 {
                return Some(false);
            }
            let cur_idx = ids.iter().position(|x| x == &current_id).unwrap_or(0);
            let next_id = &ids[(cur_idx + 1) % ids.len()];
            let mut wide: Vec<u16> = next_id.encode_utf16().chain(std::iter::once(0)).collect();

            let clsid = GUID::from_u128(0x870af99c_171d_4f9e_af0d_e63df40c2bc9);
            let iid = GUID::from_u128(0xf8679f50_850a_41cf_9c72_430f290290c8);
            let mut raw_ptr: *mut c_void = std::ptr::null_mut();
            let hr = windows::Win32::System::Com::CoCreateInstance(
                &clsid,
                None,
                CLSCTX_ALL,
            )
            .and_then(|unk: windows::core::IUnknown| {
                let hr = (windows::core::Interface::vtable(&unk).QueryInterface)(
                    windows::core::Interface::as_raw(&unk),
                    &iid,
                    &mut raw_ptr,
                );
                if hr.is_ok() {
                    Ok(())
                } else {
                    Err(hr.into())
                }
            });
            if hr.is_ok() && !raw_ptr.is_null() {
                let cfg = &*(raw_ptr as *const IPolicyConfigRaw);
                let pcw = PCWSTR(wide.as_mut_ptr());
                let _ = ((*cfg.vtbl).set_default_endpoint)(raw_ptr, pcw, eConsole.0 as u32);
                let _ = ((*cfg.vtbl).set_default_endpoint)(raw_ptr, pcw, eMultimedia.0 as u32);
                let _ = ((*cfg.vtbl).set_default_endpoint)(raw_ptr, pcw, eCommunications.0 as u32);
                let _ = ((*cfg.vtbl).release)(raw_ptr);
                return Some(true);
            }
            Some(false)
        })();
        res.unwrap_or(false)
    }
}

// =========================================================================
// ACCURATE NATIVE WIN32 TELEMETRY (RAM, NETWORK, DISK R/W) + ON-DEMAND TOP 3 PROCESSES
// Zero PowerShell overhead; dynamic pdh.dll loading for guaranteed MSVC linking
// =========================================================================

#[repr(C)]
struct MemoryStatusEx {
    dw_length: u32,
    dw_memory_load: u32,
    ull_total_phys: u64,
    ull_avail_phys: u64,
    ull_total_page_file: u64,
    ull_avail_page_file: u64,
    ull_total_virtual: u64,
    ull_avail_virtual: u64,
    ull_avail_extended_virtual: u64,
}

#[link(name = "kernel32")]
extern "system" {
    fn GlobalMemoryStatusEx(lp_buffer: *mut MemoryStatusEx) -> BOOL;
}

/// Exact Task-Manager-accurate physical RAM usage in <0.01ms (zero PowerShell).
pub fn sample_ram_native() -> (f32, f32, f32) {
    unsafe {
        let mut st = MemoryStatusEx {
            dw_length: std::mem::size_of::<MemoryStatusEx>() as u32,
            dw_memory_load: 0,
            ull_total_phys: 0,
            ull_avail_phys: 0,
            ull_total_page_file: 0,
            ull_avail_page_file: 0,
            ull_total_virtual: 0,
            ull_avail_virtual: 0,
            ull_avail_extended_virtual: 0,
        };
        if GlobalMemoryStatusEx(&mut st).as_bool() && st.ull_total_phys > 0 {
            let gb = 1024.0 * 1024.0 * 1024.0;
            let total_gb = (st.ull_total_phys as f64) / gb;
            let used_bytes = st.ull_total_phys.saturating_sub(st.ull_avail_phys);
            let used_gb = (used_bytes as f64) / gb;
            let pct = ((used_bytes as f64 / st.ull_total_phys as f64) * 100.0).clamp(0.0, 100.0);
            (
                ((used_gb * 100.0).round() / 100.0) as f32,
                ((total_gb * 100.0).round() / 100.0) as f32,
                ((pct * 10.0).round() / 10.0) as f32,
            )
        } else {
            (0.0, 0.0, 0.0)
        }
    }
}

#[repr(C)]
struct PdhFmtCounterValue {
    c_status: u32,
    _pad: u32,
    double_value: f64,
}

#[repr(C)]
struct PdhFmtCounterValueItemW {
    sz_name: *mut u16,
    fmt_value: PdhFmtCounterValue,
}

type PdhOpenQueryWFn = unsafe extern "system" fn(*const u16, usize, *mut *mut c_void) -> i32;
type PdhAddEnglishCounterWFn =
    unsafe extern "system" fn(*mut c_void, *const u16, usize, *mut *mut c_void) -> i32;
type PdhCollectQueryDataFn = unsafe extern "system" fn(*mut c_void) -> i32;
type PdhGetFormattedCounterValueFn =
    unsafe extern "system" fn(*mut c_void, u32, *mut u32, *mut PdhFmtCounterValue) -> i32;
type PdhGetFormattedCounterArrayWFn = unsafe extern "system" fn(
    *mut c_void,
    u32,
    *mut u32,
    *mut u32,
    *mut PdhFmtCounterValueItemW,
) -> i32;

const PDH_FMT_DOUBLE: u32 = 0x00000200;
const PDH_MORE_DATA: i32 = 0x800007D2u32 as i32;

struct PdhState {
    query: *mut c_void,
    disk_read: *mut c_void,
    disk_write: *mut c_void,
    net_recv: *mut c_void,
    net_sent: *mut c_void,
    collect_fn: PdhCollectQueryDataFn,
    get_val_fn: PdhGetFormattedCounterValueFn,
    get_arr_fn: PdhGetFormattedCounterArrayWFn,
}

// Raw PDH handles are only accessed inside the Mutex below
unsafe impl Send for PdhState {}

static PDH_PERF: OnceLock<Mutex<Option<PdhState>>> = OnceLock::new();

fn init_pdh_state() -> Option<PdhState> {
    unsafe {
        let hmod = load_system32_dll("pdh.dll");
        if hmod.is_null() {
            return None;
        }
        let open_p = GetProcAddress(hmod, c"PdhOpenQueryW".as_ptr().cast());
        let add_p = GetProcAddress(hmod, c"PdhAddEnglishCounterW".as_ptr().cast());
        let collect_p = GetProcAddress(hmod, c"PdhCollectQueryData".as_ptr().cast());
        let get_val_p = GetProcAddress(hmod, c"PdhGetFormattedCounterValue".as_ptr().cast());
        let get_arr_p = GetProcAddress(hmod, c"PdhGetFormattedCounterArrayW".as_ptr().cast());
        if open_p.is_null()
            || add_p.is_null()
            || collect_p.is_null()
            || get_val_p.is_null()
            || get_arr_p.is_null()
        {
            return None;
        }

        let open_fn: PdhOpenQueryWFn = std::mem::transmute(open_p);
        let add_fn: PdhAddEnglishCounterWFn = std::mem::transmute(add_p);
        let collect_fn: PdhCollectQueryDataFn = std::mem::transmute(collect_p);
        let get_val_fn: PdhGetFormattedCounterValueFn = std::mem::transmute(get_val_p);
        let get_arr_fn: PdhGetFormattedCounterArrayWFn = std::mem::transmute(get_arr_p);

        let mut query: *mut c_void = std::ptr::null_mut();
        if open_fn(std::ptr::null(), 0, &mut query) != 0 || query.is_null() {
            return None;
        }

        let add_counter = |path: &str| -> *mut c_void {
            let wide: Vec<u16> = path.encode_utf16().chain(std::iter::once(0)).collect();
            let mut h: *mut c_void = std::ptr::null_mut();
            if add_fn(query, wide.as_ptr(), 0, &mut h) == 0 {
                h
            } else {
                std::ptr::null_mut()
            }
        };

        let disk_read = add_counter("\\PhysicalDisk(_Total)\\Disk Read Bytes/sec");
        let disk_write = add_counter("\\PhysicalDisk(_Total)\\Disk Write Bytes/sec");
        let net_recv = add_counter("\\Network Interface(*)\\Bytes Received/sec");
        let net_sent = add_counter("\\Network Interface(*)\\Bytes Sent/sec");

        // Prime first sample so rate counters have a valid baseline
        let _ = collect_fn(query);

        Some(PdhState {
            query,
            disk_read,
            disk_write,
            net_recv,
            net_sent,
            collect_fn,
            get_val_fn,
            get_arr_fn,
        })
    }
}

unsafe fn read_pdh_scalar(state: &PdhState, counter: *mut c_void) -> f64 {
    if counter.is_null() {
        return 0.0;
    }
    let mut val = PdhFmtCounterValue {
        c_status: 0,
        _pad: 0,
        double_value: 0.0,
    };
    let status = (state.get_val_fn)(counter, PDH_FMT_DOUBLE, std::ptr::null_mut(), &mut val);
    if status == 0 && val.c_status == 0 && val.double_value.is_finite() {
        val.double_value.max(0.0)
    } else {
        0.0
    }
}

unsafe fn read_pdh_array_sum(state: &PdhState, counter: *mut c_void) -> f64 {
    if counter.is_null() {
        return 0.0;
    }
    let mut buf_size = 0u32;
    let mut item_count = 0u32;
    let st = (state.get_arr_fn)(
        counter,
        PDH_FMT_DOUBLE,
        &mut buf_size,
        &mut item_count,
        std::ptr::null_mut(),
    );
    if st != PDH_MORE_DATA || buf_size == 0 {
        return 0.0;
    }
    // Align backing buffer to 8 bytes for PdhFmtCounterValueItemW (contains f64 / pointer).
    let words = (buf_size as usize).div_ceil(std::mem::size_of::<u64>());
    let mut raw = vec![0u64; words];
    let raw_byte_cap = raw.len() * std::mem::size_of::<u64>();
    let items_ptr = raw.as_mut_ptr().cast::<PdhFmtCounterValueItemW>();
    let st2 = (state.get_arr_fn)(
        counter,
        PDH_FMT_DOUBLE,
        &mut buf_size,
        &mut item_count,
        items_ptr,
    );
    if st2 != 0 {
        return 0.0;
    }
    let Some(needed_bytes) = (item_count as usize).checked_mul(std::mem::size_of::<PdhFmtCounterValueItemW>()) else {
        return 0.0;
    };
    if needed_bytes > raw_byte_cap {
        return 0.0;
    }
    let mut sum = 0.0f64;
    let slice = std::slice::from_raw_parts(items_ptr, item_count as usize);
    for item in slice {
        if item.fmt_value.c_status == 0 && item.fmt_value.double_value.is_finite() {
            sum += item.fmt_value.double_value.max(0.0);
        }
    }
    sum
}

/// Samples live (net_down_mbps, net_up_mbps, disk_read_mbps, disk_write_mbps) in <0.2ms via Windows PDH.
pub fn sample_io_rates_native() -> (f32, f32, f32, f32) {
    let lock = PDH_PERF.get_or_init(|| Mutex::new(init_pdh_state()));
    let Ok(guard) = lock.lock() else {
        return (0.0, 0.0, 0.0, 0.0);
    };
    let Some(state) = guard.as_ref() else {
        return (0.0, 0.0, 0.0, 0.0);
    };
    unsafe {
        if (state.collect_fn)(state.query) != 0 {
            return (0.0, 0.0, 0.0, 0.0);
        }
        let net_rx_bps = read_pdh_array_sum(state, state.net_recv);
        let net_tx_bps = read_pdh_array_sum(state, state.net_sent);
        let disk_r_bps = read_pdh_scalar(state, state.disk_read);
        let disk_w_bps = read_pdh_scalar(state, state.disk_write);

        let down_mbps = ((net_rx_bps * 8.0) / 1_000_000.0) as f32;
        let up_mbps = ((net_tx_bps * 8.0) / 1_000_000.0) as f32;
        let disk_read_mb = (disk_r_bps / 1_048_576.0) as f32;
        let disk_write_mb = (disk_w_bps / 1_048_576.0) as f32;

        (
            (down_mbps * 100.0).round() / 100.0,
            (up_mbps * 100.0).round() / 100.0,
            (disk_read_mb * 100.0).round() / 100.0,
            (disk_write_mb * 100.0).round() / 100.0,
        )
    }
}

fn clean_process_display_name(raw_path: &str) -> String {
    let fname = raw_path
        .rsplit(['\\', '/'])
        .next()
        .unwrap_or(raw_path)
        .trim();
    let base = fname
        .strip_suffix(".exe")
        .or_else(|| fname.strip_suffix(".EXE"))
        .unwrap_or(fname);
    let mut chars = base.chars();
    match chars.next() {
        Some(first) => format!("{}{}", first.to_uppercase(), chars.as_str()),
        None => "System".to_string(),
    }
}

fn query_process_name(pid: u32) -> Option<String> {
    use windows::core::PWSTR;
    use windows::Win32::Foundation::CloseHandle as WinCloseHandle;
    use windows::Win32::System::Threading::{
        OpenProcess, QueryFullProcessImageNameW, PROCESS_NAME_WIN32,
        PROCESS_QUERY_LIMITED_INFORMATION,
    };
    unsafe {
        let h = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid).ok()?;
        let mut cap = 1024usize;
        let mut buf = vec![0u16; cap];
        let full_opt = loop {
            let mut len = buf.len() as u32;
            if QueryFullProcessImageNameW(h, PROCESS_NAME_WIN32, PWSTR(buf.as_mut_ptr()), &mut len).is_ok() && len > 0 {
                break Some(String::from_utf16_lossy(&buf[..len as usize]));
            }
            if cap >= 32768 {
                break None;
            }
            cap *= 2;
            buf.resize(cap, 0);
        };
        let _ = WinCloseHandle(h);
        full_opt.map(|s| clean_process_display_name(&s))
    }
}

fn ft_to_u64(ft: windows::Win32::Foundation::FILETIME) -> u64 {
    ((ft.dwHighDateTime as u64) << 32) | (ft.dwLowDateTime as u64)
}

/// Lightweight on-demand Top 3 processes for "cpu" or "ram" (NEVER polled in background!).
pub fn sample_top_processes(metric: &str) -> Vec<crate::protocol::TopProcessItem> {
    use windows::Win32::Foundation::{CloseHandle as WinCloseHandle, FILETIME};
    use windows::Win32::System::ProcessStatus::{
        EnumProcesses, K32GetProcessMemoryInfo, PROCESS_MEMORY_COUNTERS,
    };
    use windows::Win32::System::Threading::{
        GetProcessTimes, GetSystemTimes, OpenProcess, PROCESS_QUERY_LIMITED_INFORMATION,
    };

    let mut pids = vec![0u32; 1024];
    let mut bytes_returned = 0u32;
    loop {
        let cap_bytes = (pids.len() * std::mem::size_of::<u32>()) as u32;
        let ok = unsafe {
            EnumProcesses(pids.as_mut_ptr(), cap_bytes, &mut bytes_returned).is_ok()
        };
        if !ok {
            return Vec::new();
        }
        if bytes_returned < cap_bytes || pids.len() >= 65_536 {
            break;
        }
        pids.resize(pids.len() * 2, 0);
    }
    let count = (bytes_returned as usize) / std::mem::size_of::<u32>();
    pids.truncate(count);

    if metric.eq_ignore_ascii_case("ram") || metric.eq_ignore_ascii_case("memory") {
        let mut by_name: HashMap<String, u64> = HashMap::new();
        for &pid in &pids {
            if pid <= 4 {
                continue;
            }
            unsafe {
                let Ok(h) = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid) else {
                    continue;
                };
                let mut pmc = PROCESS_MEMORY_COUNTERS {
                    cb: std::mem::size_of::<PROCESS_MEMORY_COUNTERS>() as u32,
                    ..Default::default()
                };
                let mem_ok = K32GetProcessMemoryInfo(
                    h,
                    &mut pmc,
                    std::mem::size_of::<PROCESS_MEMORY_COUNTERS>() as u32,
                )
                .as_bool();
                let _ = WinCloseHandle(h);
                if mem_ok && pmc.WorkingSetSize > 0 {
                    if let Some(name) = query_process_name(pid) {
                        *by_name.entry(name).or_insert(0) += pmc.WorkingSetSize as u64;
                    }
                }
            }
        }
        let mut sorted: Vec<(String, u64)> = by_name.into_iter().collect();
        sorted.sort_by_key(|a| std::cmp::Reverse(a.1));
        sorted.truncate(3);
        return sorted
            .into_iter()
            .map(|(name, bytes)| {
                let mb = (bytes as f64) / (1024.0 * 1024.0);
                let display = if mb >= 1024.0 {
                    format!("{:.1} GB", mb / 1024.0)
                } else {
                    format!("{:.0} MB", mb)
                };
                crate::protocol::TopProcessItem {
                    name,
                    value: (mb.round()) as f32,
                    display,
                }
            })
            .collect();
    }

    // CPU: lightweight 2-point delta over 220ms ONLY when user taps the CPU card
    let read_sys_total = || -> u64 {
        unsafe {
            let mut idle = FILETIME::default();
            let mut kernel = FILETIME::default();
            let mut user = FILETIME::default();
            if GetSystemTimes(Some(&mut idle), Some(&mut kernel), Some(&mut user)).is_ok() {
                ft_to_u64(kernel).saturating_add(ft_to_u64(user))
            } else {
                0
            }
        }
    };

    let read_proc_time = |pid: u32| -> Option<u64> {
        unsafe {
            let h = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid).ok()?;
            let mut c = FILETIME::default();
            let mut e = FILETIME::default();
            let mut k = FILETIME::default();
            let mut u = FILETIME::default();
            let ok = GetProcessTimes(h, &mut c, &mut e, &mut k, &mut u).is_ok();
            let _ = WinCloseHandle(h);
            if ok {
                Some(ft_to_u64(k).saturating_add(ft_to_u64(u)))
            } else {
                None
            }
        }
    };

    let sys0 = read_sys_total();
    let mut t0: HashMap<u32, u64> = HashMap::with_capacity(pids.len());
    for &pid in &pids {
        if pid <= 4 {
            continue;
        }
        if let Some(pt) = read_proc_time(pid) {
            t0.insert(pid, pt);
        }
    }

    std::thread::sleep(Duration::from_millis(220));

    let sys1 = read_sys_total();
    let d_sys = sys1.saturating_sub(sys0).max(1) as f64;

    let mut by_name: HashMap<String, f64> = HashMap::new();
    for (&pid, &pt0) in &t0 {
        if let Some(pt1) = read_proc_time(pid) {
            let dp = pt1.saturating_sub(pt0) as f64;
            if dp > 0.0 {
                let pct = ((dp / d_sys) * 100.0).clamp(0.0, 100.0);
                if pct >= 0.1 {
                    if let Some(name) = query_process_name(pid) {
                        *by_name.entry(name).or_insert(0.0) += pct;
                    }
                }
            }
        }
    }

    let mut sorted: Vec<(String, f64)> = by_name.into_iter().collect();
    sorted.sort_by(|a, b| b.1.partial_cmp(&a.1).unwrap_or(std::cmp::Ordering::Equal));
    sorted.truncate(3);
    sorted
        .into_iter()
        .map(|(name, pct)| {
            let clamped = pct.min(100.0);
            crate::protocol::TopProcessItem {
                name,
                value: ((clamped * 10.0).round() / 10.0) as f32,
                display: format!("{:.1}%", clamped),
            }
        })
        .collect()
}


// =========================================================================
// KEYBOARD HOTKEY COMBO SENDER (Native Win32 SendInput)
// Supports combos like: "ctrl+shift+m", "win+alt+r", "alt+f4", "f12"
// =========================================================================

fn is_extended_vk(vk: u16) -> bool {
    matches!(
        vk,
        0x21..=0x28 // PageUp, PageDown, End, Home, Left, Up, Right, Down
            | 0x2C  // PrintScreen
            | 0x2D  // Insert
            | 0x2E  // Delete
            | 0x5B  // LWin
            | 0x5C  // RWin
            | 0x5D  // Apps
            | 0xA3  // RControl
            | 0xA5  // RMenu (AltGr)
            | 0xAD..=0xB3 // Media & Volume keys
            | 0xA6..=0xAC // Browser keys
    )
}

fn is_modifier_vk(vk: u16) -> bool {
    matches!(
        vk,
        0x10 | 0x11 | 0x12 | 0x5B | 0x5C | 0xA0..=0xA5
    )
}

pub fn send_hotkey_combo(combo: &str) -> Result<(), String> {
    let tokens: Vec<String> = combo
        .split('+')
        .map(|s| s.trim().to_lowercase())
        .filter(|s| !s.is_empty())
        .collect();
    if tokens.is_empty() {
        return Err("Empty hotkey combo".into());
    }

    let mut modifiers: Vec<VIRTUAL_KEY> = Vec::new();
    let mut keys: Vec<VIRTUAL_KEY> = Vec::new();
    for t in &tokens {
        let vk = parse_vk_token(t).ok_or_else(|| format!("Unknown key in hotkey: '{t}'"))?;
        if is_modifier_vk(vk.0) {
            if !modifiers.contains(&vk) {
                modifiers.push(vk);
            }
        } else {
            keys.push(vk);
        }
    }

    // Support modifier-only taps (e.g. "win", "ctrl+alt") as well as full chords (e.g. "ctrl+c")
    unsafe {
        let mk = |vk: VIRTUAL_KEY, up: bool| {
            let scan = MapVirtualKeyW(vk.0 as u32, MAPVK_VK_TO_VSC) as u16;
            let mut flags = KEYBD_EVENT_FLAGS(0);
            if is_extended_vk(vk.0) {
                flags |= KEYEVENTF_EXTENDEDKEY;
            }
            if up {
                flags |= KEYEVENTF_KEYUP;
            }
            INPUT {
                r#type: INPUT_KEYBOARD,
                Anonymous: INPUT_0 {
                    ki: KEYBDINPUT {
                        wVk: vk,
                        wScan: scan,
                        dwFlags: flags,
                        time: 0,
                        dwExtraInfo: 0,
                    },
                },
            }
        };

        let send_batch = |batch: &[INPUT]| -> Result<(), String> {
            if batch.is_empty() {
                return Ok(());
            }
            let sent = SendInput(batch, std::mem::size_of::<INPUT>() as i32);
            if sent == 0 {
                return Err("SendInput failed for hotkey (target window may be elevated)".into());
            }
            Ok(())
        };

        // 1. Press modifiers down; always release them on any error path so keys never stick down.
        let mut mods_pressed = false;
        let run_res = (|| -> Result<(), String> {
            if !modifiers.is_empty() {
                let mod_down: Vec<INPUT> = modifiers.iter().map(|&vk| mk(vk, false)).collect();
                send_batch(&mod_down)?;
                mods_pressed = true;
                std::thread::sleep(Duration::from_millis(18));
            }

            if !keys.is_empty() {
                let keys_down: Vec<INPUT> = keys.iter().map(|&vk| mk(vk, false)).collect();
                let key_res = send_batch(&keys_down);
                std::thread::sleep(Duration::from_millis(24));
                let keys_up: Vec<INPUT> = keys.iter().rev().map(|&vk| mk(vk, true)).collect();
                let _ = SendInput(&keys_up, std::mem::size_of::<INPUT>() as i32);
                std::thread::sleep(Duration::from_millis(14));
                key_res?;
            } else {
                std::thread::sleep(Duration::from_millis(24));
            }
            Ok(())
        })();

        if mods_pressed {
            let mod_up: Vec<INPUT> = modifiers.iter().rev().map(|&vk| mk(vk, true)).collect();
            let _ = SendInput(&mod_up, std::mem::size_of::<INPUT>() as i32);
        }
        run_res?;
    }
    Ok(())
}

fn parse_vk_token(t: &str) -> Option<VIRTUAL_KEY> {
    if t.len() == 1 {
        let b = t.as_bytes()[0];
        if b.is_ascii_lowercase() {
            return Some(VIRTUAL_KEY((b - b'a' + 0x41) as u16));
        }
        if b.is_ascii_digit() {
            return Some(VIRTUAL_KEY(b as u16));
        }
    }
    let code: u16 = match t {
        "ctrl" | "control" | "lctrl" | "controlleft" => 0xA2,
        "rctrl" | "controlright" => 0xA3,
        "shift" | "lshift" | "shiftleft" => 0xA0,
        "rshift" | "shiftright" => 0xA1,
        "alt" | "lalt" | "altleft" => 0xA4,
        "ralt" | "altgr" | "altright" => 0xA5,
        "win" | "lwin" | "meta" | "metaleft" | "super" => 0x5B,
        "rwin" | "metaright" => 0x5C,
        "enter" | "return" => 0x0D,
        "esc" | "escape" => 0x1B,
        "tab" => 0x09,
        "space" | "spacebar" => 0x20,
        "backspace" | "bksp" => 0x08,
        "delete" | "del" => 0x2E,
        "insert" | "ins" => 0x2D,
        "home" => 0x24,
        "end" => 0x23,
        "pageup" | "pgup" => 0x21,
        "pagedown" | "pgdn" => 0x22,
        "left" | "arrowleft" => 0x25,
        "up" | "arrowup" => 0x26,
        "right" | "arrowright" => 0x27,
        "down" | "arrowdown" => 0x28,
        "printscreen" | "prtsc" | "snapshot" => 0x2C,
        "capslock" => 0x14,
        "numlock" => 0x90,
        "scrolllock" => 0x91,
        "pause" => 0x13,
        "play_pause" | "media_play_pause" | "mediaplaypause" => 0xB3,
        "next" | "media_next" | "mediatracknext" => 0xB0,
        "prev" | "media_prev" | "mediatrackprevious" => 0xB1,
        "mute" | "vol_mute" | "audiovolumemute" => 0xAD,
        "vol_up" | "audiovolumeup" => 0xAF,
        "vol_down" | "audiovolumedown" => 0xAE,
        "browser_back" => 0xA6,
        "browser_forward" => 0xA7,
        "browser_refresh" => 0xA8,
        "f1" => 0x70, "f2" => 0x71, "f3" => 0x72, "f4" => 0x73,
        "f5" => 0x74, "f6" => 0x75, "f7" => 0x76, "f8" => 0x77,
        "f9" => 0x78, "f10" => 0x79, "f11" => 0x7A, "f12" => 0x7B,
        "f13" => 0x7C, "f14" => 0x7D, "f15" => 0x7E, "f16" => 0x7F,
        "f17" => 0x80, "f18" => 0x81, "f19" => 0x82, "f20" => 0x83,
        "f21" => 0x84, "f22" => 0x85, "f23" => 0x86, "f24" => 0x87,
        "numpad0" => 0x60, "numpad1" => 0x61, "numpad2" => 0x62, "numpad3" => 0x63,
        "numpad4" => 0x64, "numpad5" => 0x65, "numpad6" => 0x66, "numpad7" => 0x67,
        "numpad8" => 0x68, "numpad9" => 0x69,
        "." | "period" => 0xBE,
        "," | "comma" => 0xBC,
        ";" | "semicolon" => 0xBA,
        "/" | "slash" => 0xBF,
        "\\" | "backslash" => 0xDC,
        "-" | "minus" => 0xBD,
        "=" | "equal" | "plus" => 0xBB,
        "[" | "bracketleft" => 0xDB,
        "]" | "bracketright" => 0xDD,
        "'" | "quote" => 0xDE,
        "`" | "backquote" => 0xC0,
        _ => return None,
    };
    Some(VIRTUAL_KEY(code))
}


// =========================================================================
// FAST NATIVE WIN32 REGISTRY READER FOR LIVE TOGGLE STATES
// (Night Light, Do Not Disturb, Dark Mode — zero PowerShell overhead)
// =========================================================================

const HKEY_CURRENT_USER: isize = -2147483647isize; // 0x80000001
const KEY_READ: u32 = 0x20019;

#[link(name = "advapi32")]
extern "system" {
    fn RegOpenKeyExW(
        hkey: isize,
        lp_sub_key: *const u16,
        ul_options: u32,
        sam_desired: u32,
        phk_result: *mut isize,
    ) -> i32;
    fn RegQueryValueExW(
        hkey: isize,
        lp_value_name: *const u16,
        lp_reserved: *mut u32,
        lp_type: *mut u32,
        lp_data: *mut u8,
        lpcb_data: *mut u32,
    ) -> i32;
    fn RegCloseKey(hkey: isize) -> i32;
}

fn to_wide_null(s: &str) -> Vec<u16> {
    s.encode_utf16().chain(std::iter::once(0)).collect()
}

fn read_hkcu_dword(subkey: &str, value_name: &str) -> Option<u32> {
    unsafe {
        let sub_w = to_wide_null(subkey);
        let val_w = to_wide_null(value_name);
        let mut hkey: isize = 0;
        if RegOpenKeyExW(HKEY_CURRENT_USER, sub_w.as_ptr(), 0, KEY_READ, &mut hkey) != 0 {
            return None;
        }
        let mut data: u32 = 0;
        let mut size: u32 = 4;
        let mut reg_type: u32 = 0;
        let rc = RegQueryValueExW(
            hkey,
            val_w.as_ptr(),
            std::ptr::null_mut(),
            &mut reg_type,
            &mut data as *mut u32 as *mut u8,
            &mut size,
        );
        RegCloseKey(hkey);
        if rc == 0 {
            Some(data)
        } else {
            None
        }
    }
}

fn read_hkcu_binary(subkey: &str, value_name: &str) -> Option<Vec<u8>> {
    unsafe {
        let sub_w = to_wide_null(subkey);
        let val_w = to_wide_null(value_name);
        let mut hkey: isize = 0;
        if RegOpenKeyExW(HKEY_CURRENT_USER, sub_w.as_ptr(), 0, KEY_READ, &mut hkey) != 0 {
            return None;
        }
        let mut size: u32 = 0;
        let mut reg_type: u32 = 0;
        let rc1 = RegQueryValueExW(
            hkey,
            val_w.as_ptr(),
            std::ptr::null_mut(),
            &mut reg_type,
            std::ptr::null_mut(),
            &mut size,
        );
        if rc1 != 0 || size == 0 || size > 4096 {
            RegCloseKey(hkey);
            return None;
        }
        let mut buf = vec![0u8; size as usize];
        let rc2 = RegQueryValueExW(
            hkey,
            val_w.as_ptr(),
            std::ptr::null_mut(),
            &mut reg_type,
            buf.as_mut_ptr(),
            &mut size,
        );
        RegCloseKey(hkey);
        if rc2 == 0 {
            buf.truncate(size as usize);
            Some(buf)
        } else {
            None
        }
    }
}

/// Reads current Windows (night_light, dnd, dark_mode) toggle states natively in <0.1ms.
pub fn read_windows_toggle_states() -> (bool, bool, bool) {
    let night_light = read_hkcu_binary(
        r"Software\Microsoft\Windows\CurrentVersion\CloudStore\Store\DefaultAccount\Current\default$windows.data.bluelightreduction.bluelightreductionstate\windows.data.bluelightreduction.bluelightreductionstate",
        "Data",
    )
    .and_then(|d| d.get(18).copied())
    .map(|b| b == 0x15)
    .unwrap_or(false);

    let dnd = read_hkcu_dword(
        r"Software\Microsoft\Windows\CurrentVersion\Notifications\Settings",
        "NOC_GLOBAL_SETTING_TOASTS_ENABLED",
    )
    .map(|v| v == 0)
    .unwrap_or(false);

    let dark_mode = read_hkcu_dword(
        r"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize",
        "AppsUseLightTheme",
    )
    .map(|v| v == 0)
    .unwrap_or(true);

    (night_light, dnd, dark_mode)
}

/// Returns true when Windows is on the lock screen / secure desktop (Win+L).
pub fn is_pc_locked() -> bool {
    unsafe {
        let hdesk = OpenInputDesktop(0, 0, DESKTOP_SWITCHDESKTOP);
        if hdesk.is_null() {
            true
        } else {
            let _ = CloseDesktop(hdesk);
            false
        }
    }
}

/// Returns true when a fullscreen game, video, or presentation is active on Windows.
pub fn is_fullscreen_app_active() -> bool {
    #[cfg(target_os = "windows")]
    {
        #[link(name = "shell32")]
        extern "system" {
            fn SHQueryUserNotificationState(pquns: *mut i32) -> i32;
        }
        let mut state: i32 = 0;
        let hr = unsafe { SHQueryUserNotificationState(&mut state) };
        // QUNS_BUSY = 2, QUNS_RUNNING_D3D_FULL_SCREEN = 3, QUNS_PRESENTATION_MODE = 4
        hr == 0 && matches!(state, 2 | 3 | 4)
    }
    #[cfg(not(target_os = "windows"))]
    {
        false
    }
}

/// Returns seconds since last keyboard or mouse input on Windows (suppressed during fullscreen video/games).
pub fn get_pc_idle_seconds() -> u32 {
    if is_fullscreen_app_active() {
        return 0;
    }
    unsafe {
        let mut lii = LastInputInfo {
            cb_size: std::mem::size_of::<LastInputInfo>() as u32,
            dw_time: 0,
        };
        if GetLastInputInfo(&mut lii) != 0 {
            let now = GetTickCount();
            now.wrapping_sub(lii.dw_time) / 1000
        } else {
            0
        }
    }
}
