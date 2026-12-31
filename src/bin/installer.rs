#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]

use aurora_toolkit_desktop::{
    device::command,
    preferences::Preferences,
    theme::{self, DesktopTheme, Theme},
    visual::{self, Icon},
    VERSION,
};
use eframe::egui::{self, Context, RichText, Ui};
use std::{
    env, fs, io,
    path::{Path, PathBuf},
    sync::mpsc::{self, Receiver, Sender},
    thread,
    time::{Duration, SystemTime, UNIX_EPOCH},
};

const APP_FILE: &str = "AuroraToolkitDesktop.exe";
const CLASSIC: &str = "AuroraToolkitClassic.exe";

#[derive(Clone, Copy, PartialEq)]
enum Edition {
    Full,
    Lite,
    Classic,
    Customized,
}

#[derive(Clone, Copy, Default)]
struct Components {
    classic: bool,
    platform: bool,
    mirror: bool,
    lite: bool,
    desktop: bool,
}

impl Components {
    fn available() -> Self {
        let Ok((_, app)) = env::current_exe().and_then(|path| package_files(&path)) else {
            return Self::default();
        };
        Self {
            desktop: true,
            classic: app.join(CLASSIC).is_file(),
            platform: app.join("platform-tools/adb.exe").is_file(),
            mirror: app.join("scrcpy/scrcpy.exe").is_file(),
            lite: false,
        }
    }

    fn launcher(self) -> &'static str {
        if self.desktop {
            APP_FILE
        } else {
            CLASSIC
        }
    }
}

fn installed_version() -> Option<String> {
    let output = command("reg.exe").args(["query",
        r"HKCU\Software\Microsoft\Windows\CurrentVersion\Uninstall\{F8BF2468-E561-4633-9A77-0125D84EFC71}_is1",
        "/v", "DisplayVersion"]).output().ok()?;
    let value = String::from_utf8_lossy(&output.stdout);
    let version = value.split_once("REG_SZ")?.1.trim();
    Some(format!("v{}", version.trim_start_matches('v')))
}

#[derive(Clone, Copy, Eq, PartialEq)]
enum Stage {
    Preparation,
    Copying,
    Shortcuts,
    Cleanup,
    Finish,
}

impl Stage {
    const ALL: [(Self, &str, Icon); 5] = [
        (Self::Preparation, "Preparation", Icon::Settings),
        (Self::Copying, "Copying files", Icon::Install),
        (Self::Shortcuts, "Setting shortcuts", Icon::Link),
        (Self::Cleanup, "Cleanup", Icon::Spark),
        (Self::Finish, "Finish", Icon::Check),
    ];

    fn progress(self) -> f32 {
        match self {
            Self::Preparation => 0.0,
            Self::Copying => 0.30,
            Self::Shortcuts => 0.72,
            Self::Cleanup => 0.92,
            Self::Finish => 1.0,
        }
    }
}

enum Event {
    Stage(Stage),
    Log(String),
    LogSaved(PathBuf),
    Completed(Result<PathBuf, String>),
}

struct Installer {
    edition: Edition,
    available: Components,
    custom: Components,
    detected: Option<String>,
    brand: egui::TextureHandle,
    stage: Stage,
    portable: bool,
    destination: String,
    shortcut: bool,
    customize: bool,
    save_log: bool,
    show_details: bool,
    details: String,
    log_saved: Option<PathBuf>,
    preferences: Preferences,
    running: bool,
    retry: bool,
    installed: Option<PathBuf>,
    error: Option<String>,
    tx: Sender<Event>,
    rx: Receiver<Event>,
}

impl Installer {
    fn new(ctx: &Context) -> Self {
        theme::apply(ctx, Theme::Aurora, &DesktopTheme::default());
        let (tx, rx) = mpsc::channel();
        let available = Components::available();
        Self {
            edition: Edition::Full,
            available,
            custom: available,
            detected: installed_version(),
            brand: visual::brand_texture(ctx),
            stage: Stage::Preparation,
            portable: false,
            destination: default_destination(false),
            shortcut: false,
            customize: true,
            save_log: false,
            show_details: false,
            details: String::new(),
            log_saved: None,
            preferences: Preferences::default(),
            running: false,
            retry: false,
            installed: None,
            error: None,
            tx,
            rx,
        }
    }

