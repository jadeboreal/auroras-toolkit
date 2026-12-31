use std::{
    env, fs,
    path::{Path, PathBuf},
    process::{Command, Output, Stdio},
};

pub const STORAGE: &str = "/sdcard";

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Device {
    pub serial: String,
    pub model: String,
    pub state: String,
}

#[derive(Clone)]
pub struct Adb(pub PathBuf);

#[derive(Debug, PartialEq, Eq)]
pub struct Entry {
    pub path: String,
    pub directory: bool,
}

impl Entry {
    pub fn name(&self) -> &str {
        self.path.rsplit('/').next().unwrap_or(&self.path)
    }
}

pub fn command(path: impl AsRef<std::ffi::OsStr>) -> Command {
    let mut command = Command::new(path);
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        command.creation_flags(0x08000000);
    }
    command.stdin(Stdio::null());
    command
}

impl Adb {
    pub fn discover() -> Self {
        let name = if cfg!(windows) { "adb.exe" } else { "adb" };
        let candidate = env::var_os("AURORA_ADB")
            .map(PathBuf::from)
            .or_else(|| {
                let parent = env::current_exe().ok()?.parent()?.to_path_buf();
                [parent.join(name), parent.join("platform-tools").join(name)]
                    .into_iter()
                    .find(|path| path.is_file())
            })
            .or_else(|| {
                ["ANDROID_HOME", "ANDROID_SDK_ROOT"]
                    .into_iter()
                    .find_map(|key| {
                        let path = PathBuf::from(env::var_os(key)?)
                            .join("platform-tools")
                            .join(name);
                        path.is_file().then_some(path)
                    })
            })
            .or_else(|| {
                let base = PathBuf::from(env::var_os(if cfg!(windows) {
                    "LOCALAPPDATA"
                } else {
                    "HOME"
                })?);
                let path = base
                    .join("Android")
                    .join("Sdk")
                    .join("platform-tools")
                    .join(name);
                path.is_file().then_some(path)
            });
        Self(candidate.unwrap_or_else(|| name.into()))
    }

    fn run(&self, serial: Option<&str>, args: &[&str]) -> Result<Output, String> {
        let mut process = command(&self.0);
        if let Some(serial) = serial {
            process.args(["-s", serial]);
        }
        let output = process.args(args).output().map_err(|error| {
            format!(
                "Could not start ADB ({error}). Install Android Platform Tools or set AURORA_ADB."
            )
        })?;
        if output.status.success() {
            Ok(output)
        } else {
            let details = if output.stderr.is_empty() {
                &output.stdout
            } else {
                &output.stderr
            };
            let details = String::from_utf8_lossy(details);
            Err(if details.trim().is_empty() {
                format!("ADB exited with {}.", output.status)
            } else {
                details.trim().to_owned()
            })
        }
    }

    pub fn text(&self, serial: Option<&str>, args: &[&str]) -> Result<String, String> {
        Ok(String::from_utf8_lossy(&self.run(serial, args)?.stdout)
            .trim()
            .to_owned())
    }

    pub fn devices(&self) -> Result<Vec<Device>, String> {
        self.text(None, &["devices", "-l"])
            .map(|output| parse_devices(&output))
    }

    pub fn overview(&self, serial: &str) -> Result<Vec<(&'static str, String)>, String> {
        let properties = self.text(Some(serial), &["shell", "getprop"])?;
        let rows = [
            ("Manufacturer", "ro.product.manufacturer"),
            ("Model", "ro.product.model"),
            ("Android", "ro.build.version.release"),
            ("Security patch", "ro.build.version.security_patch"),
            ("CPU architecture", "ro.product.cpu.abilist"),
            ("Build", "ro.build.display.id"),
        ];
        let mut values: Vec<_> = rows
            .into_iter()
            .map(|(label, key)| {
                let prefix = format!("[{key}]: [");
                let value = properties
                    .lines()
                    .find_map(|line| line.strip_prefix(&prefix)?.strip_suffix(']'));
                (label, value.unwrap_or("Unavailable").to_owned())
            })
            .collect();
        let battery = self.text(Some(serial), &["shell", "dumpsys", "battery"]);
        if let Ok(output) = battery {
            if let Some(level) = output
                .lines()
                .find_map(|line| line.trim().strip_prefix("level: "))
            {
                values.push(("Battery", format!("{level}%")));
            }
        }
        Ok(values)
    }

    pub fn files(&self, serial: &str, directory: &str) -> Result<Vec<Entry>, String> {
        let path = shell_quote(directory);
        let script = format!(
            "cd {path} || exit 1; for p in ./* ./.[!.]* ./..?*; do +             if [ -d \"$p\" ]; then printf 'd%s\\0' \"$p\"; +             elif [ -e \"$p\" ]; then printf 'f%s\\0' \"$p\"; fi; done"
        );
        let output = self.run(Some(serial), &["shell", "-T", &script])?;
        parse_files(directory, &output.stdout)
    }

    pub fn download(
        &self,
        serial: &str,
        remote: &str,
        destination: &Path,
    ) -> Result<String, String> {
        let target = destination
            .to_str()
            .ok_or("Choose a folder with a Unicode path.")?;
        let name = remote
            .rsplit('/')
            .next()
            .ok_or("The device file has no name.")?;
        validate_local_name(name)?;
        if destination.join(name).exists() {
            return Err("That file already exists in the destination folder.".into());
        }
        self.text(Some(serial), &["pull", remote, target])
    }

