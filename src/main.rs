#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]

mod device;
mod theme;

use device::{Adb, Device, Entry, STORAGE};
use eframe::egui::{self, Align, Color32, Context, Layout, RichText, ScrollArea, TextEdit, Ui};
use std::{
    env,
    path::PathBuf,
    sync::mpsc::{self, Receiver, Sender},
    thread,
    time::{Duration, Instant},
};
use theme::{DesktopTheme, Theme};

const VERSION: &str = "v1.0-beta.1";

#[derive(Clone, Copy, PartialEq, Eq)]
enum Page {
    Device,
    Files,
    Apps,
    Tools,
    Settings,
}

impl Page {
    const ALL: [Self; 5] = [
        Self::Device,
        Self::Files,
        Self::Apps,
        Self::Tools,
        Self::Settings,
    ];

    fn label(self) -> &'static str {
        match self {
            Self::Device => "Device overview",
            Self::Files => "File browser",
            Self::Apps => "Apps",
            Self::Tools => "Device tools",
            Self::Settings => "Settings",
        }
    }

    fn icon(self) -> &'static str {
        match self {
            Self::Device => "▣",
            Self::Files => "▤",
            Self::Apps => "▦",
            Self::Tools => "◈",
            Self::Settings => "⚙",
        }
    }
}