    fn components(&self) -> Components {
        match self.edition {
            Edition::Full => self.available,
            Edition::Lite => Components {
                lite: true,
                classic: false,
                ..self.available
            },
            Edition::Classic => Components {
                classic: true,
                ..Components::default()
            },
            Edition::Customized => self.custom,
        }
    }

    fn begin(&mut self, ctx: &Context) {
        let components = self.components();
        if !components.desktop && !components.classic {
            self.error = Some("Select a Toolkit app or extract the complete setup ZIP.".into());
            return;
        }
        let dest = PathBuf::from(self.destination.trim());
        if !dest.is_absolute() || dest.parent().is_none() {
            self.error = Some("Choose an absolute path to a folder inside a drive.".into());
            return;
        }
        if dest.is_file() {
            self.error = Some("This destination is a file. Choose a folder.".into());
            return;
        }
        if self.portable && dest.join("unins000.exe").exists() {
            self.error = Some("Choose a different folder for the portable copy.".into());
            return;
        }
        if !self.portable && dest.join("toolkit-portable").exists() {
            self.error = Some("Choose a different folder for the installed copy.".into());
            return;
        }
        self.running = true;
        self.error = None;
        self.log_saved = None;
        self.details.clear();
        let portable = self.portable;
        let shortcut = self.shortcut;
        let save_log = self.save_log;
        let tx = self.tx.clone();
        let ctx = ctx.clone();
        thread::spawn(move || {
            let progress = |stage| {
                let _ = tx.send(Event::Stage(stage));
                ctx.request_repaint();
            };
            let result = install(
                &dest,
                portable,
                shortcut,
                save_log,
                components,
                progress,
                |event| {
                    let _ = tx.send(event);
                    ctx.request_repaint();
                },
            )
            .map(|()| dest)
            .map_err(|error| error.to_string());
            let _ = tx.send(Event::Completed(result));
            ctx.request_repaint();
        });
    }

    fn preparation(&mut self, ui: &mut Ui) {
        ui.heading(RichText::new("Set up Aurora Toolkit").size(29.).strong());
        ui.label("Choose where Toolkit will run and how you want to open it.");
        ui.add_space(11.);
        let previous = self.portable;
        ui.horizontal_wrapped(|ui| {
            ui.selectable_value(&mut self.portable, false, "Install on this PC");
            ui.selectable_value(&mut self.portable, true, "Portable copy");
        });
        if previous != self.portable && self.destination == default_destination(previous) {
            self.destination = default_destination(self.portable);
        }
        ui.add_space(6.);
        ui.strong("Edition");
        ui.horizontal_wrapped(|ui| {
            ui.selectable_value(&mut self.edition, Edition::Full, "Full");
            ui.selectable_value(&mut self.edition, Edition::Lite, "Lite");
            ui.add_enabled_ui(self.available.classic, |ui| {
                ui.selectable_value(&mut self.edition, Edition::Classic, "Classic");
            })
            .response
            .on_disabled_hover_text("Classic requires the Windows x64 bundle.");
            ui.selectable_value(&mut self.edition, Edition::Customized, "Customized");
        });
        match self.edition {
            Edition::Full => {
                ui.label("Desktop and all tools included in this package.");
            }
            Edition::Lite => {
                ui.label("Desktop without Classic, interface blur or animations.");
            }
            Edition::Classic => {
                ui.label("Only the original Toolkit app.");
            }
            Edition::Customized => {
                ui.horizontal_wrapped(|ui| {
                    ui.checkbox(&mut self.custom.desktop, "Desktop");
                    ui.add_enabled(
                        self.available.classic,
                        egui::Checkbox::new(&mut self.custom.classic, "Classic"),
                    );
                    ui.add_enabled(
                        self.available.platform,
                        egui::Checkbox::new(&mut self.custom.platform, "ADB and Fastboot"),
                    );
                    ui.add_enabled(
                        self.available.mirror,
                        egui::Checkbox::new(&mut self.custom.mirror, "scrcpy"),
                    );
                    ui.add_enabled(
                        self.custom.desktop,
                        egui::Checkbox::new(&mut self.custom.lite, "Disable visual effects"),
                    );
                });
            }
        }
        ui.add_space(6.);
        ui.strong("Destination folder");
        ui.add(egui::TextEdit::singleline(&mut self.destination).desired_width(f32::INFINITY));
        ui.add_enabled(
            !self.portable,
            egui::Checkbox::new(&mut self.shortcut, "Add a desktop shortcut"),
        );
        ui.add_enabled(
            self.components().desktop,
            egui::Checkbox::new(
                &mut self.customize,
                "Personalize Toolkit after installation",
            ),
        );
        ui.checkbox(&mut self.save_log, "Save an installation log in Documents");
        ui.add_space(8.);
        let label = if self.retry {
            "Retry setup"
        } else if self.portable {
            "Create portable copy"
        } else {
            "Install Toolkit"
        };
        if visual::action(ui, label, true).clicked() {
            self.begin(&ui.ctx().clone());
        }
    }