    pub fn upload(&self, serial: &str, source: &Path, directory: &str) -> Result<String, String> {
        let local = source
            .to_str()
            .ok_or("Choose a file with a Unicode path.")?;
        let name = source
            .file_name()
            .and_then(|name| name.to_str())
            .ok_or("The file has no name.")?;
        let destination = format!("{directory}/{name}");
        let quoted = shell_quote(&destination);
        let available = format!("if [ -e {quoted} ] || [ -L {quoted} ]; then echo exists; fi");
        if self.text(Some(serial), &["shell", &available])? == "exists" {
            return Err("That file already exists on the device.".into());
        }
        self.text(Some(serial), &["push", local, &destination])
    }

    pub fn apps(&self, serial: &str, system: bool) -> Result<Vec<String>, String> {
        let output = self.text(
            Some(serial),
            &[
                "shell",
                "pm",
                "list",
                "packages",
                if system { "-s" } else { "-3" },
            ],
        )?;
        let mut packages: Vec<_> = output
            .lines()
            .filter_map(|line| line.strip_prefix("package:"))
            .map(str::to_owned)
            .collect();
        packages.sort();
        Ok(packages)
    }

    pub fn install(&self, serial: &str, apk: &Path, downgrade: bool) -> Result<String, String> {
        let path = apk.to_str().ok_or("Choose an APK with a Unicode path.")?;
        let mut args = vec!["install", "-r"];
        if downgrade {
            args.push("-d");
        }
        args.push(path);
        self.text(Some(serial), &args)
    }

    pub fn screenshot(&self, serial: &str, destination: &Path) -> Result<String, String> {
        use std::{fs::OpenOptions, io::Write};
        let bytes = self
            .run(Some(serial), &["exec-out", "screencap", "-p"])?
            .stdout;
        if !bytes.starts_with(b"\x89PNG\r\n\x1a\n") {
            return Err("The device did not return a PNG screenshot.".into());
        }
        let mut file = OpenOptions::new()
            .write(true)
            .create_new(true)
            .open(destination)
            .map_err(|error| format!("Could not create screenshot ({error})."))?;
        if let Err(error) = file.write_all(&bytes) {
            drop(file);
            let _ = fs::remove_file(destination);
            return Err(format!("Could not save screenshot ({error})."));
        }
        Ok(format!("Screenshot saved to {}", destination.display()))
    }
}

fn parse_devices(output: &str) -> Vec<Device> {
    output
        .lines()
        .filter_map(|line| {
            let mut fields = line.split_whitespace();
            let serial = fields.next()?;
            let state = fields.next()?;
            if line.starts_with("List of devices") || serial.starts_with('*') {
                return None;
            }
            let model = fields
                .find_map(|field| field.strip_prefix("model:"))
                .map(|name| name.replace('_', " "))
                .unwrap_or_else(|| serial.to_owned());
            Some(Device {
                serial: serial.into(),
                model,
                state: state.into(),
            })
        })
        .collect()
}

fn parse_files(parent: &str, data: &[u8]) -> Result<Vec<Entry>, String> {
    let mut entries = Vec::new();
    for record in data
        .split(|byte| *byte == 0)
        .filter(|record| !record.is_empty())
    {
        let Ok(record) = std::str::from_utf8(record) else {
            continue;
        };
        let directory = record.starts_with("d./");
        let name = record
            .strip_prefix("d./")
            .or_else(|| record.strip_prefix("f./"))
            .ok_or("Unexpected response from the device file browser.")?;
        if name.is_empty() || name.contains('/') || matches!(name, "." | "..") {
            return Err("The device returned an invalid file name.".into());
        }
        entries.push(Entry {
            path: format!("{parent}/{name}"),
            directory,
        });
    }
    entries.sort_by(|left, right| {
        right
            .directory
            .cmp(&left.directory)
            .then_with(|| left.name().to_lowercase().cmp(&right.name().to_lowercase()))
    });
    Ok(entries)
}

fn validate_local_name(name: &str) -> Result<(), String> {
    let mut components = Path::new(name).components();
    if !matches!(components.next(), Some(std::path::Component::Normal(_)))
        || components.next().is_some()
    {
        return Err("The device file name cannot be saved on this computer.".into());
    }
    if cfg!(windows) {
        let base = name.split('.').next().unwrap_or("").to_ascii_uppercase();
        let reserved = matches!(base.as_str(), "CON" | "PRN" | "AUX" | "NUL")
            || (base.len() == 4
                && (base.starts_with("COM") || base.starts_with("LPT"))
                && base.as_bytes()[3].is_ascii_digit());
        if reserved
            || name.ends_with(['.', ' '])
            || name.contains([':', '*', '?', '"', '<', '>', '|', '\\'])
        {
            return Err("The device file name is invalid on Windows.".into());
        }
    }
    Ok(())
}

fn shell_quote(value: &str) -> String {
    format!("'{}'", value.replace('\'', "'\\''"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn preserves_device_identity_and_authorization_state() {
        let devices = parse_devices("List of devices attached\nusb3 device model:Pixel_7\nemulator-5554 offline\nusb2 unauthorized usb:1-2");
        assert_eq!(devices.len(), 3);
        assert_eq!(devices[0].model, "Pixel 7");
        assert_eq!(devices[1].state, "offline");
        assert_eq!(devices[2].state, "unauthorized");
    }

    #[test]
    fn reads_null_delimited_names_and_rejects_traversal() {
        let entries = parse_files(STORAGE, b"f./a file\0d./.hidden\0f./two\nlines\0").unwrap();
        assert_eq!(entries[0].name(), ".hidden");
        assert_eq!(entries[2].name(), "two\nlines");
        assert!(parse_files(STORAGE, b"f./../escape\0").is_err());
        assert!(validate_local_name("../escape").is_err());
        assert_eq!(shell_quote("it's a file"), "'it'\\''s a file'");
    }
}
