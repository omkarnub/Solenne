use crate::deck_studio::model::InstalledApp;
use crate::security::SecurityState;
use base64::Engine;
use image::imageops::FilterType;
use image::{DynamicImage, ImageFormat, RgbaImage};
use std::collections::{HashMap, HashSet};
use std::fs;
use std::io::Cursor;
use std::path::PathBuf;
use std::sync::{OnceLock, RwLock};
use windows::core::{w, Interface, GUID, PCWSTR};
use windows::Win32::Foundation::{PROPERTYKEY, SIZE};
use windows::Win32::Graphics::Gdi::{
    CreateCompatibleDC, DeleteDC, DeleteObject, GetDIBits, GetObjectW, BITMAP, BITMAPINFO,
    BITMAPINFOHEADER, BI_RGB, DIB_RGB_COLORS, HBITMAP,
};
use windows::Win32::System::Com::{
    CoCreateInstance, CoInitializeEx, CoTaskMemFree, CoUninitialize, CLSCTX_ALL,
    COINIT_APARTMENTTHREADED,
};
use windows::Win32::UI::Shell::Common::COMDLG_FILTERSPEC;
use windows::Win32::UI::Shell::{
    BHID_EnumItems, FileOpenDialog, FOLDERID_AppsFolder, IEnumShellItems, IFileOpenDialog,
    IShellItem, IShellItem2, IShellItemImageFactory, SHCreateItemFromParsingName,
    SHGetKnownFolderItem, FOS_FILEMUSTEXIST,
    FOS_FORCEFILESYSTEM, FOS_PICKFOLDERS, KF_FLAG_DEFAULT, SIGDN_FILESYSPATH, SIGDN_NORMALDISPLAY,
    SIIGBF_BIGGERSIZEOK, SIIGBF_ICONONLY, SIIGBF_RESIZETOFIT,
};

const PKEY_APP_USER_MODEL_ID: PROPERTYKEY = PROPERTYKEY {
    fmtid: GUID::from_values(
        0x9F4C2855,
        0x9F79,
        0x4B39,
        [0xA8, 0xD0, 0xE1, 0xD4, 0x2D, 0xE1, 0xD5, 0xF3],
    ),
    pid: 5,
};

static APPS_CACHE: OnceLock<RwLock<Vec<InstalledApp>>> = OnceLock::new();
static EXE_ICON_CACHE: OnceLock<RwLock<HashMap<String, String>>> = OnceLock::new();

fn cache_lock() -> &'static RwLock<Vec<InstalledApp>> {
    APPS_CACHE.get_or_init(|| RwLock::new(Vec::new()))
}

fn cache_file_path() -> PathBuf {
    SecurityState::data_dir().join("installed_apps_cache_v2.json")
}

struct ComGuard {
    initialized: bool,
}

impl ComGuard {
    fn init_sta() -> Self {
        let hr = unsafe { CoInitializeEx(None, COINIT_APARTMENTTHREADED) };
        Self {
            initialized: hr.is_ok(),
        }
    }
}

impl Drop for ComGuard {
    fn drop(&mut self) {
        if self.initialized {
            unsafe { CoUninitialize() };
        }
    }
}

/// Filter out uninstallers only, without hiding real apps whose names contain
/// words like "help", "setup", or "update".
pub fn is_uninstaller_name(name: &str) -> bool {
    let lower = name.trim().to_lowercase();
    lower.contains("uninstall")
        || lower.starts_with("uninst")
        || lower.starts_with("remove ")
}

/// Enumerates ALL apps in Windows `shell:AppsFolder` (both Win32 and Microsoft Store)
/// natively via COM on the calling thread, extracting 64x64 transparent PNG icons
/// via `IShellItemImageFactory`. Cached to memory and versioned disk cache.
pub fn scan_installed_apps(force_refresh: bool) -> Result<Vec<InstalledApp>, String> {
    if !force_refresh {
        if let Ok(g) = cache_lock().read() {
            if !g.is_empty() {
                return Ok(g.clone());
            }
        }
        if let Ok(raw) = fs::read_to_string(cache_file_path()) {
            if let Ok(parsed) = serde_json::from_str::<Vec<InstalledApp>>(&raw) {
                if !parsed.is_empty() {
                    if let Ok(mut g) = cache_lock().write() {
                        *g = parsed.clone();
                    }
                    return Ok(parsed);
                }
            }
        }
    }

    let apps = enumerate_apps_folder_native()?;

    if !apps.is_empty() {
        if let Ok(mut g) = cache_lock().write() {
            *g = apps.clone();
        }
        if let Ok(json) = serde_json::to_string(&apps) {
            let _ = crate::security::atomic_write_bytes(&cache_file_path(), json.as_bytes());
        }
    }

    Ok(apps)
}