    fn finish(&mut self, ui: &mut Ui, dest: PathBuf) {
        visual::icon(ui, Icon::Check, 46., ui.visuals().hyperlink_color);
        ui.heading(
            RichText::new(if self.portable {
                "Your portable copy is ready"
            } else {
                "Toolkit is installed"
            })
            .size(28.)
            .strong(),
        );
        ui.label(dest.display().to_string());
        if self.customize && self.components().desktop {
            ui.add_space(10.);
            ui.strong("Personalize Toolkit");
            ui.allocate_ui_with_layout(
                egui::vec2(220., 38.),
                egui::Layout::top_down(egui::Align::Center),
                |ui| {
                    visual::dropdown(
                        ui,
                        "initial-theme",
                        self.preferences.theme.label(),
                        200.,
                        None,
                        false,
                        |ui| {
                            for choice in Theme::ALL {
                                ui.selectable_value(
                                    &mut self.preferences.theme,
                                    choice,
                                    choice.label(),
                                );
                            }
                        },
                    );
                },
            );
            ui.checkbox(&mut self.preferences.large_text, "Larger interface text");
        }
        ui.add_space(10.);
        ui.horizontal_wrapped(|ui| {
            ui.add_space(((ui.available_width() - 238.) / 2.).max(0.));
            let open = visual::action(ui, "Open Toolkit", true).clicked();
            let quit = visual::action(ui, "Quit installer", false).clicked();
            if open || quit {
                let result = (|| -> io::Result<()> {
                    if self.customize && self.components().desktop {
                        self.preferences.save(Some(&dest))?;
                    }
                    if open {
                        command(dest.join(self.components().launcher()))
                            .current_dir(&dest)
                            .spawn()?;
                    }
                    Ok(())
                })();
                match result {
                    Ok(()) => ui.ctx().send_viewport_cmd(egui::ViewportCommand::Close),
                    Err(error) => self.error = Some(error.to_string()),
                }
            }
        });
    }
}

