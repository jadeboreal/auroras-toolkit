use std::{env, path::Path};

fn main() {
    println!("cargo:rerun-if-env-changed=AURORA_ICON_OBJECT");
    if let Some(object) = env::var_os("AURORA_ICON_OBJECT") {
        let path = Path::new(&object);
        println!("cargo:rerun-if-changed={}", path.display());
        println!("cargo:rustc-link-arg-bins={}", path.display());
    }
}
