#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]

mod native_tools;
mod updates;

use aurora_toolkit_desktop::{
    binaries::{self, Binaries},
    classic,
    device::{Adb, Device, Entry, STORAGE},
    preferences::Preferences,
    theme::{self, DesktopTheme, Theme},
    visual::{self, Icon},
    VERSION,
};
use eframe::egui::{self, Align, Context, Layout, RichText, ScrollArea, TextEdit, Ui};
use std::{
    env,
    path::PathBuf,
    sync::mpsc::{self, Receiver, Sender},
    thread,
    time::{Duration, Instant},
};

#[derive(Default)]
enum UpdateCheck {
    #[default]
    Idle,
    Checking,
    Finished(Result<Option<updates::Update>, String>),
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum Page {
    Home,
    Device,
    Files,
    Apps,
    Install,
    Screen,
    Legacy(&'static str),
    Classic,
    Settings,
}

impl Page {
    const ALL: [Self; 18] = [
        Self::Home,
        Self::Device,
        Self::Legacy("battery"),
        Self::Legacy("imei"),
        Self::Legacy("guides"),
        Self::Legacy("flash"),
        Self::Install,
        Self::Apps,
        Self::Legacy("power"),
        Self::Files,
        Self::Screen,
        Self::Legacy("logcat"),
        Self::Legacy("wireless"),
        Self::Legacy("terminal"),
        Self::Legacy("screentest"),
        Self::Classic,
        Self::Settings,
        Self::Legacy("update"),
    ];

    fn label(self) -> &'static str {
        match self {
            Self::Home => "Home",
            Self::Device => "Device",
            Self::Files => "Files",
            Self::Apps => "Apps",
            Self::Install => "Install",
            Self::Screen => "Screen",
            Self::Classic => "Classic tools",
            Self::Settings => "Settings",
            Self::Legacy(key) => classic::tool(key).nav_label(),
        }
    }

    fn icon(self) -> Icon {
        match self {
            Self::Home => Icon::Home,
            Self::Device => Icon::Phone,
            Self::Files => Icon::Folder,
            Self::Apps => Icon::Apps,
            Self::Install => Icon::Install,
            Self::Screen => Icon::Camera,
            Self::Classic => Icon::Spark,
            Self::Settings => Icon::Settings,
            Self::Legacy(key) => classic::tool(key).icon,
        }
    }

    fn description(self) -> &'static str {
        match self {
            Self::Home => "Manage your connected Android devices.",
            Self::Device => "Hardware, Android version, and battery.",
            Self::Files => "Browse and transfer files in shared storage.",
            Self::Apps => "Find user and system packages.",
            Self::Install => "Install Android app packages.",
            Self::Screen => "Capture screenshots or mirror a connected device.",
            Self::Classic => "Open the original desktop Toolkit's advanced tools.",
            Self::Settings => "Customize the app",
            Self::Legacy(key) => classic::tool(key).summary,
        }
    }
}