impl eframe::App for Installer {
    fn update(&mut self, ctx: &Context, _: &mut eframe::Frame) {
        while let Ok(event) = self.rx.try_recv() {
            match event {
                Event::Stage(stage) => self.stage = stage,
                Event::Log(log) => self.details = log,
                Event::LogSaved(path) => self.log_saved = Some(path),
                Event::Completed(result) => {
                    self.running = false;
                    match result {
                        Ok(dest) => {
                            self.detected = installed_version();
                            self.preferences = Preferences::load(Some(&dest));
                            self.installed = Some(dest);
                            self.stage = Stage::Finish;
                        }
                        Err(error) => {
                            self.error = Some(error);
                            self.stage = Stage::Preparation;
                            self.retry = true;
                        }
                    }
                }
            }
        }
        if self.running && ctx.input(|i| i.viewport().close_requested()) {
            ctx.send_viewport_cmd(egui::ViewportCommand::CancelClose);
        }
        let percentage = format!("{:.0}%", self.stage.progress() * 100.);
        let title = format!("Aurora Toolkit Installer · {percentage}");
        ctx.send_viewport_cmd(egui::ViewportCommand::Title(title));
        egui::SidePanel::left("steps")
            .exact_width(204.)
            .show(ctx, |ui| {
                ui.add_space(10.);
                ui.horizontal(|ui| {
                    ui.image((self.brand.id(), egui::vec2(36., 36.)));
                    ui.label(RichText::new("Aurora Setup").size(18.).strong())
                        .on_hover_text(VERSION);
                });
                ui.add_space(22.);
                for (index, (step, title, icon)) in Stage::ALL.iter().enumerate() {
                    let active = self.stage == *step;
                    let complete = self.stage.progress() > step.progress();
                    let marker = if complete { Icon::Check } else { *icon };
                    let color = if active || complete {
                        ui.visuals().hyperlink_color
                    } else {
                        ui.visuals().weak_text_color()
                    };
                    let frame = egui::Frame::new()
                        .fill(if active {
                            ui.visuals().selection.bg_fill
                        } else {
                            egui::Color32::TRANSPARENT
                        })
                        .inner_margin(8)
                        .corner_radius(8);
                    frame.show(ui, |ui| {
                        ui.set_min_width(ui.available_width());
                        ui.horizontal(|ui| {
                            visual::icon(ui, marker, 16., color);
                            ui.label(RichText::new(format!("{}. {title}", index + 1)).color(color));
                        });
                    });
                }
                ui.with_layout(egui::Layout::bottom_up(egui::Align::Min), |ui| {
                    ui.add_space(10.);
                    if let Some(version) = &self.detected {
                        ui.small(format!("Installed Toolkit {version}"));
                    }
                    ui.small(format!("Installer {VERSION}"));
                });
            });
        egui::TopBottomPanel::bottom("progress").show(ctx, |ui| {
            ui.horizontal(|ui| {
                if visual::button(
                    ui,
                    Icon::Tools,
                    if self.show_details {
                        "Hide details"
                    } else {
                        "Details"
                    },
                )
                .clicked()
                {
                    self.show_details = !self.show_details;
                }
                if let Some(path) = &self.log_saved {
                    ui.label(format!("Log saved to {}", path.display()));
                }
            });
            if self.show_details {
                egui::ScrollArea::vertical()
                    .id_salt("installer-details")
                    .max_height(100.)
                    .stick_to_bottom(true)
                    .show(ui, |ui| {
                        if self.details.is_empty() {
                            ui.label("Installation activity will appear here.");
                        } else {
                            ui.add(
                                egui::Label::new(RichText::new(&self.details).monospace())
                                    .selectable(true),
                            );
                        }
                    });
            }
            ui.add(
                egui::ProgressBar::new(self.stage.progress())
                    .text(&percentage)
                    .animate(self.running),
            );
        });
        egui::CentralPanel::default().show(ctx, |ui| {
            ui.add_space(24.);
            egui::ScrollArea::vertical()
                .id_salt("installer-content")
                .show(ui, |ui| {
                    visual::surface(ui).show(ui, |ui| {
                        ui.set_min_width(ui.available_width());
                        if self.running {
                            ui.heading("Installing Toolkit");
                            ui.label(
                                Stage::ALL
                                    .iter()
                                    .find(|(step, _, _)| *step == self.stage)
                                    .map(|(_, label, _)| *label)
                                    .unwrap_or("Working"),
                            );
                            ui.spinner();
                        } else if let Some(dest) = self.installed.clone() {
                            ui.vertical_centered(|ui| self.finish(ui, dest));
                        } else {
                            self.preparation(ui);
                        }
                        if let Some(error) = &self.error {
                            ui.colored_label(ui.visuals().error_fg_color, error);
                        }
                    })
                });
        });
    }
}

