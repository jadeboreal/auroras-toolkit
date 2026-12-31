"""Per-user installation and portable profile selection for the Linux bundle."""
import os
import shutil
import tempfile
from pathlib import Path

from PySide6.QtCore import Qt
from PySide6.QtGui import QPixmap
from PySide6.QtWidgets import QDialog, QFrame, QHBoxLayout, QLabel, QMessageBox, QPushButton, QVBoxLayout


APP_NAME = "Toolkit"


def installed_path():
    return Path.home() / ".local/bin/Toolkit"


def portable_path(executable):
    return executable.parent / "Toolkit Data"


def desktop_files():
    data = Path(os.environ.get("XDG_DATA_HOME") or Path.home() / ".local/share")
    artwork = data / "icons/toolkit-mint.png"
    launcher = data / "applications/toolkit.desktop"
    return artwork, launcher


def desktop_command(target):
    command = str(target).replace("%", "%%")
    for char in ('\\', '"', '$', chr(96)):
        command = command.replace(char, '\\' + char)
    command = command.replace('\\', '\\\\')
    return command


def install(executable, icon):
    target = installed_path()
    artwork, launcher = desktop_files()
    command = desktop_command(target)
    entry = f"""[Desktop Entry]
Type=Application
Name={APP_NAME}
Exec="{command}"
Icon={artwork}
Categories=Utility;
Terminal=false
Actions=Uninstall;

[Desktop Action Uninstall]
Name=Uninstall {APP_NAME}
Exec="{command}" --uninstall
"""
    # Stage each file on its destination filesystem. Publish the launcher last.
    pending = []
    try:
        for destination, source, mode in ((artwork, icon, 0o644), (target, executable, 0o755),
                                          (launcher, None, 0o644)):
            destination.parent.mkdir(parents=True, exist_ok=True)
            with tempfile.NamedTemporaryFile(dir=destination.parent, delete=False) as temp:
                staged = Path(temp.name)
                pending.append((staged, destination))
                if source:
                    with source.open("rb") as stream:
                        shutil.copyfileobj(stream, temp)
                else:
                    temp.write(entry.encode())
                os.fchmod(temp.fileno(), mode)
        for staged, destination in pending:
            staged.replace(destination)
    finally:
        for staged, _ in pending:
            staged.unlink(missing_ok=True)


class SetupDialog(QDialog):
    def __init__(self, icon, parent=None, removing=False):
        super().__init__(parent)
        self.setWindowTitle(f"Uninstall {APP_NAME}" if removing else f"{APP_NAME} setup")
        self.setFixedWidth(480)
        self.setObjectName("setup")
        self.setStyleSheet("""
            QDialog#setup { background: #111420; }
            QFrame#choice { background: #1A2031; border: 1px solid #33415E; border-radius: 14px; }
            QLabel#headline { color: #F2F8FF; font-size: 23px; font-weight: 700; }
            QLabel#caption { color: #BDD1DF; }
            QLabel#section { color: #9BE9D4; font-size: 16px; font-weight: 600; }
        """)
        layout = QVBoxLayout(self)
        layout.setContentsMargins(24, 24, 24, 20)
        layout.setSpacing(14)
        header = QHBoxLayout()
        logo = QLabel()
        logo.setPixmap(QPixmap(str(icon)).scaled(50, 50, Qt.KeepAspectRatio, Qt.SmoothTransformation))
        header.addWidget(logo)
        title = QLabel(f"Uninstall {APP_NAME}?" if removing else f"Set up {APP_NAME}")
        title.setObjectName("headline")
        header.addWidget(title, 1)
        layout.addLayout(header)
        if removing:
            self.card("Remove for this user", "Removes the installed application, menu entry and launcher icon. Your settings, logs, tools and portable copies will stay on disk.",
                      "Uninstall", self.accept, "danger")
        else:
            verb = "Update" if installed_path().exists() else "Install"
            self.card("Desktop application", f"Open {APP_NAME} from your application menu. Settings are saved in your user account.",
                      verb + " for me", self.accept, "primary")
            self.card("Portable application", "Keep settings and logs in the Toolkit Data folder beside this file. Move both together.",
                      "Keep portable", lambda: self.done(2))
        cancel = QPushButton("Cancel")
        cancel.clicked.connect(self.reject)
        cancel.setDefault(True)
        layout.addWidget(cancel, 0, Qt.AlignRight)

    def card(self, title, description, action, callback, style=None):
        panel = QFrame()
        panel.setObjectName("choice")
        body = QVBoxLayout(panel)
        body.setContentsMargins(18, 16, 18, 16)
        body.setSpacing(10)
        heading = QLabel(title)
        heading.setObjectName("section")
        body.addWidget(heading)
        caption = QLabel(description)
        caption.setWordWrap(True)
        caption.setObjectName("caption")
        body.addWidget(caption)
        button = QPushButton(action)
        if style:
            button.setProperty(style, True)
        button.setAutoDefault(False)
        button.clicked.connect(callback)
        body.addWidget(button)
        self.layout().addWidget(panel)


def uninstall(icon, parent=None):
    target = installed_path()
    if not target.exists():
        QMessageBox.information(parent, APP_NAME, "No installed copy was found for this user.")
        return False
    if SetupDialog(icon, parent, removing=True).exec() != QDialog.Accepted:
        return False
    artwork, launcher = desktop_files()
    try:
        if launcher.exists():
            lines = launcher.read_text().splitlines()
            if not any(line in (f'Exec="{desktop_command(target)}"', f"Exec={target}") for line in lines):
                raise OSError("The menu entry points to a different program. Check " + str(launcher))
        launcher.unlink(missing_ok=True)
        artwork.unlink(missing_ok=True)
        target.unlink()
    except (OSError, UnicodeError) as exc:
        QMessageBox.warning(parent, APP_NAME, f"Could not finish uninstalling. {exc}")
        return False
    QMessageBox.information(parent, APP_NAME, f"{APP_NAME} was uninstalled. Your settings were kept.")
    return True


def choose_profile(executable, icon, standard, force=False):
    if executable == installed_path():
        return standard
    portable = portable_path(executable)
    marker = portable / ".portable"
    while True:
        try:
            if force or not marker.is_file():
                choice = SetupDialog(icon).exec()
                if choice == QDialog.Accepted:
                    install(executable, icon)
                    QMessageBox.information(None, APP_NAME, f"{APP_NAME} is installed. Open it from your application menu next time.")
                    return standard
                if choice != 2:
                    return None
            portable.mkdir(exist_ok=True)
            with tempfile.NamedTemporaryFile(dir=portable):
                pass
            marker.touch()
            return portable
        except OSError as exc:
            QMessageBox.warning(None, f"{APP_NAME} setup", f"{exc}\n\nChoose another mode or move {APP_NAME} to a writable folder.")
            force = True