fn enumerate_apps_folder_native() -> Result<Vec<InstalledApp>, String> {
    let _com = ComGuard::init_sta();

    let apps_folder: IShellItem = unsafe {
        SHGetKnownFolderItem(&FOLDERID_AppsFolder, KF_FLAG_DEFAULT, None)
            .map_err(|e| format!("Failed to open shell:AppsFolder: {e}"))?
    };

    let enumerator: IEnumShellItems = unsafe {
        apps_folder
            .BindToHandler(None, &BHID_EnumItems)
            .map_err(|e| format!("Failed to enumerate shell:AppsFolder: {e}"))?
    };

    let mut results = Vec::new();
    let mut seen_aumids: HashSet<String> = HashSet::new();

    loop {
        let mut batch: [Option<IShellItem>; 1] = [None];
        let mut fetched: u32 = 0;
        let res = unsafe { enumerator.Next(&mut batch, Some(&mut fetched)) };
        if res.is_err() || fetched == 0 {
            break;
        }
        let Some(item) = batch[0].take() else {
            continue;
        };

        let name = unsafe {
            match item.GetDisplayName(SIGDN_NORMALDISPLAY) {
                Ok(pw) => {
                    let s = pw.to_string().unwrap_or_default().trim().to_string();
                    CoTaskMemFree(Some(pw.0 as *const _));
                    s
                }
                Err(_) => String::new(),
            }
        };

        if name.is_empty() || is_uninstaller_name(&name) {
            continue;
        }

        let aumid = unsafe {
            item.cast::<IShellItem2>()
                .ok()
                .and_then(|item2| item2.GetString(&PKEY_APP_USER_MODEL_ID).ok())
                .map(|pw| {
                    let s = pw.to_string().unwrap_or_default().trim().to_string();
                    CoTaskMemFree(Some(pw.0 as *const _));
                    s
                })
                .unwrap_or_default()
        };

        if aumid.is_empty() {
            continue;
        }

        let dedup_key = aumid.to_lowercase();
        if !seen_aumids.insert(dedup_key) {
            continue;
        }

        let icon_data_url = extract_shell_item_icon_png(&item, 64).unwrap_or_default();
        let target = format!("shell:AppsFolder\\{aumid}");

        results.push(InstalledApp {
            name,
            aumid,
            target,
            icon_data_url,
        });
    }

    results.sort_by_key(|a| a.name.to_lowercase());
    Ok(results)
}

fn extract_shell_item_icon_png(item: &IShellItem, px: i32) -> Option<String> {
    let factory: IShellItemImageFactory = item.cast().ok()?;
    let size = SIZE { cx: px, cy: px };
    let hbmp: HBITMAP = unsafe {
        factory
            .GetImage(size, SIIGBF_ICONONLY | SIIGBF_BIGGERSIZEOK)
            .or_else(|_| factory.GetImage(size, SIIGBF_RESIZETOFIT))
            .ok()?
    };

    let png_data_url = hbitmap_to_png_data_url(hbmp);
    unsafe {
        let _ = DeleteObject(hbmp.into());
    }
    png_data_url
}

fn hbitmap_to_png_data_url(hbmp: HBITMAP) -> Option<String> {
    unsafe {
        let mut bmp = BITMAP::default();
        let got = GetObjectW(
            hbmp.into(),
            std::mem::size_of::<BITMAP>() as i32,
            Some(&mut bmp as *mut _ as *mut _),
        );
        if got == 0 || bmp.bmWidth <= 0 || bmp.bmHeight <= 0 {
            return None;
        }
        let w = bmp.bmWidth as u32;
        let h = bmp.bmHeight as u32;

        let hdc = CreateCompatibleDC(None);
        if hdc.is_invalid() {
            return None;
        }

        let mut bmi = BITMAPINFO {
            bmiHeader: BITMAPINFOHEADER {
                biSize: std::mem::size_of::<BITMAPINFOHEADER>() as u32,
                biWidth: w as i32,
                biHeight: -(h as i32), // top-down DIB
                biPlanes: 1,
                biBitCount: 32,
                biCompression: BI_RGB.0,
                ..Default::default()
            },
            ..Default::default()
        };

        let byte_count = w.checked_mul(h)?.checked_mul(4)?;
        let mut bgra = vec![0u8; byte_count as usize];
        let lines = GetDIBits(
            hdc,
            hbmp,
            0,
            h,
            Some(bgra.as_mut_ptr() as *mut _),
            &mut bmi,
            DIB_RGB_COLORS,
        );
        let _ = DeleteDC(hdc);
        if lines == 0 {
            return None;
        }

        // Convert BGRA -> RGBA keeping full alpha transparency
        let mut has_alpha = false;
        let bgra_chunks = bgra.as_chunks::<4>().0;
        for chunk in bgra_chunks {
            if chunk[3] != 0 {
                has_alpha = true;
                break;
            }
        }

        let mut rgba = vec![0u8; bgra.len()];
        for (src, dst) in bgra_chunks.iter().zip(rgba.as_chunks_mut::<4>().0.iter_mut()) {
            dst[0] = src[2];
            dst[1] = src[1];
            dst[2] = src[0];
            dst[3] = if has_alpha { src[3] } else { 255 };
        }

        let img = RgbaImage::from_raw(w, h, rgba)?;
        let mut png_bytes = Vec::new();
        DynamicImage::ImageRgba8(img)
            .write_to(&mut Cursor::new(&mut png_bytes), ImageFormat::Png)
            .ok()?;

        let b64 = base64::engine::general_purpose::STANDARD.encode(&png_bytes);
        Some(format!("data:image/png;base64,{b64}"))
    }
}