fn default_destination(portable: bool) -> String {
    let key = if portable {
        "USERPROFILE"
    } else {
        "LOCALAPPDATA"
    };
    let Some(base) = env::var_os(key).map(PathBuf::from) else {
        return String::new();
    };
    base.join(if portable {
        "Aurora Toolkit Portable"
    } else {
        "Programs/Aurora Toolkit Desktop"
    })
    .to_string_lossy()
    .into_owned()
}

fn install(
    dest: &Path,
    portable: bool,
    shortcut: bool,
    save_log: bool,
    components: Components,
    progress: impl Fn(Stage),
    event: impl Fn(Event),
) -> io::Result<()> {
    if !cfg!(windows) {
        return Err(io::Error::other("This installer package is for Windows."));
    }
    let stamp = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_nanos();
    let scratch = env::temp_dir().join(format!("aurora-setup-{}-{stamp}", std::process::id()));
    fs::create_dir(&scratch)?;
    let log = scratch.join("setup.log");
    let result = (|| {
        let installer = env::current_exe()?;
        let (engine, payload) = package_files(&installer)?;
        let source = payload.canonicalize()?;
        if dest
            .ancestors()
            .find_map(|path| path.canonicalize().ok())
            .is_some_and(|path| path.starts_with(&source))
        {
            return Err(io::Error::other(
                "Choose a destination outside the setup payload folder.",
            ));
        }
        check_for_running_tools(dest, &payload)?;
        let upgrading =
            dest.join("toolkit-portable").is_file() || dest.join("unins000.exe").is_file();
        for (selected, name) in [
            (components.desktop, APP_FILE),
            (components.classic, CLASSIC),
            (components.platform, "platform-tools/adb.exe"),
            (components.mirror, "scrcpy/scrcpy.exe"),
        ] {
            if selected && !payload.join(name).is_file() {
                return Err(io::Error::other(format!(
                    "Missing {name}. Extract the full setup ZIP again."
                )));
            }
        }
        let mut child = command(&engine)
            .arg(format!("/DESKTOP={}", components.desktop as u8))
            .arg(format!("/CLASSIC={}", components.classic as u8))
            .arg(format!("/PLATFORM={}", components.platform as u8))
            .arg(format!("/MIRROR={}", components.mirror as u8))
            .arg(format!(
                "/LITE={}",
                (components.desktop && components.lite) as u8
            ))
            .args([
                "/SP-",
                "/VERYSILENT",
                "/SUPPRESSMSGBOXES",
                "/NORESTART",
                "/NOCANCEL",
                if portable {
                    "/MODE=PORTABLE"
                } else {
                    "/MODE=INSTALL"
                },
                if !portable && shortcut {
                    "/TASKS=desktopicon"
                } else {
                    "/MERGETASKS=!desktopicon"
                },
            ])
            .arg(argument("/DIR=", dest))
            .arg(argument("/LOG=", &log))
            .spawn()?;
        let mut current = Stage::Preparation;
        let mut last_log = String::new();
        let status = loop {
            if let Ok(bytes) = fs::read(&log) {
                let output = String::from_utf8_lossy(&bytes);
                let stage = if output.contains("Aurora phase cleanup") {
                    Stage::Cleanup
                } else if output.contains("Aurora phase links") {
                    Stage::Shortcuts
                } else if output.contains("Aurora phase copying") {
                    Stage::Copying
                } else {
                    Stage::Preparation
                };
                if stage != current {
                    current = stage;
                    progress(stage);
                }
                let start = output.len().saturating_sub(16_000);
                let detail = output.get(start..).unwrap_or(&output);
                if detail != last_log {
                    last_log = detail.to_owned();
                    event(Event::Log(last_log.clone()));
                }
            }
            if let Some(status) = child.try_wait()? {
                break status;
            }
            thread::sleep(Duration::from_millis(65));
        };
        let output = fs::read_to_string(&log).unwrap_or_default();
        if !output.is_empty() {
            event(Event::Log(output.clone()));
        }
        if !status.success() {
            if output.contains("Some applications could not be shut down.")
                || output.contains("Setup was unable to automatically close all applications")
            {
                let names: Vec<_> = output
                    .lines()
                    .filter_map(|line| {
                        line.split_once(
                            "RestartManager found an application using one of our files: ",
                        )
                    })
                    .map(|(_, name)| name.trim())
                    .collect();
                let names = if names.is_empty() {
                    "any running Toolkit apps".into()
                } else {
                    names.join(", ")
                };
                return Err(io::Error::other(format!(
                    "Close {names}, then select Retry setup."
                )));
            }
            return Err(io::Error::other(format!(
                "Windows setup exited with {status}. Details: {}",
                log.display()
            )));
        }
        if !dest.join(components.launcher()).is_file() {
            return Err(io::Error::other(
                "Setup did not create the Toolkit executable.",
            ));
        }
        progress(Stage::Cleanup);
        if upgrading {
            for (keep, name) in [
                (components.desktop, APP_FILE),
                (components.classic, CLASSIC),
                (components.desktop && components.lite, "toolkit-lite"),
            ] {
                if !keep && dest.join(name).is_file() {
                    fs::remove_file(dest.join(name))?;
                }
            }
            // Remove only bundled filenames, preserving extra files in tool directories.
            for (keep, folder) in [
                (components.platform, "platform-tools"),
                (components.mirror, "scrcpy"),
            ] {
                let target = dest.join(folder);
                if keep || !payload.join(folder).is_dir() || !target.is_dir() || target.is_symlink()
                {
                    continue;
                }
                for entry in fs::read_dir(payload.join(folder))? {
                    let entry = entry?;
                    let path = target.join(entry.file_name());
                    if entry.file_type()?.is_file() && path.is_file() {
                        fs::remove_file(path)?;
                    }
                }
                let _ = fs::remove_dir(target);
            }
        }
        Ok(())
    })();
    if let Err(error) = &result {
        if !log.exists() {
            event(Event::Log(error.to_string()));
        }
    }
    if save_log {
        let saved = (|| -> io::Result<PathBuf> {
            let documents = documents_folder()?;
            let output = documents.join(format!("Aurora-Toolkit-Install-{stamp}.log"));
            let mut file = fs::OpenOptions::new()
                .write(true)
                .create_new(true)
                .open(&output)?;
            use std::io::Write;
            if let Ok(contents) = fs::read(&log) {
                file.write_all(&contents)?;
            }
            if let Err(error) = &result {
                writeln!(file, "\nInstaller: {error}")?;
            }
            Ok(output)
        })();
        match saved {
            Ok(path) => event(Event::LogSaved(path)),
            Err(error) => {
                let mut details = fs::read_to_string(&log).unwrap_or_default();
                details.push_str(&format!("\nCould not save the Documents log: {error}"));
                event(Event::Log(details));
            }
        }
    }
    if result.is_ok() {
        let _ = fs::remove_file(log);
    }
    let _ = fs::remove_dir(scratch);
    result
}

