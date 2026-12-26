fn main() {
    // Auto-sync generated PC/Android Faces assets from faces-core/ (single source of truth).
    match std::process::Command::new("node")
        .arg("../scripts/sync-faces.mjs")
        .status()
    {
        Ok(s) if s.success() => {}
        Ok(s) => panic!("Failed to run `node ../scripts/sync-faces.mjs` (exit: {s})."),
        Err(e) => {
            let is_release = std::env::var("PROFILE").is_ok_and(|p| p == "release");
            if is_release {
                panic!(
                    "Release builds require Node.js to sync generated Faces assets from faces-core/ ({e})."
                );
            }
            println!(
                "cargo:warning=Could not run `node ../scripts/sync-faces.mjs` ({e}). Install Node.js to sync generated Faces assets from faces-core/."
            );
            let required = std::path::Path::new("frontend/face-studio/index.html");
            if !required.is_file() {
                panic!(
                    "Missing {} and Node.js could not be executed ({e}). Install Node.js and rebuild.",
                    required.display()
                );
            }
        }
    }

    // Auto-stage pc/frontend -> pc/frontend-dist on Windows so `cargo run --release`
    // always embeds fresh UI assets without requiring a separate manual PowerShell step.
    #[cfg(target_os = "windows")]
    {
        match std::process::Command::new("powershell")
            .args([
                "-NoProfile",
                "-ExecutionPolicy",
                "Bypass",
                "-File",
                "stage-frontend.ps1",
            ])
            .status()
        {
            Ok(s) if s.success() => {}
            Ok(s) => panic!("Failed to run `stage-frontend.ps1` (exit: {s})."),
            Err(e) => panic!("Failed to invoke PowerShell for `stage-frontend.ps1` ({e})."),
        }
    }

    println!("cargo:rerun-if-changed=../faces-core");
    println!("cargo:rerun-if-changed=frontend");
    println!("cargo:rerun-if-changed=frontend-dist");
    println!("cargo:rerun-if-changed=stage-frontend.ps1");
    tauri_build::build();
}