/// Extracts and caches a 36x36 transparent PNG data URL for any Windows executable path.
pub fn extract_exe_icon_png_cached(exe_path: &str) -> String {
    let trimmed = exe_path.trim();
    if trimmed.is_empty() {
        return String::new();
    }
    let key = trimmed.to_lowercase();
    let cache = EXE_ICON_CACHE.get_or_init(|| RwLock::new(HashMap::new()));
    if let Ok(guard) = cache.read() {
        if let Some(existing) = guard.get(&key) {
            return existing.clone();
        }
    }

    let extracted = (|| -> Option<String> {
        let _com = ComGuard::init_sta();
        let wide: Vec<u16> = trimmed.encode_utf16().chain(std::iter::once(0)).collect();
        let item: IShellItem =
            unsafe { SHCreateItemFromParsingName(PCWSTR(wide.as_ptr()), None) }.ok()?;
        extract_shell_item_icon_png(&item, 36)
    })()
    .unwrap_or_default();

    if let Ok(mut guard) = cache.write() {
        if guard.len() > 256 {
            guard.clear();
        }
        guard.insert(key, extracted.clone());
    }
    extracted
}

/// Downscales an app icon data URL to 36x36 PNG for compact phone DeckSync payloads.
/// Enforces strict size and pixel limits to block PNG decompression bombs.
pub fn downscale_icon_for_phone(data_url: &str) -> String {
    const MAX_ICON_DATA_URL_LEN: usize = 512 * 1024;
    if data_url.len() > MAX_ICON_DATA_URL_LEN {
        return String::new();
    }
    let Some(b64) = data_url.strip_prefix("data:image/png;base64,") else {
        return String::new();
    };
    let Ok(bytes) = base64::engine::general_purpose::STANDARD.decode(b64) else {
        return String::new();
    };
    let mut reader = image::ImageReader::new(Cursor::new(&bytes));
    reader.set_format(ImageFormat::Png);
    let mut limits = image::Limits::default();
    limits.max_image_width = Some(1024);
    limits.max_image_height = Some(1024);
    limits.max_alloc = Some(16 * 1024 * 1024);
    reader.limits(limits);
    let Ok(img) = reader.decode() else {
        return String::new();
    };
    if img.width() <= 36 && img.height() <= 36 {
        return data_url.to_string();
    }
    let resized = img.resize_exact(36, 36, FilterType::Triangle);
    let mut out = Vec::new();
    if resized
        .write_to(&mut Cursor::new(&mut out), ImageFormat::Png)
        .is_ok()
    {
        let encoded = base64::engine::general_purpose::STANDARD.encode(&out);
        format!("data:image/png;base64,{encoded}")
    } else {
        String::new()
    }
}

/// Native Windows IFileOpenDialog for browsing .exe, files, or folders.
pub fn browse_path_native(kind: &str) -> Result<Option<String>, String> {
    let _com = ComGuard::init_sta();
    unsafe {
        let dialog: IFileOpenDialog = CoCreateInstance(&FileOpenDialog, None, CLSCTX_ALL)
            .map_err(|e| format!("Failed to open file dialog: {e}"))?;

        let mut opts = dialog
            .GetOptions()
            .map_err(|e| format!("Failed to read dialog options: {e}"))?;
        opts |= FOS_FORCEFILESYSTEM | FOS_FILEMUSTEXIST;
        if kind == "folder" {
            opts |= FOS_PICKFOLDERS;
        }
        dialog
            .SetOptions(opts)
            .map_err(|e| format!("Failed to configure dialog: {e}"))?;

        if kind == "exe" {
            let filters = [
                COMDLG_FILTERSPEC {
                    pszName: w!("Applications (*.exe;*.lnk;*.bat;*.cmd)"),
                    pszSpec: w!("*.exe;*.lnk;*.bat;*.cmd"),
                },
                COMDLG_FILTERSPEC {
                    pszName: w!("All Files (*.*)"),
                    pszSpec: w!("*.*"),
                },
            ];
            let _ = dialog.SetFileTypes(&filters);
            let _ = dialog.SetTitle(w!("Select Application"));
        } else if kind == "folder" {
            let _ = dialog.SetTitle(w!("Select Folder"));
        } else {
            let _ = dialog.SetTitle(w!("Select File"));
        }

        if dialog.Show(None).is_err() {
            // User cancelled the dialog
            return Ok(None);
        }

        let item = dialog
            .GetResult()
            .map_err(|e| format!("Failed to get selected path: {e}"))?;
        let pw = item
            .GetDisplayName(SIGDN_FILESYSPATH)
            .map_err(|e| format!("Failed to read selected path: {e}"))?;
        let path_str = pw.to_string().unwrap_or_default();
        CoTaskMemFree(Some(pw.0 as *const _));

        if path_str.is_empty() {
            Ok(None)
        } else {
            Ok(Some(path_str))
        }
    }
}
