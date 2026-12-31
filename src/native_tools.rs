use super::*;
use std::collections::BTreeMap;

#[derive(Default)]
pub struct NativeTools {
    output: BTreeMap<&'static str, String>,
    imei: String,
    mask: bool,
    package: String,
    filter: String,
    live_logs: bool,
    last_log: Option<std::time::Instant>,
    terminal: String,
    host: String,
    pin: String,
    reboot: Option<(&'static str, &'static str)>,
    color: usize,
}

impl NativeTools {
    pub fn clear_outputs(&mut self) {
        self.output.clear();
    }
    pub fn set_output(&mut self, key: &'static str, value: String) {
        self.output.insert(key, value);
    }
}

impl Toolkit {
    pub fn native_page(&mut self, ui: &mut Ui, key: &'static str) {
        let title = classic::tool(key).label;
        let width = ui.available_width();
        visual::card(ui, |ui| {
            ui.set_min_width((width - 34.).max(1.));
            ui.heading(RichText::new(title).size(18.).strong());
            match key {
                "battery" => self.battery_page(ui),
                "imei" => self.imei_page(ui),
                "guides" => self.guides_page(ui),
                "flash" => self.sideload_page(ui),
                "power" => self.power_page(ui),
                "logcat" => self.logcat_page(ui),
                "wireless" => self.wireless_page(ui),
                "terminal" => self.terminal_page(ui),
                "screentest" => self.pixel_page(ui),
                "update" => self.about_page(ui),
                _ => {}
            }
        });
    }

    fn tool_button(&self, ui: &mut Ui, icon: Icon, label: &str) -> bool {
        ui.add_enabled_ui(self.serial().is_some() && !self.busy, |ui| {
            visual::button(ui, icon, label)
        })
        .inner
        .clicked()
    }

    fn output(&self, ui: &mut Ui, key: &'static str, filter: &str) {
        let Some(text) = self.native.output.get(key) else {
            return;
        };
        let text = if filter.is_empty() {
            text.clone()
        } else {
            let filter = filter.to_lowercase();
            text.lines()
                .filter(|line| line.to_lowercase().contains(&filter))
                .collect::<Vec<_>>()
                .join("\n")
        };
        ui.push_id(key, |ui| {
            ScrollArea::both().max_height(330.).show(ui, |ui| {
                ui.add(
                    egui::Label::new(
                        RichText::new(if text.is_empty() {
                            "No output".into()
                        } else {
                            text
                        })
                        .monospace(),
                    )
                    .selectable(true),
                );
            });
        });
    }

    fn battery_page(&mut self, ui: &mut Ui) {
        if self.tool_button(ui, Icon::Refresh, "Read battery") {
            self.act(ui.ctx(), |adb, serial| {
                adb.text(Some(serial), &["shell", "dumpsys", "battery"])
                    .map(|output| ResultData::ToolOutput("battery", output))
            });
        }
        self.show_connection_hint(ui);
        self.output(ui, "battery", "");
    }

    fn imei_page(&mut self, ui: &mut Ui) {
        ui.label("Enter a 15-digit IMEI to validate its check digit.");
        ui.add(
            TextEdit::singleline(&mut self.native.imei)
                .password(self.native.mask)
                .desired_width(280.),
        );
        ui.checkbox(&mut self.native.mask, "Hide IMEI digits");
        let imei = self.native.imei.trim();
        if !imei.is_empty() {
            ui.label(if valid_imei(imei) {
                "Valid IMEI format and check digit."
            } else {
                "Enter a valid 15-digit IMEI."
            });
        }
        if visual::button(ui, Icon::Imei, "Device status lookup").clicked() {
            self.open_classic("imei");
        }
    }

    fn guides_page(&self, ui: &mut Ui) {
        for (title, link) in [
            ("NevaOS Pure10 · Galaxy J7 (2016)", "https://xdaforums.com/t/rom-10-j710x-updated-nevaos-pure10-6-0-for-galaxy-j7-2016.4226919/"),
            ("One UI 7 · Galaxy A21s", "https://xdaforums.com/t/install-oneui-7-on-the-samsung-galaxy-a21s-text-gude.4779099/"),
            ("X-ROM One UI 4.1 · Galaxy J7 Prime", "https://xdaforums.com/t/x-rom-oneui-4-1-from-galaxy-j6-to-j7-prime-fingerprint-working.4773778/"),
            ("Custom ROM installation · beginner reference", "https://xdaforums.com/t/a-beginners-guide-to-installing-a-custom-rom.3510945/"),
        ] { ui.hyperlink_to(title, link); }
    }

