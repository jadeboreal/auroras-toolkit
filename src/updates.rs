use aurora_toolkit_desktop::device::command;
use semver::Version;
use serde_json::Value;
use std::{env, path::PathBuf};

const REPOSITORY: &str = "jadeboreal/auroras-toolkit";

pub struct Update {
    pub version: String,
    pub download_url: String,
    pub release_url: String,
}

pub fn check(portable: bool) -> Result<Option<Update>, String> {
    let current = Version::parse(env!("CARGO_PKG_VERSION")).map_err(|error| error.to_string())?;
    let (platform, target) = match (env::consts::OS, env::consts::ARCH) {
        ("windows", arch @ ("x86" | "x86_64")) => ("windows", arch),
        ("windows", "aarch64") => ("windows", "arm64"),
        ("linux", arch @ ("x86" | "x86_64")) => ("linux", arch),
        ("linux", "aarch64") => ("linux", "arm64"),
        ("linux", "arm") => ("linux", "armv7"),
        ("linux", "powerpc64") if cfg!(target_endian = "little") => ("linux", "powerpc64le"),
        _ => return Err("There is no published build for this platform.".into()),
    };
    let curl = if cfg!(windows) {
        env::var_os("SystemRoot")
            .map(PathBuf::from)
            .map(|root| {
                let native = root.join("Sysnative/curl.exe");
                if cfg!(target_pointer_width = "32") && native.is_file() {
                    native
                } else {
                    root.join("System32/curl.exe")
                }
            })
            .unwrap_or_else(|| "curl.exe".into())
    } else {
        "curl".into()
    };
    let mut newest = None;
    let mut page = 1;
    loop {
        let url =
            format!("https://api.github.com/repos/{REPOSITORY}/releases?per_page=100&page={page}");
        let output = command(&curl)
            .args([
                "--disable",
                "--fail",
                "--silent",
                "--show-error",
                "--max-time",
                "12",
                "--user-agent",
                "Aurora-Toolkit-Desktop",
                "--header",
                "Accept: application/vnd.github+json",
                &url,
            ])
            .output()
            .map_err(|error| format!("Could not start curl: {error}"))?;
        if !output.status.success() {
            return Err(format!(
                "Could not reach GitHub. {}",
                String::from_utf8_lossy(&output.stderr).trim()
            ));
        }
        let releases: Vec<Value> = serde_json::from_slice(&output.stdout)
            .map_err(|_| "GitHub returned an unreadable release list.".to_owned())?;
        if let Some((version, update)) =
            newest_update(&releases, &current, platform, target, portable)
        {
            if newest.as_ref().is_none_or(|(best, _)| version > *best) {
                newest = Some((version, update));
            }
        }
        if releases.len() < 100 {
            return Ok(newest.map(|(_, update)| update));
        }
        page += 1;
    }
}

fn newest_update(
    releases: &[Value],
    current: &Version,
    platform: &str,
    arch: &str,
    portable: bool,
) -> Option<(Version, Update)> {
    releases
        .iter()
        .filter_map(|release| {
            if release["draft"].as_bool() == Some(true) {
                return None;
            }
            let tag = release["tag_name"].as_str()?;
            let version_text = tag.strip_prefix("desktop-v")?;
            let (core, prerelease) = version_text.split_once('-').unwrap_or((version_text, ""));
            let core = if core.matches('.').count() == 1 {
                format!("{core}.0")
            } else {
                core.to_owned()
            };
            let version = Version::parse(&if prerelease.is_empty() {
                core
            } else {
                format!("{core}-{prerelease}")
            })
            .ok()?;
            if &version <= current {
                return None;
            }
            let mode = match (platform, portable) {
                ("windows", true) => "-portable",
                ("windows", false) => "-setup",
                _ => "",
            };
            let package =
                format!("aurora-toolkit-desktop-v{version_text}-{platform}-{arch}{mode}.zip");
            let available = release["assets"].as_array()?.iter().any(|asset| {
                asset["name"].as_str() == Some(package.as_str())
                    && asset["state"].as_str() == Some("uploaded")
            });
            if !available {
                return None;
            }
            let root = format!("https://github.com/{REPOSITORY}/releases");
            Some((
                version,
                Update {
                    version: format!("v{version_text}"),
                    download_url: format!("{root}/download/{tag}/{package}"),
                    release_url: format!("{root}/tag/{tag}"),
                },
            ))
        })
        .max_by(|(left, _), (right, _)| left.cmp(right))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn update_check_selects_newer_desktop_zip_for_the_install_mode() {
        let release = |tag: &str, file: &str| {
            json!({
                "tag_name": tag,
                "assets": [{"name": file, "state": "uploaded"}]
            })
        };
        let releases = [
            release("v3", "Toolkit.apk"),
            release(
                "desktop-v1.0-beta.12",
                "aurora-toolkit-desktop-v1.0-beta.12-windows-x86_64-portable.zip",
            ),
            release(
                "desktop-v1.0-beta.10",
                "aurora-toolkit-desktop-v1.0-beta.10-windows-x86_64-setup.zip",
            ),
            release(
                "desktop-v1.0-beta.3",
                "aurora-toolkit-desktop-v1.0-beta.3-windows-x86_64-setup.zip",
            ),
        ];
        let current = Version::parse("1.0.0-beta.2").unwrap();
        let (_, installed) =
            newest_update(&releases, &current, "windows", "x86_64", false).unwrap();
        assert_eq!(installed.version, "v1.0-beta.10");
        assert!(installed.download_url.ends_with("-setup.zip"));
        let (_, portable) = newest_update(&releases, &current, "windows", "x86_64", true).unwrap();
        assert_eq!(portable.version, "v1.0-beta.12");
        assert!(newest_update(&releases, &current, "linux", "x86_64", false).is_none());
    }
}
