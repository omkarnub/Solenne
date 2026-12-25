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
    println!("cargo:rerun-if-changed=../faces-core");
    tauri_build::build();
}
