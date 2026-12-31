use std::{env, path::Path};

fn main() {
    println!("cargo:rerun-if-env-changed=AURORA_ICON_OBJECT");
    println!("cargo:rerun-if-env-changed=AURORA_INSTALL_ENGINE");
    if let Some(object) = env::var_os("AURORA_ICON_OBJECT") {
        let path = Path::new(&object);
        println!("cargo:rerun-if-changed={}", path.display());
        println!("cargo:rustc-link-arg-bins={}", path.display());
    }
    if let Some(engine) = env::var_os("AURORA_INSTALL_ENGINE") {
        println!("cargo:rerun-if-changed={}", Path::new(&engine).display());
    }
}