fn package_files(installer: &Path) -> io::Result<(PathBuf, PathBuf)> {
    let resources = installer.with_file_name("resources");
    let engine = resources.join("setup-engine.exe");
    let payload = resources.join("app");
    if !engine.is_file() || !payload.join(APP_FILE).is_file() {
        return Err(io::Error::new(io::ErrorKind::NotFound,
            "Setup files are missing. Extract the entire ZIP and keep the resources folder beside AuroraToolkitInstaller.exe."));
    }
    Ok((engine, payload))
}

fn check_for_running_tools(dest: &Path, payload: &Path) -> io::Result<()> {
    for (relative, name) in [
        (APP_FILE, "Aurora Toolkit"),
        ("AuroraToolkitClassic.exe", "Classic Tools"),
        ("scrcpy/scrcpy.exe", "scrcpy"),
        ("platform-tools/fastboot.exe", "Fastboot"),
        ("platform-tools/adb.exe", "the bundled ADB server"),
        ("scrcpy/adb.exe", "the bundled ADB server"),
    ] {
        if !payload.join(relative).is_file() {
            continue;
        }
        if let Err(error) = fs::OpenOptions::new().write(true).open(dest.join(relative)) {
            // Win32 sharing violation, lock violation, or a mapped executable.
            if matches!(error.raw_os_error(), Some(32 | 33 | 1224)) {
                let action = if name == "the bundled ADB server" {
                    format!(
                        "Stop the bundled ADB server with \"{}\" kill-server",
                        dest.join(relative).display()
                    )
                } else {
                    format!("Close {name}")
                };
                return Err(io::Error::other(format!(
                    "{action}, then select Retry setup."
                )));
            }
        }
    }
    Ok(())
}

