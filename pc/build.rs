fn main() {
    // Fail the build if generated PC/Android Faces assets drift from faces-core/.
    let status = std::process::Command::new("node")
        .arg("../scripts/sync-faces.mjs")
        .arg("--check")
        .status();
    if let Ok(s) = status {
        if !s.success() {
            panic!("faces-core drift detected! Run `node scripts/sync-faces.mjs` before building.");
        }
    }
    println!("cargo:rerun-if-changed=../faces-core");
    tauri_build::build();
}