enum ResultData {
    Overview(Vec<(&'static str, String)>),
    Files(String, Vec<Entry>),
    Apps(Vec<String>),
    Message(String),
    ToolOutput(&'static str, String),
}

enum Event {
    Devices(Result<Vec<Device>, String>),
    Action(String, Result<ResultData, String>),
    Theme(DesktopTheme),
    Binary(usize, Result<Option<String>, String>),
    Update(Result<Option<updates::Update>, String>),
}

struct Toolkit {
    tx: Sender<Event>,
    rx: Receiver<Event>,
    adb: Adb,
    binaries: Binaries,
    sidebar_collapsed: bool,
    page_opened: f64,
    native: native_tools::NativeTools,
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
    large_text: bool,
    appearance: Preferences,
    install_dir: Option<PathBuf>,
    brand: egui::TextureHandle,
    wallpaper: egui::TextureHandle,
    blurred_wallpaper: Option<[egui::TextureHandle; 5]>,
    has_classic: bool,
    classic_filter: String,
    desktop_theme: DesktopTheme,
    updater_tab: bool,
    update_check: UpdateCheck,
}

impl Toolkit {
    fn new(ctx: &Context) -> Self {
        let (tx, rx) = mpsc::channel();
        let folder = env::var_os(if cfg!(windows) { "USERPROFILE" } else { "HOME" })
            .map(PathBuf::from)
            .unwrap_or_else(|| PathBuf::from("."));
        let install_dir = env::current_exe()
            .ok()
            .and_then(|path| path.parent().map(PathBuf::from));
        let mut preferences = Preferences::load(install_dir.as_deref());
        let lite = install_dir
            .as_ref()
            .is_some_and(|dir| dir.join("toolkit-lite").is_file());
        let has_classic = classic::executable(install_dir.as_deref()).is_some();
        if lite {
            preferences.animations = false;
            preferences.interface_blur = 0;
        }
        let binaries = Binaries::load(install_dir.as_deref());
        let adb = Adb(binaries.executable(0, install_dir.as_deref()));
        let app = Self {
            tx,
            rx,
            binaries,
            sidebar_collapsed: false,
            page_opened: ctx.input(|input| input.time),
            native: native_tools::NativeTools::default(),
            adb,
            devices: Vec::new(),
            selected: None,
            scanning: false,
            last_scan: None,
            scan_error: None,
            page: Page::Home,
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
            choice: preferences.theme,
            large_text: preferences.large_text,
            appearance: preferences,
            install_dir,
            brand: visual::brand_texture(ctx),
            wallpaper: visual::wallpaper_texture(ctx),
            blurred_wallpaper: (!lite).then(|| visual::blurred_wallpaper_textures(ctx)),
            has_classic,
            classic_filter: String::new(),
            desktop_theme: DesktopTheme::default(),
            updater_tab: false,
            update_check: UpdateCheck::Idle,
        };
        theme::apply(ctx, app.choice, &app.desktop_theme);
        preferences.apply(ctx);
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

    fn apply_binaries(&mut self, ctx: &Context) {
        if let Err(error) = self.binaries.save(self.install_dir.as_deref()) {
            self.status = Some((error.to_string(), true));
            return;
        }
        let next = self.binaries.executable(0, self.install_dir.as_deref());
        if next != self.adb.0 {
            self.adb = Adb(next);
            self.devices.clear();
            self.select(ctx, None);
            self.scan(ctx);
        }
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
        self.act_for(ctx, serial, job);
    }

    fn act_for(
        &mut self,
        ctx: &Context,
        serial: String,
        job: impl FnOnce(Adb, &str) -> Result<ResultData, String> + Send + 'static,
    ) {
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
        self.native.clear_outputs();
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
                Event::Update(result) => self.update_check = UpdateCheck::Finished(result),
                Event::Binary(index, result) => match result {
                    Ok(Some(path)) => {
                        self.binaries.0[index] = path;
                        self.apply_binaries(ctx);
                    }
                    Ok(None) => {}
                    Err(error) => self.status = Some((error, true)),
                },
                Event::Theme(desktop) => {
                    self.desktop_theme = desktop;
                    theme::apply(ctx, self.choice, &self.desktop_theme);
                    self.appearance.apply(ctx);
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
                    if self.selected.as_deref().unwrap_or("") != serial {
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
                        Ok(ResultData::ToolOutput(key, message)) => {
                            self.native.set_output(key, message)
                        }
                        Err(error) => self.status = Some((error, true)),
                    }
                }
            }
        }
    }

    fn sidebar(&mut self, ctx: &Context) {
        let panel = if self.appearance.sidebar_right {
            egui::SidePanel::right("navigation-right")
        } else {
            egui::SidePanel::left("navigation-left")
        };
        let visuals = &ctx.style().visuals;
        let fill = if let Some(palette) = self.choice.legacy_palette() {
            palette.background.lerp_to_gamma(palette.panel, 0.64)
        } else {
            visuals.panel_fill
        };
        let width = ctx.animate_value_with_time(
            egui::Id::new("navigation-width"),
            if self.sidebar_collapsed { 72. } else { 224. },
            ctx.style().animation_time * 1.65,
        );
        panel
            .exact_width(width)
            .resizable(false)
            .show_separator_line(false)
            .frame(egui::Frame::NONE)
            .show(ctx, |ui| {
                let bounds = ui.max_rect().shrink(4.);
                let corners = egui::CornerRadius::same(20);
                let frost = visual::frosted_shape(ctx, bounds, corners);
                let tint = if frost.is_some() {
                    egui::Color32::from_rgba_unmultiplied(fill.r(), fill.g(), fill.b(), 196)
                } else {
                    fill
                };
                if let Some(shape) = frost {
                    ui.painter().add(shape);
                }
                ui.painter().rect(
                    bounds,
                    corners,
                    tint,
                    visuals.widgets.noninteractive.bg_stroke,
                    egui::StrokeKind::Inside,
                );
                let content = bounds.shrink(10.);
                ui.scope_builder(egui::UiBuilder::new().max_rect(content), |ui| {
                    self.sidebar_controls(ui, content);
                });
            });
    }

    fn sidebar_controls(&mut self, ui: &mut Ui, content: egui::Rect) {
        let ctx = ui.ctx().clone();
        let compact = content.width() < 145.;
        ui.add_space(4.);
        let (header, _) =
            ui.allocate_exact_size(egui::vec2(content.width(), 34.), egui::Sense::hover());
        let header = if compact {
            egui::Rect::from_center_size(
                egui::pos2(content.center().x, header.center().y),
                egui::Vec2::splat(34.),
            )
        } else {
            header
        };
        let mut header_ui = ui.new_child(
            egui::UiBuilder::new()
                .id_salt("navigation-header")
                .max_rect(header)
                .layout(Layout::left_to_right(Align::Center)),
        );
        {
            let ui = &mut header_ui;
            let (icon, title) = if self.sidebar_collapsed {
                (Icon::Expand, "Expand sidebar")
            } else {
                (Icon::Collapse, "Minimize sidebar")
            };
            if visual::icon_button(ui, icon, title).clicked() {
                self.sidebar_collapsed = !self.sidebar_collapsed;
            }
            if !compact {
                ui.image((self.brand.id(), egui::vec2(28.0, 28.0)));
                ui.label(RichText::new("Toolkit").strong().size(21.))
                    .on_hover_text(VERSION);
            }
        }
        ui.add_space(8.0);
        let mut selected = self.selected.clone();
        let mut refresh = false;
        let label = selected
            .as_ref()
            .and_then(|serial| self.devices.iter().find(|d| &d.serial == serial))
            .map(|d| d.model.clone())
            .unwrap_or_else(|| "No phone".into());
        let (row, _) =
            ui.allocate_exact_size(egui::vec2(content.width(), 34.), egui::Sense::hover());
        let picker_width = if compact {
            content.width().min(44.)
        } else {
            content.width() - 42.
        };
        let picker = if compact {
            egui::Rect::from_center_size(
                egui::pos2(content.center().x, row.center().y),
                egui::vec2(picker_width, 34.),
            )
        } else {
            egui::Rect::from_min_size(row.min, egui::vec2(picker_width, 34.))
        };
        let mut picker_ui = ui.new_child(egui::UiBuilder::new().id_salt("picker").max_rect(picker));
        picker_ui.add_enabled_ui(!self.busy, |ui| {
            visual::dropdown(
                ui,
                "device-menu",
                &label,
                picker_width,
                Some(Icon::Phone),
                compact,
                |ui| {
                    if compact {
                        refresh = ui
                            .add_enabled(!self.scanning, egui::Button::new("Refresh devices"))
                            .clicked();
                        ui.separator();
                    }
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
                },
            );
        });
        if !compact {
            let refresh_rect = egui::Rect::from_min_size(
                egui::pos2(content.right() - 34., row.top()),
                egui::Vec2::splat(34.),
            );
            let mut refresh_ui = ui.new_child(
                egui::UiBuilder::new()
                    .id_salt("refresh")
                    .max_rect(refresh_rect),
            );
            refresh |= refresh_ui
                .add_enabled_ui(!self.scanning, |ui| {
                    visual::icon_button(ui, Icon::Refresh, "Refresh connected devices")
                })
                .inner
                .clicked();
        }
        if refresh {
            self.scan(&ctx);
        }
        if selected != self.selected {
            self.select(&ctx, selected);
        }
        ui.add_space(6.);
        ui.spacing_mut().item_spacing.y = 2.;
        ui.visuals_mut().clip_rect_margin = 0.;
        let scroll_style = &mut ui.style_mut().spacing.scroll;
        scroll_style.floating_width = 2.5;
        scroll_style.dormant_handle_opacity = 0.55;
        ScrollArea::vertical()
            .id_salt("tool-navigation")
            .scroll_bar_visibility(if compact {
                egui::scroll_area::ScrollBarVisibility::AlwaysHidden
            } else {
                egui::scroll_area::ScrollBarVisibility::VisibleWhenNeeded
            })
            .max_height((ui.available_height() - 96.).max(1.))
            .auto_shrink([false, false])
            .show(ui, |ui| {
                ui.add_space(3.);
                for page in Page::ALL {
                    if page == Page::Classic && !self.has_classic {
                        continue;
                    }
                    if !matches!(page, Page::Settings | Page::Legacy("update")) {
                        self.sidebar_item(ui, page, compact, content.center().x, true);
                    }
                }
                ui.add_space(3.);
            });
        ui.separator();
        self.sidebar_item(ui, Page::Settings, compact, content.center().x, false);
        self.sidebar_item(
            ui,
            Page::Legacy("update"),
            compact,
            content.center().x,
            false,
        );
    }

    fn sidebar_item(&mut self, ui: &mut Ui, page: Page, compact: bool, center: f32, scrolls: bool) {
        if ui
            .add_enabled_ui(!self.busy, |ui| {
                visual::nav_item(
                    ui,
                    page.icon(),
                    page.label(),
                    page == self.page,
                    compact.then_some(center),
                    scrolls,
                )
            })
            .inner
            .on_hover_text(page.description())
            .clicked()
        {
            self.navigate(&ui.ctx().clone(), page);
        }
    }

    fn navigate(&mut self, ctx: &Context, page: Page) {
        if self.page != page {
            self.page = page;
            self.page_opened = ctx.input(|input| input.time);
            self.status = None;
            self.load(ctx);
        }
    }

    fn classic_tools(&mut self, ui: &mut Ui) {
        ui.label("These tools open in the classic Toolkit window.");
        ui.add(
            TextEdit::singleline(&mut self.classic_filter)
                .hint_text("Find a tool")
                .desired_width(310.),
        );
        if classic::executable(self.install_dir.as_deref()).is_none() {
            ui.label("This package does not include the Classic Tools companion.");
            return;
        }
        let filter = self.classic_filter.trim().to_lowercase();
        ScrollArea::vertical()
            .id_salt("classic-tools")
            .show(ui, |ui| {
                for tool in classic::TOOLS.iter().filter(|tool| {
                    tool.label.to_lowercase().contains(&filter)
                        || tool.summary.to_lowercase().contains(&filter)
                }) {
                    if visual::tile(ui, tool.icon, tool.label, tool.summary).clicked() {
                        self.open_classic(tool.page);
                    }
                }
            });
    }

    fn open_classic(&mut self, page: &str) {
        if let Err(error) = classic::open(
            self.install_dir.as_deref(),
            page,
            self.selected.as_deref(),
            &self.adb.0,
            self.choice,
            &self.binaries,
        ) {
            self.status = Some((error.to_string(), true));
        }
    }

    fn home(&mut self, ui: &mut Ui) {
        visual::card(ui, |ui| {
            ui.set_min_width(ui.available_width());
            ui.horizontal(|ui| {
                ui.image((self.brand.id(), egui::vec2(50., 50.)));
                ui.vertical(|ui| {
                    ui.label(RichText::new("Aurora Toolkit").size(25.).strong());
                    if let Some(device) = self
                        .devices
                        .iter()
                        .find(|device| Some(&device.serial) == self.selected.as_ref())
                    {
                        ui.label(format!(
                            "{} · {}",
                            device.model,
                            if device.state == "device" {
                                "Connected"
                            } else {
                                &device.state
                            }
                        ));
                    } else {
                        ui.label("Connect a device with USB debugging enabled.");
                    }
                });
            });
        });
        if self.scan_error.is_some() {
            visual::card(ui, |ui| {
                ui.set_min_width(ui.available_width());
                ui.horizontal_wrapped(|ui| {
                    ui.allocate_ui_with_layout(
                        egui::vec2(0., 36.),
                        Layout::left_to_right(Align::Center),
                        |ui| {
                            ui.label("ADB is unavailable.");
                            if visual::button(ui, Icon::Settings, "Configure Platform Tools")
                                .clicked()
                            {
                                self.navigate(&ui.ctx().clone(), Page::Settings);
                            }
                        },
                    );
                });
            });
        }
        ui.add_space(10.);
        for pair in [
            [Page::Device, Page::Files],
            [Page::Apps, Page::Install],
            [Page::Screen, Page::Classic],
        ] {
            ui.columns(2, |columns| {
                for (column, page) in columns.iter_mut().zip(pair) {
                    if page == Page::Classic && !self.has_classic {
                        continue;
                    }
                    let description = if self.appearance.show_descriptions {
                        page.description()
                    } else {
                        ""
                    };
                    if visual::tile(column, page.icon(), page.label(), description).clicked() {
                        self.navigate(&column.ctx().clone(), page);
                    }
                }
            });
            ui.add_space(5.);
        }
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
        if visual::button(ui, Icon::Install, "Upload file").clicked() {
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
                            if visual::button(ui, Icon::Folder, file.name()).clicked() {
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

    fn install_page(&mut self, ui: &mut Ui) {
        let ctx = ui.ctx().clone();
        ui.strong("Install APK");
        ui.add(
            TextEdit::singleline(&mut self.local_path)
                .hint_text("Local APK path")
                .desired_width(440.0),
        );
        ui.checkbox(&mut self.downgrade, "Allow version downgrade");
        if visual::button(ui, Icon::Install, "Install APK").clicked() {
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
    }

    fn screen_page(&mut self, ui: &mut Ui) {
        let ctx = ui.ctx().clone();
        if visual::button(ui, Icon::Camera, "Start mirroring").clicked() {
            if let Some(serial) = self.serial() {
                let executable = self.binaries.executable(2, self.install_dir.as_deref());
                if let Err(error) = aurora_toolkit_desktop::device::command(executable)
                    .args(["--serial", serial])
                    .env("ADB", &self.adb.0)
                    .spawn()
                {
                    self.status = Some((format!("Could not start scrcpy: {error}"), true));
                }
            }
        }
        ui.strong("Capture screenshot");
        ui.label("Save to existing local folder");
        ui.add(TextEdit::singleline(&mut self.screenshot_folder).desired_width(440.0));
        if visual::button(ui, Icon::Camera, "Save PNG").clicked() {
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
        let previous = self.updater_tab;
        ui.horizontal(|ui| {
            ui.selectable_value(&mut self.updater_tab, false, "General");
            ui.selectable_value(&mut self.updater_tab, true, "Updater");
        });
        if self.updater_tab != previous {
            self.page_opened = ui.input(|input| input.time);
            ui.ctx().request_repaint();
        }
        ui.add_space(7.);
        if self.updater_tab {
            self.updater_settings(ui);
            return;
        }
        ui.visuals_mut().clip_rect_margin = 0.;
        let output = ScrollArea::vertical()
            .id_salt("settings-scroll")
            .show(ui, |ui| {
                ui.add_space(6.);
                self.settings_cards(ui);
                ui.add_space(10.);
            });
        visual::scroll_fade(
            ui,
            output.inner_rect,
            output.state.offset.y,
            output.content_size.y,
        );
    }

    fn updater_settings(&mut self, ui: &mut Ui) {
        let width = ui.available_width();
        visual::card(ui, |ui| {
            ui.set_min_width((width - 34.).max(1.));
            ui.heading("Desktop updates");
            ui.label(format!("Installed version {VERSION}"));
            let checking = matches!(self.update_check, UpdateCheck::Checking);
            if ui
                .add_enabled_ui(!checking, |ui| {
                    visual::button(ui, Icon::Refresh, "Check for updates")
                })
                .inner
                .clicked()
            {
                let portable = self
                    .install_dir
                    .as_ref()
                    .is_some_and(|path| path.join("toolkit-portable").is_file());
                self.update_check = UpdateCheck::Checking;
                self.work(ui.ctx(), move || Event::Update(updates::check(portable)));
            }
            match &self.update_check {
                UpdateCheck::Idle => {}
                UpdateCheck::Checking => {
                    ui.horizontal(|ui| {
                        ui.spinner();
                        ui.label("Checking GitHub for desktop updates…");
                    });
                }
                UpdateCheck::Finished(Ok(None)) => {
                    ui.label("Toolkit is up to date.");
                }
                UpdateCheck::Finished(Ok(Some(update))) => {
                    ui.strong(format!("{} is available", update.version));
                    ui.hyperlink_to("Download update ZIP", &update.download_url);
                    ui.hyperlink_to("Release notes", &update.release_url);
                }
                UpdateCheck::Finished(Err(error)) => {
                    ui.colored_label(ui.visuals().error_fg_color, error);
                }
            }
        });
    }

    fn settings_cards(&mut self, ui: &mut Ui) {
        let width = ui.available_width();
        let mut choice = self.choice;
        let mut changed = false;
        visual::card(ui, |ui| {
            ui.set_min_width((width - 34.).max(1.));
            ui.heading(RichText::new("Appearance").size(17.).strong());
            ui.allocate_ui_with_layout(
                egui::vec2(ui.available_width(), 34.),
                Layout::left_to_right(Align::Center),
                |ui| {
                    ui.label("Theme");
                    visual::dropdown(ui, "theme", choice.label(), 156., None, false, |ui| {
                        for item in Theme::ALL {
                            ui.selectable_value(&mut choice, item, item.label());
                        }
                    });
                    if choice == Theme::System {
                        ui.label(&self.desktop_theme.name);
                    }
                },
            );
            changed |= settings_slider(
                ui,
                "Card opacity",
                &mut self.appearance.card_opacity,
                20..=100,
                "%",
            );
            if self.blurred_wallpaper.is_some() {
                changed |= settings_slider(
                    ui,
                    "Interface blur",
                    &mut self.appearance.interface_blur,
                    0..=100,
                    "%",
                );
            }
            changed |= settings_slider(ui, "Roundness", &mut self.appearance.roundness, 0..=32, "");
            changed |= ui
                .checkbox(&mut self.large_text, "Larger interface text")
                .changed();
            if self.blurred_wallpaper.is_some() {
                changed |= ui
                    .checkbox(&mut self.appearance.animations, "Interface animations")
                    .changed();
            }
        });
        visual::card(ui, |ui| {
            ui.set_min_width((width - 34.).max(1.));
            ui.heading(RichText::new("Wallpaper").size(17.).strong());
            changed |= settings_slider(
                ui,
                "Dimming",
                &mut self.appearance.wallpaper_dim,
                0..=100,
                "%",
            );
        });
        visual::card(ui, |ui| {
            ui.set_min_width((width - 34.).max(1.));
            ui.heading(RichText::new("Tool locations").size(17.).strong());
            for (index, name) in binaries::NAMES.iter().take(binaries::COUNT).enumerate() {
                ui.horizontal(|ui| {
                    ui.add_sized([74., 34.], egui::Label::new(*name));
                    let field_width = (ui.available_width() - 128.).max(50.);
                    let hint = Binaries::default().executable(index, self.install_dir.as_deref());
                    let edit = ui.add_sized(
                        [field_width, 34.],
                        TextEdit::singleline(&mut self.binaries.0[index])
                            .hint_text(hint.to_string_lossy()),
                    );
                    if edit.lost_focus() && ui.input(|input| input.key_pressed(egui::Key::Enter)) {
                        self.apply_binaries(ui.ctx());
                    }
                    if visual::button(ui, Icon::Folder, "Browse").clicked() {
                        self.work(ui.ctx(), move || {
                            Event::Binary(
                                index,
                                binaries::browse().map_err(|error| error.to_string()),
                            )
                        });
                    }
                });
            }
            if visual::button(ui, Icon::Refresh, "Apply tool locations").clicked() {
                self.apply_binaries(ui.ctx());
            }
        });
        visual::card(ui, |ui| {
            ui.set_min_width((width - 34.).max(1.));
            ui.heading(RichText::new("Behavior").size(17.).strong());
            changed |= ui
                .checkbox(
                    &mut self.appearance.sidebar_right,
                    "Place sidebar on the right",
                )
                .changed();
            changed |= ui
                .checkbox(&mut self.appearance.show_descriptions, "Show descriptions")
                .changed();
            changed |= ui
                .checkbox(&mut self.appearance.monospace, "Monospace Toolkit font")
                .changed();
            if self.has_classic && visual::button(ui, Icon::Settings, "Classic Settings").clicked()
            {
                self.open_classic("settings");
            }
        });
        if choice != self.choice || changed {
            self.choice = choice;
            self.appearance.theme = choice;
            self.appearance.large_text = self.large_text;
            theme::apply(ui.ctx(), choice, &self.desktop_theme);
            self.appearance.apply(ui.ctx());
            if let Err(error) = self.appearance.save(self.install_dir.as_deref()) {
                self.status = Some((format!("Could not save appearance: {error}"), true));
            }
        }
    }
}

fn settings_slider(
    ui: &mut Ui,
    label: &str,
    value: &mut u8,
    range: std::ops::RangeInclusive<u8>,
    suffix: &str,
) -> bool {
    ui.horizontal(|ui| {
        ui.add_sized([106., 21.], egui::Label::new(label));
        let width = (ui.available_width() - 50.).max(52.);
        ui.spacing_mut().slider_width = width;
        let changed = ui
            .scope(|ui| {
                let accent = ui.visuals().hyperlink_color;
                let visuals = ui.visuals_mut();
                visuals.selection.bg_fill = accent;
                visuals.widgets.inactive.bg_fill = egui::Color32::from_rgb(76, 84, 100);
                visuals.widgets.hovered.bg_fill = accent;
                visuals.widgets.active.bg_fill = accent;
                ui.add(
                    egui::Slider::new(value, range)
                        .show_value(false)
                        .trailing_fill(true),
                )
                .changed()
            })
            .inner;
        ui.label(format!("{value}{suffix}"));
        changed
    })
    .inner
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
        let backdrop = ctx.input(|input| input.screen_rect());
        visual::clear_wallpaper(ctx);
        if let Some(palette) = self.choice.legacy_palette() {
            visual::wallpaper_on(
                &ctx.layer_painter(egui::LayerId::background()),
                backdrop,
                &self.wallpaper,
                palette.background,
                f32::from(self.appearance.wallpaper_dim) / 100.,
            );
        }
        let themed = self.choice.legacy_palette().is_some();
        visual::frost_context(
            ctx,
            backdrop,
            self.blurred_wallpaper.as_ref(),
            if themed {
                self.appearance.interface_blur
            } else {
                0
            },
        );
        self.sidebar(ctx);
        let frame = egui::Frame::new()
            .fill(if themed {
                egui::Color32::TRANSPARENT
            } else {
                ctx.style().visuals.panel_fill
            })
            .inner_margin(egui::Margin::symmetric(30, 16));
        egui::CentralPanel::default().frame(frame).show(ctx, |ui| {
            let duration = f64::from(ui.style().animation_time) * 1.5;
            let elapsed = ctx.input(|input| input.time) - self.page_opened;
            let remaining = if duration > 0. {
                (1. - elapsed / duration).clamp(0., 1.) as f32
            } else {
                0.
            };
            let motion = remaining * remaining;
            if remaining > 0. {
                ctx.request_repaint();
                ui.multiply_opacity(1. - motion * 0.55);
            }
            ui.add_space(14. + 7. * motion);
            ui.allocate_ui_with_layout(
                egui::vec2(ui.available_width(), 48.),
                Layout::left_to_right(Align::Center),
                |ui| {
                    visual::icon(ui, self.page.icon(), 24., ui.visuals().hyperlink_color);
                    ui.heading(RichText::new(self.page.label()).size(32.0).strong());
                    ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                        if self.busy {
                            ui.spinner();
                        }
                        if matches!(self.page, Page::Device | Page::Files | Page::Apps)
                            && ui
                                .add_enabled_ui(self.serial().is_some() && !self.busy, |ui| {
                                    visual::button(ui, Icon::Refresh, "Reload")
                                })
                                .inner
                                .clicked()
                        {
                            self.load(ctx);
                        }
                    });
                },
            );
            if self.appearance.show_descriptions {
                ui.label(self.page.description());
            }
            ui.add_space(7.);
            if let Some((message, error)) = &self.status {
                if *error {
                    ui.colored_label(ui.visuals().error_fg_color, message);
                } else {
                    ui.label(message);
                }
            }
            let advanced = match self.page {
                Page::Device => Some(("device", "Detailed diagnostics")),
                Page::Files => Some(("files", "Classic file browser")),
                Page::Apps => Some(("apps", "Debloat and extract")),
                Page::Install => Some(("install", "Batch and split APKs")),
                Page::Screen => Some(("screen", "Screen mirroring")),
                _ => None,
            };
            if self.page == Page::Settings {
                self.settings(ui);
            } else if self.page == Page::Home {
                ScrollArea::vertical()
                    .id_salt("home-scroll")
                    .show(ui, |ui| self.home(ui));
            } else if self.page == Page::Classic {
                self.classic_tools(ui);
            } else if let Page::Legacy(key) = self.page {
                let output = ScrollArea::vertical()
                    .id_salt(("native-tool", key))
                    .show(ui, |ui| self.native_page(ui, key));
                visual::scroll_fade(
                    ui,
                    output.inner_rect,
                    output.state.offset.y,
                    output.content_size.y,
                );
            } else {
                let width = ui.available_width();
                visual::card(ui, |ui| {
                    ui.set_min_width((width - 34.).max(1.));
                    if let Some((key, label)) = advanced {
                        if key != "screen"
                            && classic::executable(self.install_dir.as_deref()).is_some()
                            && visual::button(ui, classic::tool(key).icon, label).clicked()
                        {
                            self.open_classic(key);
                        }
                    }
                    if self.serial().is_none() {
                        self.show_connection_hint(ui);
                        return;
                    }
                    ui.add_enabled_ui(!self.busy, |ui| match self.page {
                        Page::Device => self.device(ui),
                        Page::Files => self.files(ui),
                        Page::Apps => self.apps(ui),
                        Page::Install => self.install_page(ui),
                        Page::Screen => self.screen_page(ui),
                        Page::Home | Page::Classic | Page::Settings | Page::Legacy(_) => (),
                    });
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
    let options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_inner_size([1280.0, 820.0])
            .with_min_inner_size([680.0, 480.0])
            .with_icon(visual::brand()),
        ..Default::default()
    };
    eframe::run_native(
        "Aurora Toolkit Desktop",
        options,
        Box::new(|setup| Ok(Box::new(Toolkit::new(&setup.egui_ctx)))),
    )
}
