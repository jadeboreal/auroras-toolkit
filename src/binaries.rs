use crate::{device::command, preferences};
use std::{
    fs, io,
    path::{Path, PathBuf},
};

pub const NAMES: [&str; 4] = ["adb", "fastboot", "scrcpy", "odin4"];
pub const COUNT: usize = if cfg!(target_os = "linux") { 4 } else { 3 };

#[derive(Default)]
pub struct Binaries(pub [String; 4]);

impl Binaries {
    pub fn load(folder: Option<&Path>) -> Self {
        let mut result = Self::default();
        if let Some(text) = config(folder).and_then(|path| fs::read_to_string(path).ok()) {
            for line in text.lines() {
                if let Some((key, value)) = line.split_once('=') {
                    if let Some(index) = NAMES.iter().position(|name| *name == key) {
                        result.0[index] = value.to_owned();
                    }
                }
            }
        }
        result
    }

    pub fn save(&self, folder: Option<&Path>) -> io::Result<()> {
        let path = config(folder).ok_or_else(|| io::Error::other("No Toolkit settings folder"))?;
        fs::create_dir_all(path.parent().expect("configuration parent"))?;
        let text = NAMES
            .iter()
            .zip(&self.0)
            .map(|(key, value)| format!("{key}={}\n", value.trim()))
            .collect::<String>();
        fs::write(path, text)
    }

    pub fn executable(&self, index: usize, folder: Option<&Path>) -> PathBuf {
        let value = self.0[index].trim();
        if !value.is_empty() {
            return PathBuf::from(value);
        }
        if index == 0 {
            return crate::device::Adb::discover().0;
        }
        let name = NAMES[index];
        let file = if cfg!(windows) {
            format!("{name}.exe")
        } else {
            name.to_owned()
        };
        let bundle = match index {
            1 => "platform-tools",
            2 => "scrcpy",
            _ => "odin4",
        };
        folder
            .map(|folder| folder.join(bundle).join(&file))
            .filter(|path| path.is_file())
            .unwrap_or_else(|| PathBuf::from(file))
    }
}

fn config(folder: Option<&Path>) -> Option<PathBuf> {
    Some(preferences::path(folder)?.with_file_name("binaries.conf"))
}

pub fn browse() -> io::Result<Option<String>> {
    let process = if cfg!(windows) {
        let mut process = command("powershell.exe");
        process.args(["-NoProfile", "-STA", "-Command",
            "Add-Type -AssemblyName System.Windows.Forms; $d=New-Object Windows.Forms.OpenFileDialog; $d.Title='Choose a Toolkit executable'; $d.Filter='Programs (*.exe)|*.exe|All files (*.*)|*.*'; if($d.ShowDialog() -eq 'OK'){[Console]::OutputEncoding=[Text.UTF8Encoding]::new(); [Console]::WriteLine($d.FileName)}"]);
        process
    } else {
        let mut process = command("zenity");
        process.args(["--file-selection", "--title=Choose a Toolkit executable"]);
        process
    };
    let result = {
        let mut process = process;
        process.output()?
    };
    let value = String::from_utf8_lossy(&result.stdout).trim().to_owned();
    Ok((result.status.success() && !value.is_empty()).then_some(value))
}
