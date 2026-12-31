pub mod binaries;
pub mod classic;
pub mod device;
pub mod preferences;
pub mod theme;
pub mod visual;

pub const VERSION: &str = concat!(
    "v",
    env!("CARGO_PKG_VERSION_MAJOR"),
    ".",
    env!("CARGO_PKG_VERSION_MINOR"),
    "-",
    env!("CARGO_PKG_VERSION_PRE")
);