    fn sideload_page(&mut self, ui: &mut Ui) {
        ui.label("Choose Apply update from ADB in recovery, then enter the update ZIP path.");
        ui.add(
            TextEdit::singleline(&mut self.native.package)
                .hint_text("Update ZIP path")
                .desired_width(480.),
        );
        let serial = self
            .devices
            .iter()
            .find(|device| {
                Some(&device.serial) == self.selected.as_ref() && device.state == "sideload"
            })
            .map(|device| device.serial.clone());
        if ui
            .add_enabled_ui(serial.is_some() && !self.busy, |ui| {
                visual::button(ui, Icon::Install, "Send update ZIP")
            })
            .inner
            .clicked()
        {
            if let Some(serial) = serial {
                let path = self.native.package.trim().to_owned();
                if PathBuf::from(&path).is_file() && path.to_lowercase().ends_with(".zip") {
                    self.act_for(ui.ctx(), serial, move |adb, serial| {
                        adb.text(Some(serial), &["sideload", &path])
                            .map(|output| ResultData::ToolOutput("flash", output))
                    });
                } else {
                    self.status = Some(("Choose an existing ZIP file.".into(), true));
                }
            }
        }
        #[cfg(target_os = "linux")]
        if visual::button(ui, Icon::Bolt, "Samsung firmware flashing").clicked() {
            self.open_classic("flash");
        }
        self.output(ui, "flash", "");
    }

    fn power_page(&mut self, ui: &mut Ui) {
        ui.horizontal_wrapped(|ui| {
            for (label, mode) in [
                ("Restart", ""),
                ("Recovery", "recovery"),
                ("Bootloader", "bootloader"),
                ("Download mode", "download"),
            ] {
                if self.tool_button(ui, Icon::Power, label) {
                    self.native.reboot = Some((label, mode));
                }
            }
        });
        if let Some((label, mode)) = self.native.reboot {
            ui.label(format!("{label} the selected device?"));
            ui.horizontal(|ui| {
                if self.tool_button(ui, Icon::Check, "Confirm") {
                    self.native.reboot = None;
                    self.act(ui.ctx(), move |adb, serial| {
                        let args = if mode.is_empty() {
                            vec!["reboot"]
                        } else {
                            vec!["reboot", mode]
                        };
                        adb.text(Some(serial), &args)
                            .map(|_| ResultData::Message(format!("{label} requested.")))
                    });
                }
                if ui.button("Cancel").clicked() {
                    self.native.reboot = None;
                }
            });
        }
        self.show_connection_hint(ui);
    }

    fn logcat_page(&mut self, ui: &mut Ui) {
        ui.add(
            TextEdit::singleline(&mut self.native.filter)
                .hint_text("Filter log lines")
                .desired_width(320.),
        );
        ui.checkbox(&mut self.native.live_logs, "Auto-refresh logs");
        let refresh = self.tool_button(ui, Icon::Refresh, "Refresh logs");
        if refresh
            || (self.native.live_logs
                && !self.busy
                && self.serial().is_some()
                && self
                    .native
                    .last_log
                    .is_none_or(|at| at.elapsed() >= std::time::Duration::from_secs(2)))
        {
            self.native.last_log = Some(std::time::Instant::now());
            self.act(ui.ctx(), |adb, serial| {
                adb.text(Some(serial), &["logcat", "-d", "-t", "400"])
                    .map(|output| ResultData::ToolOutput("logcat", output))
            });
        }
        self.show_connection_hint(ui);
        self.output(ui, "logcat", self.native.filter.trim());
    }

    fn wireless_page(&mut self, ui: &mut Ui) {
        ui.label("Use the address shown in Android’s Wireless debugging settings.");
        ui.add(
            TextEdit::singleline(&mut self.native.host)
                .hint_text("IP address:port")
                .desired_width(320.),
        );
        ui.add(
            TextEdit::singleline(&mut self.native.pin)
                .password(true)
                .hint_text("Pairing code")
                .desired_width(175.),
        );
        let address = self
            .native
            .host
            .trim()
            .parse::<std::net::SocketAddr>()
            .ok()
            .filter(|addr| addr.port() != 0);
        ui.horizontal(|ui| {
            for (label, verb) in [
                ("Connect", "connect"),
                ("Pair", "pair"),
                ("Disconnect", "disconnect"),
            ] {
                if ui
                    .add_enabled_ui(!self.busy && address.is_some(), |ui| {
                        visual::button(ui, Icon::Wifi, label)
                    })
                    .inner
                    .clicked()
                {
                    let code = self.native.pin.trim().to_owned();
                    if verb == "pair"
                        && !(code.len() == 6 && code.bytes().all(|byte| byte.is_ascii_digit()))
                    {
                        self.status = Some((
                            "Enter the six-digit pairing code shown on the phone.".into(),
                            true,
                        ));
                        continue;
                    }
                    let address = address.expect("validated address").to_string();
                    let current = self.selected.clone().unwrap_or_default();
                    self.act_for(ui.ctx(), current, move |adb, _| {
                        let args = if verb == "pair" {
                            vec![verb, &address, &code]
                        } else {
                            vec![verb, &address]
                        };
                        adb.text(None, &args)
                            .map(|output| ResultData::ToolOutput("wireless", output))
                    });
                    if verb == "pair" {
                        self.native.pin.clear();
                    }
                }
            }
        });
        self.output(ui, "wireless", "");
    }

