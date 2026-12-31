use crate::{device::command, preferences, theme::Theme, visual::Icon};
use std::{
    env, io,
    path::{Path, PathBuf},
};

pub struct Tool {
    pub page: &'static str,
    pub label: &'static str,
    pub summary: &'static str,
    pub icon: Icon,
}

impl Tool {
    pub fn nav_label(&self) -> &'static str {
        match self.page {
            "guides" => "Guides",
            "wireless" => "Wireless",
            "screentest" => "Screen Test",
            "update" => "About",
            _ => self.label,
        }
    }
}

pub fn tool(key: &str) -> &'static Tool {
    TOOLS
        .iter()
        .find(|tool| tool.page == key)
        .expect("known Classic Tools page")
}

pub const TOOLS: &[Tool] = &[
    Tool {
        page: "home",
        label: "Classic Home",
        summary: "Tool search, connection overview and file checksums",
        icon: Icon::Home,
    },
    Tool {
        page: "device",
        label: "Device diagnostics",
        summary: "Hardware, root and Knox information",
        icon: Icon::Phone,
    },
    Tool {
        page: "battery",
        label: "Battery",
        summary: "Health, charge cycles and charging status",
        icon: Icon::Battery,
    },
    Tool {
        page: "imei",
        label: "IMEI Check",
        summary: "Identifiers and device status lookup",
        icon: Icon::Imei,
    },
    Tool {
        page: "guides",
        label: "ROM guides",
        summary: "Find device-specific installation guides",
        icon: Icon::Book,
    },
    Tool {
        page: "flash",
        label: if cfg!(windows) {
            "Sideload"
        } else {
            "Flash and sideload"
        },
        summary: "Send update packages to recovery",
        icon: Icon::Bolt,
    },
    Tool {
        page: "install",
        label: "Advanced APK install",
        summary: "APK batches and split APK sets",
        icon: Icon::Install,
    },
    Tool {
        page: "apps",
        label: "App manager",
        summary: "Debloat, disable and extract packages",
        icon: Icon::Apps,
    },
    Tool {
        page: "power",
        label: "Power",
        summary: "Restart and switch device modes",
        icon: Icon::Power,
    },
    Tool {
        page: "files",
        label: "Classic file browser",
        summary: "Browse folders and transfer files",
        icon: Icon::Folder,
    },
    Tool {
        page: "screen",
        label: "Screen and mirroring",
        summary: "Capture screenshots and open scrcpy",
        icon: Icon::Camera,
    },
    Tool {
        page: "logcat",
        label: "Logcat",
        summary: "View and filter Android logs",
        icon: Icon::Logs,
    },
    Tool {
        page: "wireless",
        label: "Wireless ADB",
        summary: "Manage pairing and Wi-Fi debugging",
        icon: Icon::Wifi,
    },
    Tool {
        page: "terminal",
        label: "Terminal",
        summary: "Run local and device commands interactively",
        icon: Icon::Terminal,
    },
    Tool {
        page: "screentest",
        label: "Screen tests",
        summary: "Inspect pixels and input",
        icon: Icon::ScreenTest,
    },
    Tool {
        page: "settings",
        label: "Classic Settings",
        summary: "Tools, wallpaper, layout and device preferences",
        icon: Icon::Settings,
    },
    Tool {
        page: "update",
        label: "About and connection report",
        summary: "Computer and device information",
        icon: Icon::Info,
    },
];

pub fn executable(folder: Option<&Path>) -> Option<PathBuf> {
    let name = if cfg!(windows) {
        "AuroraToolkitClassic.exe"
    } else {
        "AuroraToolkitClassic"
    };
    env::var_os("AURORA_CLASSIC_TOOLS")
        .filter(|value| !value.is_empty())
        .map(PathBuf::from)
        .or_else(|| Some(folder?.join(name)))
        .filter(|path| path.is_file())
}

pub fn open(
    folder: Option<&Path>,
    page: &str,
    serial: Option<&str>,
    adb: &Path,
    theme: Theme,
    tools: &crate::binaries::Binaries,
) -> io::Result<()> {
    let classic = executable(folder)
        .ok_or_else(|| io::Error::other("Classic Tools is missing from this copy of Toolkit."))?;
    let prefs = preferences::path(folder)
        .ok_or_else(|| io::Error::other("The user settings folder is unavailable."))?;
    let profile = prefs
        .parent()
        .expect("settings path has a parent")
        .join("classic");
    let mut launch = command(classic);
    launch
        .arg("--tool")
        .arg(page)
        .arg("--profile")
        .arg(profile)
        .arg("--adb")
        .arg(adb);
    for index in 1..crate::binaries::COUNT {
        launch
            .arg(format!("--{}", crate::binaries::NAMES[index]))
            .arg(tools.executable(index, folder));
    }
    if let Some(serial) = serial {
        launch.arg("--serial").arg(serial);
    }
    if theme.legacy_palette().is_some() {
        launch.arg("--theme").arg(theme.label());
    }
    launch.spawn()?;
    Ok(())
}