#[cfg(windows)]
fn documents_folder() -> io::Result<PathBuf> {
    use std::os::windows::ffi::OsStringExt;
    #[repr(C)]
    struct Guid(u32, u16, u16, [u8; 8]);
    #[link(name = "shell32")]
    unsafe extern "system" {
        fn SHGetKnownFolderPath(
            id: *const Guid,
            flags: u32,
            token: usize,
            path: *mut *mut u16,
        ) -> i32;
    }
    #[link(name = "ole32")]
    unsafe extern "system" {
        fn CoTaskMemFree(memory: *mut std::ffi::c_void);
    }
    let id = Guid(
        0xFDD39AD0,
        0x238F,
        0x46AF,
        [0xAD, 0xB4, 0x6C, 0x85, 0x48, 0x03, 0x69, 0xC7],
    );
    let mut path = std::ptr::null_mut();
    let status = unsafe { SHGetKnownFolderPath(&id, 0, 0, &mut path) };
    if status < 0 || path.is_null() {
        return Err(io::Error::other(
            "Windows did not return a Documents folder",
        ));
    }
    let mut size = 0;
    unsafe {
        while *path.add(size) != 0 {
            size += 1;
        }
        let folder = std::ffi::OsString::from_wide(std::slice::from_raw_parts(path, size));
        CoTaskMemFree(path.cast());
        Ok(PathBuf::from(folder))
    }
}

#[cfg(not(windows))]
fn documents_folder() -> io::Result<PathBuf> {
    Err(io::Error::other(
        "The installer log is available on Windows",
    ))
}

fn argument(key: &str, path: &Path) -> std::ffi::OsString {
    let mut value = std::ffi::OsString::from(key);
    value.push(path);
    value
}

fn main() -> eframe::Result {
    let options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_inner_size([880., 680.])
            .with_min_inner_size([750., 505.])
            .with_icon(visual::brand()),
        ..Default::default()
    };
    eframe::run_native(
        "Aurora Toolkit Installer",
        options,
        Box::new(|setup| Ok(Box::new(Installer::new(&setup.egui_ctx)))),
    )
}

#[cfg(all(test, windows))]
mod tests {
    use super::*;
    use std::os::windows::fs::OpenOptionsExt;

    #[test]
    fn classic_file_lock_blocks_setup_until_released() -> io::Result<()> {
        let root = env::temp_dir().join(format!("aurora-lock-test-{}", std::process::id()));
        fs::create_dir(&root)?;
        let result = (|| {
            let dest = root.join("installed");
            let payload = root.join("resources/app");
            fs::create_dir_all(&payload)?;
            fs::create_dir(&dest)?;
            let classic = "AuroraToolkitClassic.exe";
            fs::write(payload.join(classic), b"update")?;
            let installed = dest.join(classic);
            fs::write(&installed, b"existing")?;
            let lock = fs::OpenOptions::new()
                .read(true)
                .share_mode(0)
                .open(&installed)?;
            let error = check_for_running_tools(&dest, &payload).unwrap_err();
            assert_eq!(
                error.to_string(),
                "Close Classic Tools, then select Retry setup."
            );
            drop(lock);
            check_for_running_tools(&dest, &payload)?;
            assert_eq!(fs::read(installed)?, b"existing");
            Ok(())
        })();
        fs::remove_file(root.join("installed/AuroraToolkitClassic.exe"))?;
        fs::remove_file(root.join("resources/app/AuroraToolkitClassic.exe"))?;
        fs::remove_dir(root.join("installed"))?;
        fs::remove_dir(root.join("resources/app"))?;
        fs::remove_dir(root.join("resources"))?;
        fs::remove_dir(root)?;
        result
    }
}
