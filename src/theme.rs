use crate::device::command;
use eframe::egui::{self, Color32, Context, ThemePreference, Visuals};

#[derive(Clone, Copy, Default, Eq, PartialEq)]
pub enum Theme {
    System,
    #[default]
    Aurora,
    Blue,
    Navy,
    Nord,
    Purple,
    Light,
    Dark,
}

impl Theme {
    pub const ALL: [Self; 8] = [
        Self::Aurora,
        Self::Blue,
        Self::Navy,
        Self::Nord,
        Self::Purple,
        Self::System,
        Self::Light,
        Self::Dark,
    ];

    pub fn key(self) -> &'static str {
        match self {
            Self::System => "system",
            Self::Aurora => "aurora",
            Self::Blue => "blue",
            Self::Navy => "navy",
            Self::Nord => "nord",
            Self::Purple => "purple",
            Self::Light => "light",
            Self::Dark => "dark",
        }
    }

    pub fn from_key(key: &str) -> Option<Self> {
        Self::ALL.into_iter().find(|theme| theme.key() == key)
    }

    pub fn label(self) -> &'static str {
        match self {
            Self::System => "Native / system",
            Self::Aurora => "Aurora",
            Self::Blue => "Blue",
            Self::Navy => "Navy",
            Self::Nord => "Nord",
            Self::Purple => "Purple",
            Self::Light => "Light",
            Self::Dark => "Dark",
        }
    }

    pub fn legacy_palette(self) -> Option<LegacyPalette> {
        let value = match self {
            Self::Aurora => [
                0x9BE9D4, 0x111420, 0x151A29, 0x1F2639, 0x283349, 0x30394E, 0x24403F, 0x394562,
            ],
            Self::Blue => [
                0x8CE6E0, 0x0F1218, 0x141820, 0x222736, 0x30394C, 0x323B4C, 0x243E40, 0x394562,
            ],
            Self::Navy => [
                0xB6C0FF, 0x0F1218, 0x141820, 0x222736, 0x30394C, 0x34395C, 0x292D54, 0x394562,
            ],
            Self::Nord => [
                0xA8D5DF, 0x0F1218, 0x141820, 0x222736, 0x30394C, 0x3A465A, 0x313A4A, 0x394562,
            ],
            Self::Purple => [
                0xFF80AB, 0x0D0814, 0x141820, 0x222736, 0x30394C, 0x492846, 0x361D3E, 0x4F3A5E,
            ],
            _ => return None,
        };
        let [accent, background, input, panel, raised, hover, selection, border] = value.map(rgb);
        Some(LegacyPalette {
            accent,
            background,
            input,
            panel,
            raised,
            hover,
            selection,
            border,
        })
    }
}

pub struct LegacyPalette {
    pub accent: Color32,
    pub background: Color32,
    pub input: Color32,
    pub panel: Color32,
    pub raised: Color32,
    pub hover: Color32,
    pub selection: Color32,
    pub border: Color32,
}

fn rgb(value: u32) -> Color32 {
    Color32::from_rgb((value >> 16) as u8, (value >> 8) as u8, value as u8)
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
        (Theme::System, Some(true)) => ThemePreference::Dark,
        (Theme::System, Some(false)) | (Theme::Light, _) => ThemePreference::Light,
        (Theme::System, _) => ThemePreference::System,
        _ => ThemePreference::Dark,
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
        } else if let Some(palette) = choice.legacy_palette() {
            visuals.panel_fill = palette.background;
            visuals.window_fill = palette.panel;
            visuals.extreme_bg_color = palette.input;
            visuals.widgets.inactive.weak_bg_fill = palette.raised;
            visuals.widgets.hovered.weak_bg_fill = palette.hover;
            visuals.widgets.noninteractive.bg_stroke.color = palette.border;
            visuals.widgets.inactive.bg_stroke.color = palette.border;
            visuals.selection.bg_fill = palette.selection;
            visuals.hyperlink_color = palette.accent;
            visuals.widgets.noninteractive.fg_stroke.color = rgb(0xECEFF4);
            visuals.widgets.inactive.fg_stroke.color = rgb(0xECEFF4);
            visuals.error_fg_color = rgb(0xFF979D);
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
