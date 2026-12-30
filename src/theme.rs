use crate::device::command;
use eframe::egui::{self, Color32, Context, ThemePreference, Visuals};

#[derive(Clone, Copy, Eq, PartialEq)]
pub enum Theme {
    System,
    Aurora,
    Light,
    Dark,
}

impl Theme {
    pub fn label(self) -> &'static str {
        match self {
            Self::System => "Native / system",
            Self::Aurora => "Aurora",
            Self::Light => "Light",
            Self::Dark => "Dark",
        }
    }
}

#[derive(Clone)]
pub struct DesktopTheme {
    pub name: String,
    pub accent: Color32,
    pub dark: Option<bool>,
    compact: bool,
}

impl Default for DesktopTheme {
    fn default() -> Self {
        Self {
            name: if cfg!(windows) {
                "Windows".into()
            } else {
                "Linux desktop".into()
            },
            accent: Color32::from_rgb(64, 140, 215),
            dark: None,
            compact: false,
        }
    }
}

impl DesktopTheme {
    pub fn detect() -> Self {
        if cfg!(windows) {
            let key = r"HKCU\Software\Microsoft\Windows\CurrentVersion\Explorer\Accent";
            let accent = read("reg", &["query", key, "/v", "AccentColorMenu"])
                .and_then(|text| {
                    u32::from_str_radix(
                        text.split_whitespace().last()?.trim_start_matches("0x"),
                        16,
                    )
                    .ok()
                })
                .map(|abgr| Color32::from_rgb(abgr as u8, (abgr >> 8) as u8, (abgr >> 16) as u8));
            return Self {
                accent: accent.unwrap_or(Self::default().accent),
                ..Self::default()
            };
        }

        let name = std::env::var("XDG_CURRENT_DESKTOP").unwrap_or_else(|_| "Linux desktop".into());
        let desktop = name.to_lowercase();
        let kde = desktop.contains("kde") || desktop.contains("plasma");
        let accent = if kde {
            ["kreadconfig6", "kreadconfig5"]
                .into_iter()
                .find_map(|app| {
                    read(
                        app,
                        &[
                            "--file",
                            "kdeglobals",
                            "--group",
                            "Colors:Selection",
                            "--key",
                            "BackgroundNormal",
                        ],
                    )
                })
                .and_then(|value| {
                    let mut parts = value.trim().split(',').map(str::parse::<u8>);
                    Some(Color32::from_rgb(
                        parts.next()?.ok()?,
                        parts.next()?.ok()?,
                        parts.next()?.ok()?,
                    ))
                })
        } else {
            read(
                "gsettings",
                &["get", "org.gnome.desktop.interface", "accent-color"],
            )
            .and_then(|value| match value.trim().trim_matches('\'') {
                "blue" => Some(Color32::from_rgb(53, 132, 228)),
                "teal" => Some(Color32::from_rgb(33, 144, 164)),
                "green" => Some(Color32::from_rgb(46, 145, 77)),
                "yellow" => Some(Color32::from_rgb(176, 126, 23)),
                "orange" => Some(Color32::from_rgb(190, 95, 32)),
                "red" => Some(Color32::from_rgb(209, 56, 67)),
                "pink" => Some(Color32::from_rgb(195, 69, 115)),
                "purple" => Some(Color32::from_rgb(139, 85, 187)),
                "slate" => Some(Color32::from_rgb(95, 111, 130)),
                _ => None,
            })
        };
        let preference = if kde {
            None
        } else {
            read(
                "gsettings",
                &["get", "org.gnome.desktop.interface", "color-scheme"],
            )
        };
        let dark = preference
            .as_deref()
            .and_then(|value| match value.trim().trim_matches('\'') {
                "prefer-dark" => Some(true),
                "prefer-light" => Some(false),
                _ => None,
            });
        Self {
            name,
            accent: accent.unwrap_or(Self::default().accent),
            dark,
            compact: kde,
        }
    }
}

fn read(app: &str, args: &[&str]) -> Option<String> {
    let result = command(app).args(args).output().ok()?;
    result
        .status
        .success()
        .then(|| String::from_utf8_lossy(&result.stdout).into_owned())
}

pub fn apply(ctx: &Context, choice: Theme, desktop: &DesktopTheme) {
    let preference = match (choice, desktop.dark) {
        (Theme::System, Some(true)) | (Theme::Aurora | Theme::Dark, _) => ThemePreference::Dark,
        (Theme::System, Some(false)) | (Theme::Light, _) => ThemePreference::Light,
        (Theme::System, _) => ThemePreference::System,
    };
    ctx.set_theme(preference);
    for (theme, mut visuals) in [
        (egui::Theme::Dark, Visuals::dark()),
        (egui::Theme::Light, Visuals::light()),
    ] {
        if choice == Theme::System {
            visuals.selection.bg_fill = desktop
                .accent
                .gamma_multiply(if theme == egui::Theme::Dark { 0.5 } else { 0.9 });
            visuals.selection.stroke.color = Color32::WHITE;
            visuals.hyperlink_color = if theme == egui::Theme::Dark {
                desktop.accent.lerp_to_gamma(Color32::WHITE, 0.35)
            } else {
                desktop.accent.gamma_multiply(0.7)
            };
        } else if choice == Theme::Aurora {
            visuals.panel_fill = Color32::from_rgb(17, 26, 38);
            visuals.window_fill = Color32::from_rgb(24, 38, 52);
            visuals.extreme_bg_color = Color32::from_rgb(11, 20, 31);
            visuals.widgets.inactive.weak_bg_fill = Color32::from_rgb(30, 49, 65);
            visuals.widgets.hovered.weak_bg_fill = Color32::from_rgb(36, 66, 77);
            visuals.selection.bg_fill = Color32::from_rgb(26, 91, 83);
            visuals.hyperlink_color = Color32::from_rgb(132, 227, 190);
        }
        ctx.set_visuals_of(theme, visuals);
    }
    ctx.style_mut(|style| {
        style.spacing.item_spacing = if choice == Theme::System && desktop.compact {
            egui::vec2(8.0, 6.0)
        } else {
            egui::vec2(10.0, 9.0)
        };
    });
}