    fn terminal_page(&mut self, ui: &mut Ui) {
        ui.label("Run a command on the selected Android device through ADB shell.");
        let input = ui.add(
            TextEdit::singleline(&mut self.native.terminal)
                .hint_text("Android shell command")
                .desired_width(520.),
        );
        if self.tool_button(ui, Icon::Terminal, "Run command")
            || (input.lost_focus() && ui.input(|input| input.key_pressed(egui::Key::Enter)))
        {
            let command = self.native.terminal.trim().to_owned();
            if !command.is_empty() {
                self.act(ui.ctx(), move |adb, serial| {
                    adb.text(Some(serial), &["shell", &command])
                        .map(|output| ResultData::ToolOutput("terminal", output))
                });
            }
        }
        self.show_connection_hint(ui);
        self.output(ui, "terminal", "");
        if visual::button(ui, Icon::Terminal, "Open full terminal").clicked() {
            self.open_classic("terminal");
        }
    }

    fn pixel_page(&mut self, ui: &mut Ui) {
        let colors = [
            ("White", egui::Color32::WHITE),
            ("Black", egui::Color32::BLACK),
            ("Red", egui::Color32::RED),
            ("Green", egui::Color32::GREEN),
            ("Blue", egui::Color32::BLUE),
        ];
        ui.horizontal_wrapped(|ui| {
            for (index, (label, _)) in colors.iter().enumerate() {
                ui.selectable_value(&mut self.native.color, index, *label);
            }
        });
        let (rect, response) =
            ui.allocate_exact_size(egui::vec2(ui.available_width(), 275.), egui::Sense::drag());
        ui.painter()
            .rect_filled(rect, 5, colors[self.native.color].1);
        if let Some(pos) = response
            .interact_pointer_pos()
            .filter(|point| rect.contains(*point))
        {
            let ink = if self.native.color == 1 {
                egui::Color32::WHITE
            } else {
                egui::Color32::BLACK
            };
            ui.painter()
                .circle_stroke(pos, 9., egui::Stroke::new(2_f32, ink));
        }
        ui.label("Choose a color to inspect the display, or drag across the card to test pointer tracking.");
    }

    fn about_page(&mut self, ui: &mut Ui) {
        let mut report = format!(
            "Aurora Toolkit Desktop {VERSION}\n{} · {}\n",
            std::env::consts::OS,
            std::env::consts::ARCH
        );
        if let Some(device) = self
            .devices
            .iter()
            .find(|device| Some(&device.serial) == self.selected.as_ref())
        {
            report.push_str(&format!(
                "{} · {} ({})",
                device.model, device.serial, device.state
            ));
        } else {
            report.push_str("No device selected");
        }
        ui.add(egui::Label::new(&report).selectable(true));
        if visual::button(ui, Icon::Info, "Copy connection report").clicked() {
            ui.ctx().copy_text(report);
        }
    }

    pub fn show_connection_hint(&self, ui: &mut Ui) {
        if self.serial().is_none() {
            ui.label(
                self.scan_error
                    .as_deref()
                    .unwrap_or(if self.selected.is_some() {
                        "Unlock the device and approve the USB debugging prompt if shown."
                    } else {
                        "Connect an Android device with USB debugging enabled."
                    }),
            );
        }
    }
}

fn valid_imei(imei: &str) -> bool {
    imei.len() == 15
        && imei.bytes().all(|byte| byte.is_ascii_digit())
        && imei
            .bytes()
            .enumerate()
            .map(|(index, byte)| {
                let digit = byte - b'0';
                let value = if index % 2 == 1 { digit * 2 } else { digit };
                if value > 9 {
                    value - 9
                } else {
                    value
                }
            })
            .map(u16::from)
            .sum::<u16>()
            % 10
            == 0
}
