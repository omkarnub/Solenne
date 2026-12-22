fn main() {
    // Auto-sync generated PC/Android Faces assets from faces-core/ (single source of truth).
    let status = std::process::Command::new("node")
        .arg("../scripts/sync-faces.mjs")
        .status();
    if let Ok(s) = status {
        if !s.success() {
            panic!("Failed to run `node scripts/sync-faces.mjs` from faces-core/.");
        }
    }
    println!("cargo:rerun-if-changed=../faces-core");
    tauri_build::build();
}