enum ResultData {
    Overview(Vec<(&'static str, String)>),
    Files(String, Vec<Entry>),
    Apps(Vec<String>),
    Message(String),
}

enum Event {
    Devices(Result<Vec<Device>, String>),
    Action(String, Result<ResultData, String>),
    Theme(DesktopTheme),
}

struct Toolkit {
    tx: Sender<Event>,
    rx: Receiver<Event>,
    adb: Adb,
    adb_text: String,
    devices: Vec<Device>,
    selected: Option<String>,
    scanning: bool,
    last_scan: Option<Instant>,
    scan_error: Option<String>,
    page: Page,
    busy: bool,
    status: Option<(String, bool)>,
    overview: Vec<(&'static str, String)>,
    files: Vec<Entry>,
    directory: String,
    apps: Vec<String>,
    system_apps: bool,
    filter: String,
    local_path: String,
    screenshot_folder: String,
    downgrade: bool,
    choice: Theme,
    desktop_theme: DesktopTheme,
}

impl Toolkit {
    fn new(ctx: &Context) -> Self {
        let (tx, rx) = mpsc::channel();
        let adb = Adb::discover();
        let folder = env::var_os(if cfg!(windows) { "USERPROFILE" } else { "HOME" })
            .map(PathBuf::from)
            .unwrap_or_else(|| PathBuf::from("."));
        let app = Self {
            tx,
            rx,
            adb_text: adb.0.to_string_lossy().into_owned(),
            adb,
            devices: Vec::new(),
            selected: None,
            scanning: false,
            last_scan: None,
            scan_error: None,
            page: Page::Device,
            busy: false,
            status: None,
            overview: Vec::new(),
            files: Vec::new(),
            directory: STORAGE.into(),
            apps: Vec::new(),
            system_apps: false,
            filter: String::new(),
            local_path: folder.to_string_lossy().into_owned(),
            screenshot_folder: folder.to_string_lossy().into_owned(),
            downgrade: false,
            choice: Theme::System,
            desktop_theme: DesktopTheme::default(),
        };
        theme::apply(ctx, app.choice, &app.desktop_theme);
        app.work(ctx, || Event::Theme(DesktopTheme::detect()));
        app
    }

    fn work(&self, ctx: &Context, job: impl FnOnce() -> Event + Send + 'static) {
        let tx = self.tx.clone();
        let ctx = ctx.clone();
        thread::spawn(move || {
            let _ = tx.send(job());
            ctx.request_repaint();
        });
    }

    fn scan(&mut self, ctx: &Context) {
        if self.scanning {
            return;
        }
        self.scanning = true;
        let adb = self.adb.clone();
        self.work(ctx, move || Event::Devices(adb.devices()));
    }

    fn serial(&self) -> Option<&str> {
        let serial = self.selected.as_deref()?;
        self.devices
            .iter()
            .any(|device| device.serial == serial && device.state == "device")
            .then_some(serial)
    }

    fn act(
        &mut self,
        ctx: &Context,
        job: impl FnOnce(Adb, &str) -> Result<ResultData, String> + Send + 'static,
    ) {
        let Some(serial) = self.serial().map(str::to_owned) else {
            return;
        };
        if self.busy {
            return;
        }
        self.busy = true;
        self.status = None;
        let adb = self.adb.clone();
        self.work(ctx, move || {
            let output = job(adb, &serial);
            Event::Action(serial, output)
        });
    }

    fn load(&mut self, ctx: &Context) {
        match self.page {
            Page::Device => self.act(ctx, |adb, serial| {
                adb.overview(serial).map(ResultData::Overview)
            }),
            Page::Files => self.open_folder(ctx, self.directory.clone()),
            Page::Apps => {
                let system = self.system_apps;
                self.act(ctx, move |adb, serial| {
                    adb.apps(serial, system).map(ResultData::Apps)
                });
            }
            _ => {}
        }
    }

    fn open_folder(&mut self, ctx: &Context, path: String) {
        self.act(ctx, move |adb, serial| {
            let entries = adb.files(serial, &path)?;
            Ok(ResultData::Files(path, entries))
        });
    }

    fn select(&mut self, ctx: &Context, selected: Option<String>) {
        self.selected = selected;
        self.directory = STORAGE.into();
        self.overview.clear();
        self.files.clear();
        self.apps.clear();
        self.status = None;
        self.load(ctx);
    }

    fn events(&mut self, ctx: &Context) {
        while let Ok(event) = self.rx.try_recv() {
            match event {
                Event::Theme(desktop) => {
                    self.desktop_theme = desktop;
                    theme::apply(ctx, self.choice, &self.desktop_theme);
                }
                Event::Devices(result) => {
                    self.last_scan = Some(Instant::now());
                    self.scanning = false;
                    match result {
                        Ok(devices) => {
                            let previous = self.serial().is_some();
                            self.scan_error = None;
                            if !self.busy
                                && !devices
                                    .iter()
                                    .any(|d| Some(&d.serial) == self.selected.as_ref())
                            {
                                let serial = devices
                                    .iter()
                                    .find(|d| d.state == "device")
                                    .or_else(|| devices.first())
                                    .map(|d| d.serial.clone());
                                self.devices = devices;
                                self.select(ctx, serial);
                            } else {
                                self.devices = devices;
                                if !previous && self.serial().is_some() {
                                    self.load(ctx);
                                }
                            }
                        }
                        Err(error) => self.scan_error = Some(error),
                    }
                }
                Event::Action(serial, data) => {
                    self.busy = false;
                    if self.selected.as_deref() != Some(&serial) {
                        continue;
                    }
                    match data {
                        Ok(ResultData::Overview(values)) => self.overview = values,
                        Ok(ResultData::Files(path, files)) => {
                            self.directory = path;
                            self.files = files;
                        }
                        Ok(ResultData::Apps(apps)) => self.apps = apps,
                        Ok(ResultData::Message(message)) => self.status = Some((message, false)),
                        Err(error) => self.status = Some((error, true)),
                    }
                }
            }
        }
    }

    fn sidebar(&mut self, ctx: &Context) {
        egui::SidePanel::left("navigation")
            .exact_width(220.0)
            .show(ctx, |ui| {
                ui.add_space(12.0);
                ui.label(
                    RichText::new("◈  AURORA TOOLKIT")
                        .strong()
                        .size(17.0)
                        .color(ui.visuals().hyperlink_color),
                );
                ui.label(RichText::new("Desktop  ·  ".to_owned() + VERSION).weak());
                ui.add_space(18.0);
                ui.strong("Connected device");
                let mut selected = self.selected.clone();
                let label = selected
                    .as_ref()
                    .and_then(|serial| self.devices.iter().find(|d| &d.serial == serial))
                    .map(|d| d.model.as_str())
                    .unwrap_or("No device connected");
                ui.add_enabled_ui(!self.busy, |ui| {
                    egui::ComboBox::from_id_salt("device-menu")
                        .width(195.0)
                        .selected_text(label)
                        .show_ui(ui, |ui| {
                            if self.devices.is_empty() {
                                ui.label("No devices found");
                            }
                            for device in &self.devices {
                                ui.selectable_value(
                                    &mut selected,
                                    Some(device.serial.clone()),
                                    format!("{} · {}", device.model, device.state),
                                );
                            }
                        });
                });
                if selected != self.selected {
                    self.select(ctx, selected);
                }
                ui.horizontal(|ui| {
                    if ui
                        .add_enabled(!self.scanning, egui::Button::new("↻  Refresh"))
                        .clicked()
                    {
                        self.scan(ctx);
                    }
                    if self.scanning {
                        ui.spinner();
                    }
                });
                ui.separator();
                for page in Page::ALL {
                    let label = format!("{}    {}", page.icon(), page.label());
                    if ui
                        .add_enabled(
                            !self.busy,
                            egui::Button::new(label)
                                .selected(page == self.page)
                                .min_size(egui::vec2(192.0, 34.0)),
                        )
                        .clicked()
                        && page != self.page
                    {
                        self.page = page;
                        self.status = None;
                        self.load(ctx);
                    }
                }
            });
    }

    fn device(&mut self, ui: &mut Ui) {
        let show = self
            .devices
            .iter()
            .find(|d| Some(&d.serial) == self.selected.as_ref());
        if let Some(device) = show {
            ui.label(RichText::new(&device.model).size(22.0).strong());
            ui.label(RichText::new(&device.serial).weak());
        }
        ui.add_space(8.0);
        egui::Grid::new("device-properties")
            .num_columns(2)
            .striped(true)
            .spacing(egui::vec2(32.0, 10.0))
            .show(ui, |ui| {
                for (label, value) in &self.overview {
                    ui.strong(*label);
                    ui.label(value);
                    ui.end_row();
                }
            });
    }

    fn files(&mut self, ui: &mut Ui) {
        let ctx = ui.ctx().clone();
        ui.horizontal(|ui| {
            if ui
                .add_enabled(
                    self.directory != STORAGE,
                    egui::Button::new("↑  Parent folder"),
                )
                .clicked()
            {
                if let Some((parent, _)) = self.directory.rsplit_once('/') {
                    self.open_folder(&ctx, parent.into());
                }
            }
            ui.label(RichText::new(&self.directory).monospace());
        });
        ui.label("Local file to upload or existing folder for downloads");
        ui.add(TextEdit::singleline(&mut self.local_path).desired_width(440.0));
        if ui.button("Upload file").clicked() {
            let path = PathBuf::from(self.local_path.trim());
            let directory = self.directory.clone();
            if !path.is_file() {
                self.status = Some(("Choose a local file to upload.".into(), true));
            } else {
                self.act(&ctx, move |adb, serial| {
                    adb.upload(serial, &path, &directory)?;
                    let entries = adb.files(serial, &directory)?;
                    Ok(ResultData::Files(directory, entries))
                });
            }
        }
        ui.separator();
        let mut open = None;
        let mut download = None;
        if self.files.is_empty() {
            ui.label("This folder is empty.");
        }
        ScrollArea::vertical()
            .id_salt("files")
            .auto_shrink([false, false])
            .show_rows(ui, 32.0, self.files.len(), |ui, range| {
                for file in &self.files[range] {
                    ui.horizontal(|ui| {
                        if file.directory {
                            if ui.button(format!("▤  {}", file.name())).clicked() {
                                open = Some(file.path.clone());
                            }
                        } else {
                            ui.label(file.name());
                            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                                if ui.button("Download").clicked() {
                                    download = Some(file.path.clone());
                                }
                            });
                        }
                    });
                }
            });
        if let Some(path) = open {
            self.open_folder(&ctx, path);
        }
        if let Some(remote) = download {
            let path = PathBuf::from(self.local_path.trim());
            if !path.is_dir() {
                self.status = Some((
                    "Enter an existing local folder to save this file.".into(),
                    true,
                ));
            } else {
                self.act(&ctx, move |adb, serial| {
                    adb.download(serial, &remote, &path)
                        .map(ResultData::Message)
                });
            }
        }
    }

    fn apps(&mut self, ui: &mut Ui) {
        ui.horizontal(|ui| {
            let mut system = self.system_apps;
            ui.selectable_value(&mut system, false, "User apps");
            ui.selectable_value(&mut system, true, "System apps");
            if system != self.system_apps {
                self.system_apps = system;
                self.apps.clear();
                self.load(&ui.ctx().clone());
            }
        });
        ui.add(
            TextEdit::singleline(&mut self.filter)
                .hint_text("Search package names")
                .desired_width(380.0),
        );
        let filter = self.filter.trim().to_lowercase();
        let apps: Vec<_> = self
            .apps
            .iter()
            .filter(|app| app.to_lowercase().contains(&filter))
            .collect();
        ui.label(format!("{} packages", apps.len()));
        ScrollArea::vertical()
            .id_salt("apps")
            .auto_shrink([false, false])
            .show_rows(ui, 24.0, apps.len(), |ui, range| {
                for package in &apps[range] {
                    ui.monospace(*package);
                }
            });
    }

    fn tools(&mut self, ui: &mut Ui) {
        let ctx = ui.ctx().clone();
        ui.strong("Install APK");
        ui.add(
            TextEdit::singleline(&mut self.local_path)
                .hint_text("Local APK path")
                .desired_width(440.0),
        );
        ui.checkbox(&mut self.downgrade, "Allow version downgrade");
        if ui.button("Install APK").clicked() {
            let path = PathBuf::from(self.local_path.trim());
            let downgrade = self.downgrade;
            let is_apk = path
                .extension()
                .and_then(|value| value.to_str())
                .is_some_and(|extension| extension.eq_ignore_ascii_case("apk"));
            if !path.is_file() || !is_apk {
                self.status = Some(("Choose an existing APK file.".into(), true));
            } else {
                self.act(&ctx, move |adb, serial| {
                    adb.install(serial, &path, downgrade)
                        .map(ResultData::Message)
                });
            }
        }
        ui.separator();
        ui.strong("Capture screenshot");
        ui.label("Save to existing local folder");
        ui.add(TextEdit::singleline(&mut self.screenshot_folder).desired_width(440.0));
        if ui.button("Save PNG").clicked() {
            let target = PathBuf::from(self.screenshot_folder.trim());
            let seconds = std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap_or_default()
                .as_secs();
            self.act(&ctx, move |adb, serial| {
                adb.screenshot(serial, &target.join(format!("aurora-{seconds}.png")))
                    .map(ResultData::Message)
            });
        }
    }

    fn settings(&mut self, ui: &mut Ui) {
        ui.strong("Appearance");
        let mut choice = self.choice;
        egui::ComboBox::from_id_salt("theme")
            .selected_text(choice.label())
            .show_ui(ui, |ui| {
                for item in [Theme::System, Theme::Aurora, Theme::Dark, Theme::Light] {
                    ui.selectable_value(&mut choice, item, item.label());
                }
            });
        if choice != self.choice {
            self.choice = choice;
            theme::apply(ui.ctx(), choice, &self.desktop_theme);
        }
        if choice == Theme::System {
            ui.label(&self.desktop_theme.name);
        }
        ui.separator();
        ui.strong("Android Platform Tools");
        ui.label("ADB executable");
        ui.add(TextEdit::singleline(&mut self.adb_text).desired_width(440.0));
        if ui
            .add_enabled(!self.scanning, egui::Button::new("Apply and scan"))
            .clicked()
        {
            self.adb = Adb(PathBuf::from(self.adb_text.trim()));
            self.devices.clear();
            self.select(ui.ctx(), None);
            self.scan(ui.ctx());
        }
        ui.hyperlink_to(
            "Download Android Platform Tools",
            "https://developer.android.com/tools/releases/platform-tools",
        );
    }
}

impl eframe::App for Toolkit {
    fn update(&mut self, ctx: &Context, _frame: &mut eframe::Frame) {
        self.events(ctx);
        if self
            .last_scan
            .is_none_or(|last| last.elapsed() >= Duration::from_secs(5))
        {
            self.scan(ctx);
        }
        ctx.request_repaint_after(Duration::from_secs(2));
        self.sidebar(ctx);
        egui::CentralPanel::default().show(ctx, |ui| {
            ui.add_space(14.0);
            ui.horizontal(|ui| {
                ui.heading(RichText::new(self.page.label()).size(30.0));
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if self.busy {
                        ui.spinner();
                    }
                    if self.page != Page::Settings
                        && ui
                            .add_enabled(
                                self.serial().is_some() && !self.busy,
                                egui::Button::new("Reload"),
                            )
                            .clicked()
                    {
                        self.load(ctx);
                    }
                });
            });
            ui.separator();
            if let Some((message, error)) = &self.status {
                if *error {
                    ui.colored_label(ui.visuals().error_fg_color, message);
                } else {
                    ui.label(message);
                }
            }
            if self.page == Page::Settings {
                self.settings(ui);
            } else if self.serial().is_none() {
                if let Some(error) = &self.scan_error {
                    ui.colored_label(ui.visuals().error_fg_color, error);
                } else if self.selected.is_some() {
                    ui.label("Unlock the device and approve the USB debugging prompt if shown.");
                } else {
                    ui.label("Connect an Android device with USB debugging enabled.");
                }
            } else {
                ui.add_enabled_ui(!self.busy, |ui| match self.page {
                    Page::Device => self.device(ui),
                    Page::Files => self.files(ui),
                    Page::Apps => self.apps(ui),
                    Page::Tools => self.tools(ui),
                    Page::Settings => (),
                });
            }
        });
    }
}

fn main() -> eframe::Result {
    if std::env::args().any(|arg| arg == "--version") {
        println!("Aurora Toolkit Desktop {VERSION}");
        return Ok(());
    }
    let icon = egui::IconData {
        rgba: (0..32)
            .flat_map(|y: i32| {
                (0..32).flat_map(move |x: i32| {
                    let distance = (x - 15).abs() + (y - 15).abs();
                    let color = if (7..=11).contains(&distance) {
                        Color32::from_rgb(107, 219, 174)
                    } else {
                        Color32::from_rgb(20, 34, 49)
                    };
                    color.to_array()
                })
            })
            .collect(),
        width: 32,
        height: 32,
    };
    let options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_inner_size([1000.0, 690.0])
            .with_min_inner_size([680.0, 480.0])
            .with_icon(icon),
        ..Default::default()
    };
    eframe::run_native(
        "Aurora Toolkit Desktop",
        options,
        Box::new(|setup| Ok(Box::new(Toolkit::new(&setup.egui_ctx)))),
    )
}
