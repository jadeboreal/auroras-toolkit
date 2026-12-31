use crate::theme::Theme;
use std::{
    env, fs, io,
    path::{Path, PathBuf},
};

pub const PORTABLE_MARKER: &str = "toolkit-portable";
const DEFAULT_WALLPAPER_DIM: u8 = 15;

#[derive(Clone, Copy)]
pub struct Preferences {
    pub theme: Theme,
    pub large_text: bool,
    pub wallpaper_dim: u8,
    pub roundness: u8,
    pub card_opacity: u8,
    pub interface_blur: u8,
    pub sidebar_right: bool,
    pub show_descriptions: bool,
    pub animations: bool,
    pub monospace: bool,
}

impl Default for Preferences {
    fn default() -> Self {
        Self {
            theme: Theme::default(),
            large_text: false,
            wallpaper_dim: DEFAULT_WALLPAPER_DIM,
            roundness: 12,
            card_opacity: 78,
            interface_blur: 60,
            sidebar_right: false,
            show_descriptions: true,
            animations: true,
            monospace: false,
        }
    }
}

pub fn path(install: Option<&Path>) -> Option<PathBuf> {
    if let Some(folder) = install.filter(|folder| folder.join(PORTABLE_MARKER).is_file()) {
        return Some(folder.join("appearance.conf"));
    }
    let root = if cfg!(windows) {
        env::var_os("LOCALAPPDATA").map(PathBuf::from)
    } else {
        env::var_os("XDG_CONFIG_HOME")
            .map(PathBuf::from)
            .or_else(|| env::var_os("HOME").map(|home| PathBuf::from(home).join(".config")))
    };
    root.map(|folder| {
        folder
            .join("Aurora Toolkit Desktop")
            .join("appearance.conf")
    })
}

impl Preferences {
    pub fn load(install: Option<&Path>) -> Self {
        let mut app = Self::default();
        if let Some(text) = path(install).and_then(|path| fs::read_to_string(path).ok()) {
            for line in text.lines() {
                match line.split_once('=') {
                    Some(("theme", value)) => {
                        app.theme = Theme::from_key(value).unwrap_or_default()
                    }
                    Some(("large_text", value)) => app.large_text = value == "true",
                    Some(("wallpaper_dim", value)) => {
                        app.wallpaper_dim = value
                            .parse::<u8>()
                            .unwrap_or(DEFAULT_WALLPAPER_DIM)
                            .min(100)
                    }
                    Some(("roundness", value)) => {
                        app.roundness = value.parse::<u8>().unwrap_or(12).min(32)
                    }
                    Some(("card_opacity", value)) => {
                        app.card_opacity = value.parse::<u8>().unwrap_or(78).clamp(20, 100)
                    }
                    Some(("interface_blur", value)) => {
                        app.interface_blur = value.parse::<u8>().unwrap_or(60).min(100)
                    }
                    Some(("sidebar_right", value)) => app.sidebar_right = value == "true",
                    Some(("show_descriptions", value)) => app.show_descriptions = value != "false",
                    Some(("animations", value)) => app.animations = value != "false",
                    Some(("monospace", value)) => app.monospace = value == "true",
                    _ => {}
                }
            }
        }
        app
    }

    pub fn save(self, install: Option<&Path>) -> io::Result<()> {
        let path = path(install)
            .ok_or_else(|| io::Error::other("The user settings folder is unavailable"))?;
        fs::create_dir_all(path.parent().expect("settings path has a parent"))?;
        fs::write(
            path,
            format!(
                "theme={}\nlarge_text={}\nwallpaper_dim={}\nroundness={}\ncard_opacity={}\ninterface_blur={}\nsidebar_right={}\nshow_descriptions={}\nanimations={}\nmonospace={}\n",
                self.theme.key(),
                self.large_text, self.wallpaper_dim, self.roundness, self.card_opacity, self.interface_blur,
                self.sidebar_right, self.show_descriptions, self.animations, self.monospace
            ),
        )
    }

    pub fn apply(self, ctx: &eframe::egui::Context) {
        use eframe::egui::{Color32, FontFamily};
        for mode in [eframe::egui::Theme::Dark, eframe::egui::Theme::Light] {
            ctx.style_mut_of(mode, |style| {
                style.animation_time = if self.animations { 0.12 } else { 0.0 };
                for (role, font) in &mut style.text_styles {
                    if *role != eframe::egui::TextStyle::Monospace {
                        font.family = if self.monospace {
                            FontFamily::Monospace
                        } else {
                            FontFamily::Proportional
                        };
                    }
                }
                let fill = style.visuals.window_fill;
                style.visuals.window_fill = Color32::from_rgba_unmultiplied(
                    fill.r(),
                    fill.g(),
                    fill.b(),
                    (f32::from(self.card_opacity) * 2.55).round() as u8,
                );
                style.visuals.window_corner_radius = self.roundness.into();
            });
        }
        ctx.set_zoom_factor(if self.large_text { 1.12 } else { 1.0 });
    }
}
