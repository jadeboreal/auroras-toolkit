import argparse
import hashlib
import toolkit_setup
import platform
import base64
import html
import json
import os
import posixpath
import re
import shlex
import shutil
import subprocess
import sys
import threading
import time
import traceback
from datetime import datetime
from functools import cache
from pathlib import Path
from string import Template

if os.name == "nt" and "--console" not in sys.argv and not os.environ.get("TOOLKIT_CHILD"):
    _exe = Path(sys.executable)
    _pyw = _exe.with_name("pythonw.exe")
    if _exe.name.lower() == "python.exe" and _pyw.exists():
        subprocess.Popen(
            [str(_pyw), os.path.abspath(__file__)] + sys.argv[1:],
            env=dict(os.environ, TOOLKIT_CHILD="1"),
            creationflags=0x00000008,
            close_fds=True,
        )
        sys.exit(0)

from PySide6.QtSvg import QSvgRenderer
from PySide6.QtCore import QVariantAnimation, QSize, QObject, QPointF, QProcess, QRectF, Qt, QTimer, QUrl, Signal, Slot
from PySide6.QtGui import (
    QColor,
    QRegion,
    QDesktopServices,
    QFontDatabase,
    QGuiApplication,
    QIcon,
    QImage,
    QInputDevice,
    QLinearGradient,
    QKeySequence,
    QPainter,
    QPalette,
    QPen,
    QPainterPath,
    QPolygonF,
    QPixmap,
    QShortcut,
    QTransform,
)
from PySide6.QtWidgets import (
    QAbstractItemView,
    QApplication,
    QCheckBox,
    QComboBox,
    QListView,
    QStyledItemDelegate,
    QFileDialog,
    QFrame,
    QGridLayout,
    QHBoxLayout,
    QHeaderView,
    QLabel,
    QLineEdit,
    QListWidget,
    QListWidgetItem,
    QMainWindow,
    QMenu,
    QMessageBox,
    QPlainTextEdit,
    QPushButton,
    QScrollArea,
    QSlider,
    QSpinBox,
    QStackedWidget,
    QTableWidget,
    QTableWidgetItem,
    QVBoxLayout,
    QWidget,
)

from PySide6.QtCore import QEasingCurve, QPoint, QParallelAnimationGroup, QPropertyAnimation
from PySide6.QtGui import QTextCursor, QTextFormat
from PySide6.QtWidgets import QButtonGroup, QGraphicsOpacityEffect, QTextEdit
from PySide6.QtNetwork import QNetworkAccessManager, QNetworkReply, QNetworkRequest

APP = toolkit_setup.APP_NAME
VERSION = "1.0-beta.2"
HOME_DIR = Path.home() / ".auroratoolkit"
SETTINGS_FILE = HOME_DIR / "settings.json"
BIN_DIR = HOME_DIR / "bin"
RESOURCES = Path(getattr(sys, "_MEIPASS", Path(__file__).resolve().parent)) / "resources"
EXE = ".exe" if os.name == "nt" else ""
NO_WINDOW = getattr(subprocess, "CREATE_NO_WINDOW", 0)

DEFAULTS = {
    "theme": "Aurora",
    "roundness": 12,
    "card_opacity": 0.78,
    "card_blur": 60,
    "bold": False,
    "page_motion": True,
    "sidebar_collapsed": False,
    "wallpaper": "auto",
    "wallpaper_dim": 0.25,
    "heimdall_path": "",
    "use_heimdall": False,
    "adb_path": "",
    "fastboot_path": "",
    "odin4_path": "",
    "scrcpy_path": "",
    "confirm_dangerous": True,
    "reboot_after_flash": True,
    "validate": False,
    "hide_imei": False,
    "terminal_font": 11,
    "terminal_max_lines": 5000,
    "poll_seconds": 3,
    "screenshot_dir": str(Path.home() / "Pictures"),
    "firmware_dir": str(Path.home() / "Downloads"),
    "update_channel": "Stable",
    "schema": 4,
    "last_target": "",
    "last_wifi": "",
    "geometry": "",
}

THEMES = {
    "Aurora": {
        "link": "#9BE9D4", "btn": "#284A48", "hover": "#30394E", "glow": "#24403F",
        "bg": "#111420", "surf": "25,31,48", "input": "#151A29", "panel": "#1F2639",
        "raised": "#283349", "border": "#394562",
    },
    "Blue": {"link": "#8CE6E0", "btn": "rgba(48,156,165,135)", "hover": "rgba(50,131,151,170)", "glow": "rgba(43,158,162,85)", "bg": "#0F1218", "surf": "12,24,40"},
    "Navy": {"link": "#B6C0FF", "btn": "rgba(64,82,181,128)", "hover": "rgba(90,108,210,165)", "glow": "rgba(92,112,214,95)", "bg": "#0F1218", "surf": "12,24,40"},
    "Nord": {"link": "#A8D5DF", "btn": "rgba(67,76,94,150)", "hover": "rgba(80,92,112,180)", "glow": "rgba(136,192,208,75)", "bg": "#0F1218", "surf": "12,24,40"},
    "Purple": {"link": "#FF80AB", "btn": "rgba(156,39,176,153)", "hover": "rgba(233,30,99,150)", "glow": "rgba(156,39,176,110)", "bg": "#0D0814", "surf": "21,16,30"},
}

QSS = Template("""
* { color: #ECEFF4; font-weight: $weight; }
QToolTip { background: $input; color: #ECEFF4; border: 1px solid rgba(255,255,255,60); }
QScrollArea, QScrollArea > QWidget > QWidget { background: transparent; border: none; }
QLabel { background: transparent; }
#title { font-size: 34px; font-weight: 700; }
#muted { color: #C4D3E3; }
#cardtitle { font-size: 16px; font-weight: 600; color: #F1F5FA; }
#card { background: transparent; border: none; }
#sidebar { background: transparent; border: none; }
#brand { font-size: 21px; font-weight: 700; color: #F1F7FC; }
#nav { background: transparent; border: none; outline: none; padding: 0 8px; }
#nav::item { padding: 6px 10px; margin: 1px 0; border-radius: 8px; border: 1px solid transparent; }
#nav::item:hover { background: rgba(215,230,255,20); }
#nav::item:selected { background: $glow; color: $link; font-weight: 600; border-color: $btn; }
#nav:focus::item:selected { border-color: $link; }
QMenu { background: $input; color: #ECEFF4; border: 1px solid $border; border-radius: 10px; padding: 6px; }
QMenu::separator { height: 1px; background: $border; margin: 4px 8px; }
QMenu::item:disabled { color: #A7BAC8; }
QMenu::item:checked { color: $link; }
QMenu::item { padding: 7px 16px; border-radius: 5px; }
QMenu::item:selected { background: $glow; color: $link; }
QPushButton { background: $raised; border: 1px solid $border; border-radius: ${r2}px; padding: 7px 14px; }
QPushButton:hover { background: $hover; }
QPushButton:pressed { background: $btn; }
QPushButton:checked { background: $btn; border-color: $link; }
QPushButton:disabled { color: #6B7385; background: rgba(255,255,255,10); border-color: rgba(255,255,255,20); }
QPushButton[primary="true"] { background: $link; color: #101824; font-weight: 600; border-color: $link; }
QPushButton[primary="true"]:hover { background: #E4F1FF; }
QPushButton[danger="true"] { background: rgba(179,64,47,170); border-color: rgba(255,142,128,140); }
QPushButton[card="true"] { text-align: left; padding: 14px 16px; background: rgba($surf,$alpha); border-radius: ${r}px; }
QPushButton[card="true"]:hover { background: $glow; border-color: $link; }
QLineEdit, QSpinBox, QComboBox, QPlainTextEdit, QListWidget, QTableWidget {
    background: $field; border: 1px solid rgba(187,217,244,48); border-radius: ${r2}px; padding: 5px 8px;
    selection-background-color: $btn; selection-color: #FFFFFF;
}
QPushButton:focus, QListWidget:focus, QLineEdit:focus, QSpinBox:focus, QComboBox:focus, QPlainTextEdit:focus { border-color: $link; }
QComboBox { background: $input; padding: 7px 32px 7px 11px; }
QComboBox:hover, QComboBox:on { border-color: $link; background: $raised; }
QComboBox::drop-down { subcontrol-origin: border; subcontrol-position: center right; width: 30px; border: none; }
QComboBox::down-arrow { image: url("$chevron"); width: 16px; height: 16px; }
QComboBox QAbstractItemView {
    background: $input; color: #ECEFF4; border: 1px solid $border;
    border-radius: 8px; padding: 4px; outline: none; selection-background-color: $glow;
}
QComboBox QAbstractItemView::item { padding: 7px 10px; border-radius: 5px; }
QComboBox QAbstractItemView::item:selected { color: $link; background: $glow; }
QListWidget::item { padding: 5px 6px; border-radius: 6px; }
QListWidget::item:selected, QTableWidget::item:selected { background: $glow; color: #FFFFFF; }
QHeaderView { background: transparent; border: none; }
QHeaderView::section {
    background: $raised; color: $link; border: none;
    padding: 8px 6px; font-weight: 600;
}
QHeaderView::section:horizontal:first { border-top-left-radius: 6px; border-bottom-left-radius: 6px; }
QHeaderView::section:horizontal:last { border-top-right-radius: 6px; border-bottom-right-radius: 6px; }
QCheckBox { spacing: 9px; padding: 2px 0; background: transparent; }
QCheckBox::indicator {
    width: 16px; height: 16px; border-radius: 5px;
    border: 1px solid #819DAF; background: $input;
}
QCheckBox::indicator:hover { border-color: $link; background: #23445B; }
QCheckBox::indicator:checked { background: $link; border-color: $link; image: url("$checkmark"); }
QCheckBox::indicator:checked:hover { background: #D4FAFF; }
QCheckBox::indicator:disabled { background: #253443; border-color: #526373; }
QCheckBox::indicator:checked:disabled { background: #859DAC; }
QCheckBox:disabled { color: #93A5B8; }
QCheckBox:focus { color: $link; text-decoration: underline; }
QTableWidget { gridline-color: rgba(255,255,255,25); }
#log { font-family: monospace; }
QScrollBar:vertical { background: $input; width: 10px; border-radius: 5px; }
QScrollBar:horizontal { background: $input; height: 10px; border-radius: 5px; }
QScrollBar::handle { background: $btn; border: 2px solid $input; border-radius: 5px; }
QScrollBar::handle:vertical { min-height: 32px; }
QScrollBar::handle:horizontal { min-width: 32px; }
QScrollBar::handle:hover, QScrollBar::handle:pressed { background: $link; }
QScrollBar::add-line, QScrollBar::sub-line { width: 0; height: 0; }
QScrollBar::add-page, QScrollBar::sub-page { background: transparent; }
QSlider::groove:horizontal { height: 5px; background: rgba(255,255,255,40); border-radius: 2px; }
QSlider::sub-page:horizontal { background: $link; border-radius: 2px; }
QSlider::handle:horizontal { background: $link; width: 16px; margin: -6px 0; border-radius: 8px; }
""")

TONE = {"good": "#7DDC9B", "warn": "#FFD27A", "bad": "#FF8E80", "neutral": "#C4D3E3"}

IS_LINUX = sys.platform.startswith("linux")

ALL_TOOLS = [
    ("adb", "adb_path", "Talks to phones: install, reboot, shell, files"),
    ("fastboot", "fastboot_path", "Phones in bootloader mode"),
    ("heimdall", "heimdall_path", "Flash a raw Samsung partition image"),
    ("odin4", "odin4_path", "Flashes Samsung firmware in Download mode (Linux build)"),
    ("scrcpy", "scrcpy_path", "Optional: mirrors and controls the phone screen"),
]

SETTINGS = None
BACKDROP = None
DISPATCH = None


class Settings(QObject):
    changed = Signal()

    def __init__(self):
        super().__init__()
        self.data = dict(DEFAULTS)
        try:
            saved = json.loads(SETTINGS_FILE.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            saved = {}
        if not isinstance(saved, dict):
            saved = {}
        self.data.update(saved)
        schema = saved.get("schema", 1)
        if not isinstance(schema, int):
            schema = 1
        if schema < 2:
            self.data["update_channel"] = "Stable"
            if not self.data.get("wallpaper"):
                self.data["wallpaper"] = "auto"
            self.data["schema"] = 2
        if schema < 3:
            self.data.update(wallpaper_dim=0.25)
        if schema < 4:
            if self.data["theme"] == "Blue":
                self.data["theme"] = DEFAULTS["theme"]
            self.data["schema"] = DEFAULTS["schema"]
        self.timer = QTimer(self)
        self.timer.setSingleShot(True)
        self.timer.timeout.connect(self.flush)

    def __getitem__(self, key):
        return self.data.get(key, DEFAULTS.get(key))

    def set(self, key, value):
        if self.data.get(key) == value:
            return
        self.data[key] = value
        self.timer.start(150)

    def flush(self):
        try:
            HOME_DIR.mkdir(parents=True, exist_ok=True)
            SETTINGS_FILE.write_text(json.dumps(self.data, indent=2), encoding="utf-8")
        except OSError:
            pass
        self.changed.emit()

    def reset(self):
        keep = {k: self.data[k] for k in ("geometry", "last_target", "last_wifi")}
        self.data = dict(DEFAULTS)
        self.data.update(keep)
        self.flush()


TOOLS = [t for t in ALL_TOOLS if IS_LINUX or t[0] not in ("odin4", "heimdall")]


def find_tool(name):
    key = next(k for n, k, _ in ALL_TOOLS if n == name)
    custom = SETTINGS[key] if SETTINGS else ""
    if custom and Path(custom).exists():
        return custom
    local = BIN_DIR / (name + EXE)
    if local.exists():
        return str(local)
    return shutil.which(name)


def run_cmd(args, timeout=30):
    try:
        p = subprocess.run(args, capture_output=True, timeout=timeout, creationflags=NO_WINDOW)
        return p.returncode, (p.stdout + p.stderr).decode("utf-8", "replace").strip()
    except FileNotFoundError:
        return 127, "Command not found: " + str(args[0])
    except subprocess.TimeoutExpired:
        return 124, "Timed out"


def run_bytes(args, timeout=30):
    try:
        p = subprocess.run(args, capture_output=True, timeout=timeout, creationflags=NO_WINDOW)
        return p.returncode, p.stdout
    except (FileNotFoundError, subprocess.TimeoutExpired):
        return 1, b""


class Dispatcher(QObject):
    ready = Signal(object, object)

    def __init__(self):
        super().__init__()
        self.ready.connect(self.call)

    @Slot(object, object)
    def call(self, callback, result):
        callback(result)


def background(fn, callback):
    def task():
        try:
            result = fn()
        except Exception as exc:
            result = exc
        DISPATCH.ready.emit(callback, result)

    threading.Thread(target=task, daemon=True).start()


class Stream(QObject):
    line = Signal(str)
    finished = Signal(int)

    def __init__(self, parent=None):
        super().__init__(parent)
        self.proc = QProcess(self)
        self.proc.setProcessChannelMode(QProcess.MergedChannels)
        self.proc.readyReadStandardOutput.connect(self.read)
        self.proc.finished.connect(self.done)
        self.proc.errorOccurred.connect(self.error)
        self.buffer = ""

    def start(self, args):
        self.buffer = ""
        self.proc.start(args[0], [str(a) for a in args[1:]])

    def running(self):
        return self.proc.state() != QProcess.NotRunning

    def stop(self):
        if not self.running():
            return
        if os.name == "nt":
            self.kill()
        else:
            self.proc.terminate()
            QTimer.singleShot(250, self.kill)

    def kill(self):
        if not self.running():
            return
        pid = int(self.proc.processId())
        self.proc.kill()
        if os.name == "nt" and pid:
            subprocess.Popen(
                ["taskkill", "/F", "/T", "/PID", str(pid)],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
                creationflags=NO_WINDOW,
            )

    def read(self):
        self.buffer += bytes(self.proc.readAllStandardOutput()).decode("utf-8", "replace")
        parts = re.split(r"\r\n|\n|\r", self.buffer)
        self.buffer = parts.pop()
        for part in parts:
            if part.strip():
                self.line.emit(part)

    def done(self, code, _status):
        if self.buffer.strip():
            self.line.emit(self.buffer)
        self.buffer = ""
        self.finished.emit(code)

    def error(self, err):
        if err == QProcess.FailedToStart:
            self.line.emit("Failed to start: " + self.proc.program())
            self.finished.emit(127)


class Queue(QObject):
    line = Signal(str)
    finished = Signal(bool)

    def __init__(self, parent=None):
        super().__init__(parent)
        self.jobs = []
        self.active = False
        self.stopped = False
        self.failed = False
        self.stream = Stream(self)
        self.stream.line.connect(self.line)
        self.stream.finished.connect(self.step_done)

    def start(self, jobs):
        if self.active:
            return
        self.jobs = list(jobs)
        self.active = True
        self.stopped = False
        self.failed = False
        self.step()

    def step(self):
        if self.stopped or not self.jobs:
            self.active = False
            self.finished.emit(not self.failed and not self.stopped)
            return
        title, args = self.jobs.pop(0)
        self.line.emit("> " + title)
        self.stream.start(args)

    def step_done(self, code):
        if not self.active:
            return
        if code != 0:
            self.failed = True
            self.line.emit(f"Exit code {code}")
        self.step()

    def stop(self):
        if self.active:
            self.stopped = True
            self.jobs.clear()
            self.stream.stop()
            QTimer.singleShot(1500, self.force_release)

    def force_release(self):
        if self.active and self.stopped:
            self.stream.kill()
            self.active = False
            self.line.emit("Stopped. The process was slow to close. If the phone still shows sideloading, reboot it.")
            self.finished.emit(False)


class Device:
    def __init__(self, serial, state, model, mode):
        self.serial = serial
        self.state = state
        self.model = model
        self.mode = mode

    @property
    def ready(self):
        return self.mode == "fastboot" or self.state in ("device", "recovery", "sideload")

    @property
    def label(self):
        name = (self.model or "").replace("_", " ") or self.serial
        return f"{name}  ·  {self.serial}  ·  {self.mode}" + ("" if self.state == "device" or self.mode == "fastboot" else f"  ({self.state})")

    def key(self):
        return (self.serial, self.state, self.model, self.mode)


def parse_adb_devices(text):
    out = []
    for raw in text.splitlines():
        line = raw.strip()
        if not line or line.startswith(("*", "List of", "adb ")):
            continue
        parts = re.split(r"\s+", line)
        if len(parts) < 2:
            continue
        model = next((p[6:] for p in parts if p.startswith("model:")), None)
        out.append(Device(parts[0], parts[1], model, "adb"))
    return out


def parse_fastboot_devices(text):
    out = []
    for line in text.splitlines():
        parts = line.split()
        if len(parts) >= 2 and parts[1].startswith("fastboot"):
            out.append(Device(parts[0], parts[1], None, "fastboot"))
    return out


class Monitor(QObject):
    changed = Signal(list)

    def __init__(self, settings):
        super().__init__()
        self.settings = settings
        self.devices = []
        self.busy = False
        self.timer = QTimer(self)
        self.timer.timeout.connect(self.refresh)
        settings.changed.connect(self.retime)

    def start(self):
        self.retime()
        self.refresh()

    def retime(self):
        interval = max(1, int(self.settings["poll_seconds"])) * 1000
        if not self.timer.isActive() or self.timer.interval() != interval:
            self.timer.start(interval)

    def refresh(self):
        if self.busy:
            return
        self.busy = True
        background(self.scan, self.scanned)

    def scan(self):
        results = {}

        def worker(key, args, timeout):
            results[key] = run_cmd(args, timeout)[1]

        threads = []
        adb = find_tool("adb")
        fastboot = find_tool("fastboot")
        if adb:
            threads.append(threading.Thread(target=worker, args=("adb", [adb, "devices", "-l"], 10)))
        if fastboot:
            threads.append(threading.Thread(target=worker, args=("fastboot", [fastboot, "devices"], 6)))
        for t in threads:
            t.start()
        for t in threads:
            t.join()
        return parse_adb_devices(results.get("adb", "")) + parse_fastboot_devices(results.get("fastboot", ""))

    def scanned(self, result):
        self.busy = False
        if isinstance(result, Exception):
            result = []
        if [d.key() for d in result] != [d.key() for d in self.devices]:
            self.devices = result
            self.changed.emit(result)


class Context(QObject):
    targetChanged = Signal()

    def __init__(self, settings):
        super().__init__()
        self.settings = settings
        self.monitor = Monitor(settings)
        self.monitor.changed.connect(self.devices_changed)
        self.target = None
        self.initial_serial = None
        self.navigate = lambda key: None

    def devices_changed(self, devices):
        previous = self.target.serial if self.target else None
        by_serial = {d.serial: d for d in devices}
        if previous in by_serial:
            self.target = by_serial[previous]
        else:
            if self.initial_serial is not None:
                self.target = by_serial.get(self.initial_serial)
                self.targetChanged.emit()
                return
            wanted = by_serial.get(self.settings["last_target"])
            ready = [d for d in devices if d.ready]
            self.target = wanted if wanted and wanted.ready else (ready[0] if ready else None)
        self.targetChanged.emit()

    def select(self, serial):
        self.initial_serial = None
        self.target = next((d for d in self.monitor.devices if d.serial == serial), None)
        self.settings.set("last_target", serial or "")
        self.targetChanged.emit()

    def adb(self, *args):
        cmd = [find_tool("adb")]
        if self.target and self.target.mode == "adb":
            cmd += ["-s", self.target.serial]
        return cmd + list(args)

    def fastboot(self, *args):
        cmd = [find_tool("fastboot")]
        if self.target and self.target.mode == "fastboot":
            cmd += ["-s", self.target.serial]
        return cmd + list(args)

    def shell(self, command):
        return self.adb("shell", command)

    def need_device(self, parent, mode="adb"):
        if not find_tool(mode):
            QMessageBox.warning(parent, APP, f"{mode} was not found. Put it on your PATH or set its location in Settings.")
            return False
        target = self.target
        if not target or target.mode != mode:
            QMessageBox.warning(parent, APP, f"Select a phone in {mode} mode in the sidebar.")
            return False
        if not target.ready:
            if target.state in ("unauthorized", "offline"):
                QMessageBox.warning(parent, APP, f"The phone is {target.state}. Unlock it and accept the USB debugging prompt.")
            else:
                QMessageBox.warning(parent, APP, f"The phone is in '{target.state}' state.")
            return False
        return True

    def confirm(self, parent, text):
        if not self.settings["confirm_dangerous"]:
            return True
        return QMessageBox.question(parent, APP, text) == QMessageBox.Yes


class ToolkitCombo(QComboBox):
    def __init__(self):
        super().__init__()
        self.setView(QListView(self))


def button(text, slot=None, primary=False, danger=False):
    b = QPushButton(text)
    b.setCursor(Qt.PointingHandCursor)
    if primary:
        b.setProperty("primary", True)
    if danger:
        b.setProperty("danger", True)
    if slot:
        b.clicked.connect(lambda _checked=False: slot())
    return b


def hbox(*items, stretch=False):
    layout = QHBoxLayout()
    layout.setSpacing(8)
    for item in items:
        if isinstance(item, QWidget):
            layout.addWidget(item)
        else:
            layout.addLayout(item)
    if stretch:
        layout.addStretch(1)
    return layout


def muted(text):
    label = QLabel(text)
    label.setObjectName("muted")
    label.setWordWrap(True)
    return label


def badge(text, tone="neutral"):
    return f"<span style='color:{TONE[tone]};font-weight:600'>{html.escape(text)}</span>"


def rich_label():
    label = QLabel()
    label.setTextFormat(Qt.RichText)
    label.setWordWrap(True)
    label.setTextInteractionFlags(Qt.TextSelectableByMouse)
    return label


class LocalPicker:
    @staticmethod
    def choose(parent, title, start, filters, mode, save=False):
        dialog = QFileDialog(parent, title, start, filters)
        dialog.setOption(QFileDialog.DontUseNativeDialog, True)
        dialog.setFileMode(mode)
        if save:
            dialog.setAcceptMode(QFileDialog.AcceptSave)
        urls = dialog.sidebarUrls()
        mounts = Path("/mnt")
        if mounts.is_dir():
            for path in sorted(mounts.iterdir()):
                url = QUrl.fromLocalFile(str(path))
                if path.is_dir() and url not in urls:
                    urls.append(url)
        dialog.setSidebarUrls(urls)
        return dialog.selectedFiles() if dialog.exec() else []

    @classmethod
    def open_file(cls, parent, title, start, filters="All files (*)"):
        return next(iter(cls.choose(parent, title, start, filters, QFileDialog.ExistingFile)), ""), ""

    @classmethod
    def open_files(cls, parent, title, start, filters="All files (*)"):
        return cls.choose(parent, title, start, filters, QFileDialog.ExistingFiles), ""

    @classmethod
    def folder(cls, parent, title, start):
        return next(iter(cls.choose(parent, title, start, "", QFileDialog.Directory)), "")

    @classmethod
    def save(cls, parent, title, start, filters="All files (*)"):
        return next(iter(cls.choose(parent, title, start, filters, QFileDialog.AnyFile, True)), ""), ""


def pick_file(parent, title, filt="All files (*)"):
    path, _ = LocalPicker.open_file(parent, title, str(Path.home()), filt)
    return path


def split_sections(text):
    out = {"PROPS": []}
    current = "PROPS"
    for line in text.splitlines():
        m = re.fullmatch(r"::([A-Z0-9]+)", line.strip())
        if m:
            current = m.group(1)
            out[current] = []
        else:
            out[current].append(line)
    return {k: "\n".join(v) for k, v in out.items()}


def parse_props(text):
    return dict(re.findall(r"^\[([^\]]+)\]: \[(.*)\]$", text, re.M))


def luhn_valid(imei):
    digits = re.sub(r"\D", "", imei)
    if len(digits) != 15:
        return False
    total = 0
    for i, ch in enumerate(digits):
        n = int(ch)
        if i % 2 == 1:
            n *= 2
            if n > 9:
                n -= 9
        total += n
    return total % 10 == 0


def luhn_check_digit(body):
    total = 0
    for i, ch in enumerate(body):
        n = int(ch)
        if i % 2 == 1:
            n *= 2
            if n > 9:
                n -= 9
        total += n
    return (10 - total % 10) % 10


def imeis_from_text(text):
    found = []
    for candidate in re.split(r"[,\s;:]+", text):
        digits = re.sub(r"\D", "", candidate)
        if len(digits) == 15 and luhn_valid(digits):
            found.append(digits)
    return found


def imeis_from_dump(text):
    found = []
    for line in text.splitlines():
        if re.search(r"imei|deviceid", line, re.I):
            found += [m for m in re.findall(r"\b\d{15}\b", line) if luhn_valid(m)]
    return found


def imeis_from_parcel(text):
    digits = re.sub(r"\D", "", "".join(re.findall(r"'([^']*)'", text)))
    if len(digits) >= 15 and luhn_valid(digits[:15]):
        return [digits[:15]]
    return []


def mask_imei(value, hide):
    return value[:8] + "*" * 7 if hide and len(value) == 15 else value


def parse_version(tag):
    clean = tag.lstrip("vVbB")
    nums = [int(x) for x in re.findall(r"\d+", clean)[:3]]
    nums += [0] * (3 - len(nums))
    beta = bool(re.search(r"beta|^b\d", tag, re.I)) or "-b" in tag.lower()
    m = re.search(r"(?:beta|b)[\s.\-]*(\d+)", tag, re.I)
    beta_no = int(m.group(1)) if m else (1 if beta else 0)
    return (nums[0], nums[1], nums[2], 0 if beta else 1, beta_no), beta


def interpret_locked(value):
    v = (value or "").lower()
    if v in ("1", "locked"):
        return "Locked", "good"
    if v in ("0", "unlocked"):
        return "Unlocked", "warn"
    return (value or "Unknown"), "neutral"


def fmt_mb(n):
    return f"{n / 1048576:.1f} MB"


def fmt_time(seconds):
    seconds = int(seconds + 0.5)
    hours, rest = divmod(seconds, 3600)
    minutes, secs = divmod(rest, 60)
    if hours:
        return f"{hours}h {minutes:02d}m"
    if minutes:
        return f"{minutes}m {secs:02d}s"
    return f"{secs}s"


class LogView(QPlainTextEdit):
    def __init__(self, ctx, height=230):
        super().__init__()
        self.ctx = ctx
        self.setObjectName("log")
        self.setReadOnly(True)
        self.setLineWrapMode(QPlainTextEdit.NoWrap)
        self.setMinimumHeight(height)
        self.pending = []
        self.live = False
        self.glow_lines = 0
        self.glow_level = 0.0
        self.flush_timer = QTimer(self)
        self.flush_timer.setSingleShot(True)
        self.flush_timer.timeout.connect(self.flush)
        self.glow_timer = QTimer(self)
        self.glow_timer.timeout.connect(self.fade)
        self.glide = QPropertyAnimation(self.verticalScrollBar(), b"value", self)
        self.glide.setDuration(160)
        self.glide.setEasingCurve(QEasingCurve.OutCubic)
        self.apply()
        ctx.settings.changed.connect(self.apply)

    def apply(self):
        font = QFontDatabase.systemFont(QFontDatabase.FixedFont)
        font.setPointSize(int(self.ctx.settings["terminal_font"]))
        self.setFont(font)
        self.setMaximumBlockCount(int(self.ctx.settings["terminal_max_lines"]))

    def push(self, text):
        self.pending.append(text)
        if not self.flush_timer.isActive():
            self.flush_timer.start(40)

    def flush(self):
        if not self.pending:
            return
        lines = self.pending
        self.pending = []
        bar = self.verticalScrollBar()
        follow = bar.value() >= bar.maximum() - 4
        before = bar.value()
        self.live = False
        self.appendPlainText("\n".join(lines))
        if follow:
            target = bar.maximum()
            bar.setValue(before)
            self.glide.stop()
            self.glide.setStartValue(before)
            self.glide.setEndValue(target)
            self.glide.start()
        self.glow_lines = min(len(lines), 30)
        self.glow_level = 1.0
        if not self.glow_timer.isActive():
            self.glow_timer.start(30)
        self.paint_glow()

    def status(self, text):
        if self.pending:
            self.flush()
        cursor = QTextCursor(self.document())
        cursor.movePosition(QTextCursor.End)
        if self.live:
            cursor.movePosition(QTextCursor.StartOfBlock, QTextCursor.KeepAnchor)
            cursor.insertText(text)
        else:
            self.appendPlainText(text)
            self.live = True

    def fade(self):
        self.glow_level -= 0.1
        if self.glow_level <= 0:
            self.glow_timer.stop()
            self.setExtraSelections([])
            return
        self.paint_glow()

    def paint_glow(self):
        cursor = QTextCursor(self.document())
        cursor.movePosition(QTextCursor.End)
        cursor.movePosition(QTextCursor.Up, QTextCursor.KeepAnchor, max(0, self.glow_lines - 1))
        cursor.movePosition(QTextCursor.StartOfBlock, QTextCursor.KeepAnchor)
        selection = QTextEdit.ExtraSelection()
        selection.cursor = cursor
        selection.format.setBackground(QColor(142, 197, 255, int(70 * self.glow_level)))
        selection.format.setProperty(QTextFormat.FullWidthSelection, True)
        self.setExtraSelections([selection])

    def save(self):
        name = f"toolkit-{datetime.now():%Y%m%d-%H%M%S}.log"
        path, _ = LocalPicker.save(self, "Save log", str(Path.home() / name))
        if path:
            Path(path).write_text(self.toPlainText(), encoding="utf-8")

    def tools(self):
        return hbox(
            button("Copy", lambda: QGuiApplication.clipboard().setText(self.toPlainText())),
            button("Save…", self.save),
            button("Clear", self.clear),
            stretch=True,
        )


def set_backdrop(widget):
    global BACKDROP
    BACKDROP = widget


class GlassCard(QFrame):
    def paintEvent(self, _event):
        t = THEMES.get(SETTINGS["theme"], THEMES["Aurora"])
        path = QPainterPath()
        is_panel = self.objectName() == "sidebar"
        radius = 20 if is_panel else SETTINGS["roundness"]
        bounds = QRectF(self.rect()).adjusted(0.5, 0.5, -0.5, -0.5)
        if is_panel:
            bounds.setLeft(-radius)
        path.addRoundedRect(bounds, radius, radius)
        p = QPainter(self)
        p.setRenderHint(QPainter.Antialiasing)
        blurred = BACKDROP.blurred() if BACKDROP is not None else None
        if blurred is not None:
            origin = self.mapTo(BACKDROP, QPoint(0, 0))
            p.save()
            p.setClipPath(path)
            p.drawPixmap(0, 0, blurred, origin.x(), origin.y(), self.width(), self.height())
            p.restore()
        red, green, blue = (int(x) for x in t["surf"].split(","))
        p.setPen(QPen(QColor(t["border"]) if "border" in t else QColor(255, 255, 255, 38), 1))
        opacity = 0.84 if is_panel else SETTINGS["card_opacity"]
        p.setBrush(QColor(red, green, blue, int(opacity * 255)))
        p.drawPath(path)


class Page(QScrollArea):
    def __init__(self, ctx, title, subtitle):
        super().__init__()
        self.ctx = ctx
        self.setWidgetResizable(True)
        self.setFrameShape(QFrame.NoFrame)
        self.setHorizontalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        outer = QWidget()
        row = QHBoxLayout(outer)
        row.setContentsMargins(0, 0, 0, 0)
        inner = QWidget()
        inner.setMaximumWidth(1100)
        row.addStretch(1)
        row.addWidget(inner, 1000)
        row.addStretch(1)
        self.setWidget(outer)
        self.verticalScrollBar().valueChanged.connect(lambda _value: self.viewport().update())
        self.v = QVBoxLayout(inner)
        self.v.setContentsMargins(30, 26, 30, 30)
        self.v.setSpacing(16)
        head = QLabel(title)
        head.setObjectName("title")
        self.v.addWidget(head)
        self.v.addWidget(muted(subtitle))

    def card(self, title=None):
        frame = GlassCard()
        frame.setObjectName("card")
        layout = QVBoxLayout(frame)
        layout.setContentsMargins(20, 17, 20, 18)
        layout.setSpacing(10)
        if title:
            label = QLabel(title)
            label.setObjectName("cardtitle")
            layout.addWidget(label)
        self.v.addWidget(frame)
        self.last = frame
        return layout

    def finish(self):
        self.v.addStretch(1)

    def on_show(self):
        pass


ICON_PATHS = {
    "collapse": "M3 4H21V20H3ZM9 4V20M17 9L14 12L17 15",
    "expand": "M3 4H21V20H3ZM9 4V20M14 9L17 12L14 15",
    "home": "M3 10L12 3L21 10V21H15V14H9V21H3Z",
    "device": "M7 2H17Q19 2 19 4V20Q19 22 17 22H7Q5 22 5 20V4Q5 2 7 2ZM10 18H14",
    "battery": "M3 6H19V18H3ZM22 10V14M7 10V14M11 10V14",
    "imei": "M4 21V3H14L20 9V21ZM8 12H16V17H8ZM12 12V17",
    "guides": "M12 6Q8 3 2 5V19Q8 17 12 20Q16 17 22 19V5Q16 3 12 6V20",
    "flash": "M14 2L4 14H11L10 22L20 10H13Z",
    "install": "M12 3V15M7 10L12 15L17 10M3 15V21H21V15",
    "apps": "M3 3H10V10H3ZM14 3H21V10H14ZM3 14H10V21H3ZM14 14H21V21H14Z",
    "power": "M12 2V11M6 5A9 9 0 1 0 18 5",
    "files": "M2 5H9L12 8H22V20H2ZM2 11H22",
    "screen": "M2 4H22V17H2ZM12 17V21M8 21H16",
    "logcat": "M3 4H21V20H3ZM5 12H8L10 8L13 16L16 12H19",
    "wireless": "M2 8Q12 -1 22 8M5 12Q12 5 19 12M8 16Q12 12 16 16M12 20H12.1",
    "terminal": "M3 5H21V19H3ZM7 9L10 12L7 15M13 15H17",
    "screentest": "M3 9V3H9M15 3H21V9M21 15V21H15M9 21H3V15M8 12H16M12 8V16",
    "settings": "M3 7H6M10 7H21M3 17H14M18 17H21M6 5H10V9H6ZM14 15H18V19H14Z",
    "update": "M12 2A10 10 0 1 0 12 22A10 10 0 1 0 12 2ZM12 11V17M12 7V7.3",
    "refresh": "M21 4V10H15M3 20V14H9M21 10A9 9 0 0 0 4 8M3 14A9 9 0 0 0 20 16",
}


@cache
def tool_icon(key):
    icon = QIcon()
    for mode, color in ((QIcon.Normal, "#BAD3E7"), (QIcon.Selected, "#8FF5E4")):
        svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">'
               f'<path d="{ICON_PATHS[key]}" fill="none" stroke="{color}" '
               'stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/></svg>')
        pixmap = QPixmap(64, 64)
        pixmap.fill(Qt.transparent)
        painter = QPainter(pixmap)
        QSvgRenderer(svg.encode()).render(painter)
        painter.end()
        icon.addPixmap(pixmap, mode)
    return icon


def sha256_file(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        before = os.fstat(stream.fileno())
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
        after = path.stat()
        if (before.st_dev, before.st_ino, before.st_size, before.st_mtime_ns) != (
                after.st_dev, after.st_ino, after.st_size, after.st_mtime_ns):
            raise OSError("File changed during verification. Select it again.")
    return digest.hexdigest()


class ChecksumPanel(QWidget):
    def __init__(self):
        super().__init__()
        layout = QVBoxLayout(self)
        layout.setContentsMargins(0, 0, 0, 0)
        self.choose = button("Choose file…", self.select_file)
        self.name = muted("Choose a ROM, APK or other file to calculate its SHA-256.")
        self.name.setTextFormat(Qt.PlainText)
        layout.addLayout(hbox(self.choose, self.name))
        self.digest = QLineEdit()
        self.digest.setReadOnly(True)
        self.digest.setPlaceholderText("Calculated SHA-256")
        self.copy = button("Copy", lambda: QApplication.clipboard().setText(self.digest.text()))
        self.copy.setEnabled(False)
        layout.addLayout(hbox(self.digest, self.copy))
        self.expected = QLineEdit()
        self.expected.setPlaceholderText("Paste the publisher’s SHA-256 to compare (optional)")
        self.expected.textChanged.connect(self.compare)
        layout.addWidget(self.expected)
        self.result = muted("")
        layout.addWidget(self.result)

    def select_file(self):
        selected = pick_file(self, "Verify file")
        if not selected:
            return
        path = Path(selected)
        self.name.setText(path.name)
        self.choose.setEnabled(False)
        self.copy.setEnabled(False)
        self.digest.clear()
        self.result.setText("Calculating…")
        background(lambda: sha256_file(path), self.finished)

    def finished(self, value):
        self.choose.setEnabled(True)
        if isinstance(value, Exception):
            self.result.setText(html.escape(str(value)))
            return
        self.digest.setText(value)
        self.copy.setEnabled(True)
        self.compare()

    def compare(self):
        if not self.digest.text():
            return
        expected = self.expected.text().strip().lower()
        if not expected:
            message = "SHA-256 calculated"
        elif not re.fullmatch("[0-9a-f]{64}", expected):
            message = "Enter all 64 hexadecimal characters."
        elif expected == self.digest.text():
            message = "Checksums match"
        else:
            message = "Checksum mismatch"
        self.result.setText(message)


def connection_report(devices):
    lines = [f"{platform.system()} {platform.release()} · {platform.machine()}"]
    for name, _, _ in TOOLS:
        path = find_tool(name)
        status = "Missing" if not path else "Ready" if os.path.isfile(path) and os.access(path, os.X_OK) else "Not executable"
        lines.append(f"{name}: {status}")
    if not devices:
        lines.append("No phone detected. Check the USB data cable, USB debugging and device permissions.")
    for device in devices:
        lines.append(f"{device.mode} · {device.state}")
        if device.state == "unauthorized":
            lines.append("Unlock the phone and accept the USB debugging prompt.")
        elif device.state == "offline":
            lines.append("Reconnect the phone and refresh the device list.")
    return "\n".join(lines)


class HomePage(Page):
    def __init__(self, ctx, pages):
        super().__init__(ctx, "Overview", "Connected phones and Android tools")
        self.pages = pages
        tools = self.card("Tools")
        self.tool_labels = {}
        for name, key, purpose in TOOLS:
            label = rich_label()
            self.tool_labels[name] = label
            row = QHBoxLayout()
            row.addWidget(label, 1)
            row.addWidget(button("Browse…", lambda n=name, k=key: self.browse(n, k)))
            tools.addLayout(row)
        tools.addWidget(muted("Get adb and fastboot from Google's platform-tools, scrcpy from github.com/Genymobile/scrcpy." + (" odin4 is a Linux binary you supply yourself." if IS_LINUX else "")))
        phones = self.card("Connected phones")
        self.v.insertWidget(2, self.last)
        self.table = QTableWidget(0, 4)
        self.table.setHorizontalHeaderLabels(["Serial", "State", "Model", "Mode"])
        self.table.horizontalHeader().setSectionResizeMode(QHeaderView.Stretch)
        self.table.verticalHeader().hide()
        self.table.setEditTriggers(QAbstractItemView.NoEditTriggers)
        self.table.setSelectionBehavior(QAbstractItemView.SelectRows)
        self.table.setSelectionMode(QAbstractItemView.SingleSelection)
        self.table.setFixedHeight(170)
        self.table.cellDoubleClicked.connect(lambda r, _c: self.use_row(r))
        phones.addWidget(self.table)
        self.note = muted("")
        phones.addWidget(self.note)
        phones.addLayout(hbox(button("Refresh", ctx.monitor.refresh, True), button("Use selected", lambda: self.use_row(self.table.currentRow())), stretch=True))
        self.card("Verify file · SHA-256").addWidget(ChecksumPanel())
        grid_card = self.card("Open a tool")
        self.tool_search = QLineEdit()
        self.tool_search.setClearButtonEnabled(True)
        self.tool_search.setPlaceholderText("Find a tool by name or task (Ctrl+K)")
        grid_card.addWidget(self.tool_search)
        self.tool_grid = QGridLayout()
        self.tool_grid.setSpacing(10)
        self.tool_buttons = []
        shown = [p for p in pages if p[0] != "home"]
        for i, (key, emoji, title, desc, _cls) in enumerate(shown):
            b = button(f"{title}\n{desc}")
            b.setIcon(tool_icon(key))
            b.setIconSize(QSize(24, 24))
            b.setProperty("card", True)
            b.clicked.connect(lambda _c=False, k=key: ctx.navigate(k))
            self.tool_buttons.append((f"{title} {desc}".casefold(), key, b))
            self.tool_grid.addWidget(b, i // 2, i % 2)
        grid_card.addLayout(self.tool_grid)
        self.empty_search = muted("No tools match your search.")
        grid_card.addWidget(self.empty_search)
        self.empty_search.hide()
        self.tool_search.textChanged.connect(self.filter_tools)
        self.tool_search.returnPressed.connect(self.open_match)
        ctx.monitor.changed.connect(self.fill)
        self.tool_paths = None
        ctx.settings.changed.connect(self.refresh_tool_paths)
        self.status()
        self.finish()

    def filter_tools(self, query):
        terms = query.casefold().split()
        count = 0
        for searchable, _, widget in self.tool_buttons:
            visible = all(term in searchable for term in terms)
            self.tool_grid.removeWidget(widget)
            if visible:
                self.tool_grid.addWidget(widget, count // 2, count % 2)
                count += 1
            widget.setVisible(visible)
        self.empty_search.setVisible(count == 0)

    def open_match(self):
        for _, key, widget in self.tool_buttons:
            if not widget.isHidden():
                self.ctx.navigate(key)
                return

    def refresh_tool_paths(self):
        paths = tuple(self.ctx.settings[key] for _, key, _ in TOOLS)
        if paths != self.tool_paths:
            self.status()

    def status(self):
        self.tool_paths = tuple(self.ctx.settings[key] for _, key, _ in TOOLS)
        for name, _key, purpose in TOOLS:
            path = find_tool(name)
            state = badge("Found", "good") + f" <span style='color:#C4D3E3'>{html.escape(path)}</span>" if path else badge("Not found", "bad") + f" <span style='color:#C4D3E3'>{html.escape(purpose)}</span>"
            self.tool_labels[name].setText(f"<b>{name}</b> &nbsp; {state}")

    def browse(self, name, key):
        path = pick_file(self, f"Locate {name}")
        if path:
            self.ctx.settings.set(key, path)

    def fill(self, devices):
        self.table.setRowCount(len(devices))
        for r, d in enumerate(devices):
            for c, value in enumerate([d.serial, d.state, (d.model or "").replace("_", " "), d.mode]):
                self.table.setItem(r, c, QTableWidgetItem(value))
        if devices:
            self.note.setText("Double-click a phone, or pick it in the sidebar, to use it everywhere.")
        elif not find_tool("adb"):
            self.note.setText("adb was not found, so phones cannot be detected.")
        else:
            self.note.setText("No phones detected. Enable USB debugging, plug in the cable and accept the prompt on the phone.")

    def use_row(self, row):
        if 0 <= row < len(self.ctx.monitor.devices):
            self.ctx.select(self.table.item(row, 0).text())

    def on_show(self):
        self.status()
        self.fill(self.ctx.monitor.devices)


CHECK_SCRIPT = (
    "getprop; echo ::BATT; dumpsys battery 2>/dev/null; echo ::DF; df /data 2>/dev/null | tail -n 1; "
    "echo ::MEM; head -n 1 /proc/meminfo; echo ::KERNEL; uname -r; echo ::WM; wm size 2>/dev/null; wm density 2>/dev/null; "
    "echo ::PKGS; pm list packages 2>/dev/null; echo ::ROOT; su -c id 2>&1; echo ::TRACE; su -c 'ls /data/adb' 2>&1"
)

class Downloader(QObject):
    progress = Signal(int, int)
    finished = Signal(bool, str)

    def __init__(self, parent=None):
        super().__init__(parent)
        self.manager = QNetworkAccessManager(self)
        self.reply = None
        self.file = None
        self.offset = 0
        self.path = ""
        self.checked = False

    def running(self):
        return self.reply is not None

    def start(self, url, path):
        part = Path(path + ".part")
        self.offset = part.stat().st_size if part.exists() else 0
        self.path = path
        self.checked = False
        self.file = open(part, "ab")
        request = QNetworkRequest(QUrl(url))
        request.setAttribute(QNetworkRequest.RedirectPolicyAttribute, QNetworkRequest.NoLessSafeRedirectPolicy)
        request.setHeader(QNetworkRequest.UserAgentHeader, "Mozilla/5.0 AuroraToolkit")
        if self.offset:
            request.setRawHeader(b"Range", f"bytes={self.offset}-".encode())
        self.reply = self.manager.get(request)
        self.reply.readyRead.connect(self.read)
        self.reply.downloadProgress.connect(self.on_progress)
        self.reply.finished.connect(self.done)

    def read(self):
        if self.file is None or self.reply is None:
            return
        if not self.checked:
            self.checked = True
            if self.offset and self.reply.attribute(QNetworkRequest.HttpStatusCodeAttribute) == 200:
                self.file.truncate(0)
                self.offset = 0
        self.file.write(bytes(self.reply.readAll()))

    def on_progress(self, received, total):
        self.progress.emit(received + self.offset, total + self.offset if total > 0 else 0)

    def stop(self):
        if self.reply is not None:
            self.reply.abort()

    def done(self):
        reply = self.reply
        self.reply = None
        if self.file is not None:
            if reply.isOpen():
                self.file.write(bytes(reply.readAll()))
            self.file.close()
            self.file = None
        part = Path(self.path + ".part")
        if reply.error() == QNetworkReply.NoError:
            final = Path(self.path)
            if final.exists():
                final.unlink()
            part.replace(final)
            self.finished.emit(True, self.path)
        else:
            canceled = reply.error() == QNetworkReply.OperationCanceledError
            self.finished.emit(False, "Canceled, the partial file is kept so you can resume" if canceled else reply.errorString())
        reply.deleteLater()


FW_DETECT = (
    "getprop ro.product.model; echo ::B; getprop ro.csc.sales_code; getprop ril.sales_code; getprop ro.boot.sales_code; "
    "echo ::C; getprop ro.build.PDA"
)


CSC_FILES = ["/efs/imei/mps_code.dat", "/efs/imei/sales_code.dat", "/system/csc/sales_code.dat"]

MANAGERS = {
    "com.topjohnwu.magisk": "Magisk",
    "io.github.huskydg.magisk": "Magisk Delta",
    "io.github.vvb2060.magisk": "Magisk Alpha",
    "me.weishu.kernelsu": "KernelSU",
    "com.rifsxd.ksunext": "KernelSU Next",
    "com.sukisu.ultra": "SukiSU Ultra",
    "me.bmax.apatch": "APatch",
}


class DevicePage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "Device", "Root, Knox and hardware information for the selected phone")
        top = self.card()
        self.run_btn = button("Run checks", self.run, True)
        top.addLayout(hbox(self.run_btn, button("Copy report", self.copy), button("Export JSON…", self.export), stretch=True))
        self.status = muted("")
        top.addWidget(self.status)
        self.root_label = rich_label()
        self.knox_label = rich_label()
        self.card("Root").addWidget(self.root_label)
        self.root_frame = self.last
        self.card("Knox and bootloader").addWidget(self.knox_label)
        self.knox_frame = self.last
        info = self.card("Device info")
        self.info_frame = self.last
        self.table = QTableWidget(0, 2)
        self.table.horizontalHeader().hide()
        self.table.verticalHeader().hide()
        self.table.horizontalHeader().setSectionResizeMode(QHeaderView.Stretch)
        self.table.setEditTriggers(QAbstractItemView.NoEditTriggers)
        self.table.setSelectionBehavior(QAbstractItemView.SelectRows)
        self.table.setVerticalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        info.addWidget(self.table)
        csc = self.card("Change CSC")
        self.csc_frame = self.last
        self.csc_label = rich_label()
        csc.addWidget(self.csc_label)
        self.csc_input = QLineEdit()
        self.csc_input.setMaxLength(3)
        self.csc_input.setPlaceholderText("New CSC, e.g. XEO")
        self.csc_input.setMaximumWidth(200)
        self.csc_reboot = QCheckBox("Reboot afterwards")
        self.csc_reboot.setChecked(True)
        self.csc_btn = button("Change CSC", self.change_csc, danger=True)
        csc.addLayout(hbox(self.csc_input, self.csc_reboot, self.csc_btn, stretch=True))
        csc.addWidget(muted("Needs root, which is requested when you press the button. The current CSC files are backed up to /sdcard first, and nothing is written if the backup fails. Some firmware also needs a factory reset, or flashing the matching CSC with odin, before the change fully applies."))
        self.csc_log = LogView(ctx, 130)
        csc.addWidget(self.csc_log)
        self.csc_queue = Queue(self)
        self.csc_queue.line.connect(self.csc_log.push)
        self.csc_queue.finished.connect(self.csc_step_done)
        self.csc_jobs = []
        self.csc_phase = ""
        fw = self.card("Download firmware")
        self.fw_auto_btn = button("Auto-detect device", self.fw_auto)
        self.fw_manual_btn = button("Choose manually", self.fw_manual)
        for b in (self.fw_auto_btn, self.fw_manual_btn):
            b.setCheckable(True)
        self.fw_group = QButtonGroup(self)
        self.fw_group.setExclusive(True)
        self.fw_group.addButton(self.fw_auto_btn)
        self.fw_group.addButton(self.fw_manual_btn)
        self.fw_manual_btn.setChecked(True)
        self.fw_model = QLineEdit()
        self.fw_model.setPlaceholderText("Model, e.g. SM-J730F")
        self.fw_csc = QLineEdit()
        self.fw_csc.setPlaceholderText("CSC, e.g. XEO")
        self.fw_csc.setMaxLength(3)
        self.fw_csc.setMaximumWidth(140)
        self.fw_search_btn = button("Search", self.fw_search, True)
        fw.addLayout(hbox(self.fw_auto_btn, self.fw_manual_btn, stretch=True))
        fw.addLayout(hbox(self.fw_model, self.fw_csc, self.fw_search_btn))
        self.fw_result = rich_label()
        fw.addWidget(self.fw_result)
        fw.addLayout(hbox(button("Open on samfw", self.fw_open), button("Copy version", self.fw_copy), stretch=True))
        fw.addWidget(muted("Search asks Samsung's public update server for the newest official build of that model and CSC. samfw opens in your browser, where you download the file. If you copy the direct download link from your browser, paste it below to download it here with progress and resume."))
        self.fw_url = QLineEdit()
        self.fw_url.setPlaceholderText("Paste a direct download link")
        self.fw_dl_btn = button("Download…", self.fw_download, True)
        self.fw_stop_btn = button("Stop", self.fw_stop, danger=True)
        self.fw_stop_btn.setEnabled(False)
        fw.addLayout(hbox(self.fw_url, self.fw_dl_btn, self.fw_stop_btn))
        self.fw_log = LogView(ctx, 110)
        fw.addWidget(self.fw_log)
        self.fw_downloader = Downloader(self)
        self.fw_downloader.progress.connect(self.fw_progress)
        self.fw_downloader.finished.connect(self.fw_finished)
        self.fw_latest = ""
        self.fw_current = ""
        self.fw_started = 0.0
        self.fw_speed = 0.0
        self.fw_last = (0.0, 0)

        # --- Display Resolution Card ---
        res_card = self.card("Display Resolution")
        self.res_label = rich_label()
        self.res_label.setText("Current Resolution: <b>Not loaded</b>")
        res_card.addWidget(self.res_label)

        self.res_preset_combo = ToolkitCombo()
        self.res_preset_combo.addItems([
            "Select a preset...",
            "1080x1920 (FHD Portrait)",
            "720x1280 (HD Portrait)",
            "1920x1080 (FHD Landscape)",
            "1280x720 (HD Landscape)",
            "1080p (Adjusted to phone aspect ratio)",
            "720p (Adjusted to phone aspect ratio)"
        ])
        self.res_preset_combo.currentIndexChanged.connect(self.apply_preset)
        res_card.addLayout(hbox(QLabel("Presets"), self.res_preset_combo, button("Read Current", self.read_resolution), stretch=True))

        self.native_w = 1080
        self.native_h = 1920
        self.current_w = 1080
        self.current_h = 1920

        custom_layout = QHBoxLayout()
        custom_layout.setSpacing(8)
        self.custom_w_spin = QSpinBox()
        self.custom_w_spin.setRange(240, 4096)
        self.custom_w_spin.setValue(1080)
        self.custom_h_spin = QSpinBox()
        self.custom_h_spin.setRange(320, 8192)
        self.custom_h_spin.setValue(1920)

        self.apply_res_btn = button("Apply Custom Resolution", self.apply_custom_resolution, True)
        self.reset_res_btn = button("Reset Default", self.reset_resolution)

        custom_layout.addWidget(QLabel("Width"))
        custom_layout.addWidget(self.custom_w_spin)
        custom_layout.addWidget(QLabel("Height"))
        custom_layout.addWidget(self.custom_h_spin)
        custom_layout.addWidget(self.apply_res_btn)
        custom_layout.addWidget(self.reset_res_btn)
        custom_layout.addStretch(1)
        res_card.addLayout(custom_layout)

        self.dpi_label = rich_label()
        self.dpi_label.setText("Current DPI: <b>Not loaded</b>")
        res_card.addWidget(self.dpi_label)
        self.native_dpi = 0
        self.dpi_spin = QSpinBox()
        self.dpi_spin.setRange(72, 960)
        self.dpi_spin.setValue(420)
        self.dpi_preset_combo = ToolkitCombo()
        self.dpi_preset_combo.addItems(["Select a preset...", "240", "280", "320", "360", "420", "480", "560"])
        self.dpi_preset_combo.currentIndexChanged.connect(self.apply_dpi_preset)
        dpi_layout = QHBoxLayout()
        dpi_layout.setSpacing(8)
        dpi_layout.addWidget(QLabel("DPI"))
        dpi_layout.addWidget(self.dpi_spin)
        dpi_layout.addWidget(button("Apply DPI", self.apply_custom_dpi, True))
        dpi_layout.addWidget(button("Reset DPI", self.reset_dpi))
        dpi_layout.addWidget(QLabel("Presets"))
        dpi_layout.addWidget(self.dpi_preset_combo)
        dpi_layout.addStretch(1)
        res_card.addLayout(dpi_layout)

        res_card.addWidget(muted("Changing resolution uses 'wm size' and DPI uses 'wm density'. Some apps or the launcher may need a restart or reboot to scale correctly. A very low or very high DPI can make the screen hard to use, so Reset DPI is always one click away."))
        self.res_log = LogView(ctx, 100)
        res_card.addWidget(self.res_log)
        # -----------------------------

        self.report = {}
        self.checked_serial = None
        self.show_results(False, False)
        ctx.targetChanged.connect(self.target_changed)
        self.finish()

    def show_results(self, root, info):
        self.root_frame.setVisible(root)
        self.knox_frame.setVisible(root)
        self.info_frame.setVisible(info)

    def on_show(self):
        self.read_csc()
        target = self.ctx.target
        if target and target.mode == "adb" and target.ready and find_tool("adb"):
            self.read_resolution()

    def read_csc(self):
        target = self.ctx.target
        if not target or target.mode != "adb" or not target.ready or not find_tool("adb"):
            self.csc_label.setText("Current CSC: " + badge("connect a phone to read it"))
            return
        cmd = self.ctx.shell("getprop ro.csc.sales_code")
        background(lambda: run_cmd(cmd, 10), self.csc_read)

    def csc_read(self, result):
        value = "" if isinstance(result, Exception) or result[0] != 0 else result[1].strip()
        self.csc_label.setText("Current CSC: " + badge(value or "unknown"))

    def read_resolution(self):
        ctx = self.ctx
        if not ctx.need_device(self, "adb"):
            self.res_label.setText("Current Resolution: " + badge("connect a phone"))
            return
        cmd = ctx.shell("wm size; wm density")
        background(lambda: run_cmd(cmd, 10), self.resolution_read_done)

    def resolution_read_done(self, result):
        if isinstance(result, Exception) or result[0] != 0:
            self.res_label.setText("Current Resolution: " + badge("failed to read"))
            return
        text = result[1]
        self.res_log.push(text)
        phys = re.search(r"Physical size:\s*(\d+)x(\d+)", text)
        over = re.search(r"Override size:\s*(\d+)x(\d+)", text)

        if phys:
            self.native_w = int(phys.group(1))
            self.native_h = int(phys.group(2))
        else:
            self.native_w, self.native_h = 1080, 1920

        if over:
            curr_w = int(over.group(1))
            curr_h = int(over.group(2))
            display_text = f"{curr_w}x{curr_h} (Override, Native: {self.native_w}x{self.native_h})"
        else:
            curr_w, curr_h = self.native_w, self.native_h
            display_text = f"{curr_w}x{curr_h} (Native)"

        self.current_w = curr_w
        self.current_h = curr_h

        self.custom_w_spin.setValue(curr_w)
        self.custom_h_spin.setValue(curr_h)

        self.res_label.setText("Current Resolution: " + badge(display_text, "good"))

        phys_dpi = re.search(r"Physical density:\s*(\d+)", text)
        over_dpi = re.search(r"Override density:\s*(\d+)", text)
        if phys_dpi:
            self.native_dpi = int(phys_dpi.group(1))
            current_dpi = int(over_dpi.group(1)) if over_dpi else self.native_dpi
            self.dpi_spin.setValue(current_dpi)
            dpi_text = f"{current_dpi} (Override, Native: {self.native_dpi})" if over_dpi else f"{current_dpi} (Native)"
            self.dpi_label.setText("Current DPI: " + badge(dpi_text, "good"))
        else:
            self.dpi_label.setText("Current DPI: " + badge("not reported by this phone"))

    def apply_preset(self, index):
        if index <= 0:
            return
        text = self.res_preset_combo.itemText(index)
        self.res_preset_combo.blockSignals(True)
        self.res_preset_combo.setCurrentIndex(0)
        self.res_preset_combo.blockSignals(False)

        w, h = 0, 0
        if "1080x1920" in text:
            w, h = 1080, 1920
        elif "720x1280" in text:
            w, h = 720, 1280
        elif "1920x1080" in text:
            w, h = 1920, 1080
        elif "1280x720" in text:
            w, h = 1280, 720
        elif "1080p (Adjusted to phone aspect ratio)" in text:
            w, h = self.calculate_aspect_resolution(1080)
        elif "720p (Adjusted to phone aspect ratio)" in text:
            w, h = self.calculate_aspect_resolution(720)

        if w > 0 and h > 0:
            self.set_resolution(w, h)

    def calculate_aspect_resolution(self, target_base):
        w_orig = getattr(self, "native_w", 1080)
        h_orig = getattr(self, "native_h", 2400)

        if w_orig <= h_orig:
            w = target_base
            h = int(round(w * (h_orig / w_orig)))
            h = (h // 2) * 2
        else:
            h = target_base
            w = int(round(h * (w_orig / h_orig)))
            w = (w // 2) * 2
        return w, h

    def apply_custom_resolution(self):
        w = self.custom_w_spin.value()
        h = self.custom_h_spin.value()
        self.set_resolution(w, h)

    def reset_resolution(self):
        ctx = self.ctx
        if not ctx.need_device(self, "adb"):
            return
        cmd = ctx.shell("wm size reset")
        self.res_log.push("> wm size reset")
        background(lambda: run_cmd(cmd, 15), self.resolution_set_done)

    def apply_dpi_preset(self, index):
        if index <= 0:
            return
        value = int(self.dpi_preset_combo.itemText(index))
        self.dpi_preset_combo.blockSignals(True)
        self.dpi_preset_combo.setCurrentIndex(0)
        self.dpi_preset_combo.blockSignals(False)
        self.set_dpi(value)

    def apply_custom_dpi(self):
        self.set_dpi(self.dpi_spin.value())

    def reset_dpi(self):
        ctx = self.ctx
        if not ctx.need_device(self, "adb"):
            return
        cmd = ctx.shell("wm density reset")
        self.res_log.push("> wm density reset")
        background(lambda: run_cmd(cmd, 15), self.dpi_set_done)

    def set_dpi(self, value):
        ctx = self.ctx
        if not ctx.need_device(self, "adb"):
            return
        cmd = ctx.shell(f"wm density {value}")
        self.res_log.push(f"> wm density {value}")
        background(lambda: run_cmd(cmd, 15), self.dpi_set_done)

    def dpi_set_done(self, result):
        if isinstance(result, Exception):
            self.res_log.push(str(result))
            return
        code, text = result
        if text:
            self.res_log.push(text)
        if code == 0:
            self.res_log.push("DPI changed successfully.")
            self.read_resolution()
        else:
            self.res_log.push(f"Failed with exit code {code}")

    def set_resolution(self, w, h):
        ctx = self.ctx
        if not ctx.need_device(self, "adb"):
            return
        res_str = f"{w}x{h}"
        cmd = ctx.shell(f"wm size {res_str}")
        self.res_log.push(f"> wm size {res_str}")
        background(lambda: run_cmd(cmd, 15), self.resolution_set_done)

    def resolution_set_done(self, result):
        if isinstance(result, Exception):
            self.res_log.push(str(result))
            return
        code, text = result
        if text:
            self.res_log.push(text)
        if code == 0:
            self.res_log.push("Resolution changed successfully.")
            self.read_resolution()
        else:
            self.res_log.push(f"Failed with exit code {code}")

    def target_changed(self):
        serial = self.ctx.target.serial if self.ctx.target else None
        if serial != self.checked_serial:
            self.show_results(False, False)
            self.report = {}
            self.status.setText("")
        self.read_csc()
        self.read_resolution()

    def run(self):
        ctx = self.ctx
        if not (ctx.need_device(self, "adb") if ctx.target and ctx.target.mode == "adb" else ctx.need_device(self, "fastboot")):
            return
        self.run_btn.setEnabled(False)
        self.checked_serial = ctx.target.serial
        self.show_results(False, False)
        self.status.setText("Checking, this can take a few seconds. Approve any root prompt on the phone.")
        if ctx.target.mode == "fastboot":
            cmd = ctx.fastboot("getvar", "all")
            background(lambda: run_cmd(cmd, 40), self.fastboot_done)
        else:
            cmd = ctx.shell(CHECK_SCRIPT)
            background(lambda: run_cmd(cmd, 60), self.adb_done)

    def set_rows(self, rows):
        rows = [(k, v) for k, v in rows if v]
        self.table.setRowCount(len(rows))
        for r, (k, v) in enumerate(rows):
            self.table.setItem(r, 0, QTableWidgetItem(k))
            self.table.setItem(r, 1, QTableWidgetItem(v))
        self.table.setFixedHeight(len(rows) * 30 + 12)

    def fastboot_done(self, result):
        self.run_btn.setEnabled(True)
        if isinstance(result, Exception):
            self.status.setText(str(result))
            return
        rows = []
        for line in result[1].splitlines():
            m = re.match(r"(?:\(bootloader\)\s*)?([^:]+):\s*(.*)", line)
            if m and not m.group(1).startswith("all"):
                rows.append((m.group(1).strip(), m.group(2).strip()))
        self.set_rows(rows)
        self.show_results(False, True)
        self.report = dict(rows)
        self.status.setText("Read with fastboot getvar all")

    def adb_done(self, result):
        self.run_btn.setEnabled(True)
        if isinstance(result, Exception):
            self.status.setText(str(result))
            return
        code, text = result
        if code != 0 and "::ROOT" not in text:
            self.status.setText(text or "The check failed")
            return
        sec = split_sections(text)
        props = parse_props(sec["PROPS"])
        packages = {l.removeprefix("package:").strip() for l in sec.get("PKGS", "").splitlines()}
        managers = [name for pkg, name in MANAGERS.items() if pkg in packages]
        granted = "uid=0" in sec.get("ROOT", "")
        trace_text = sec.get("TRACE", "") if granted else ""
        traces = [f"/data/adb/{n}" for n in ("ksud", "magisk", "ap") if re.search(rf"\b{n}\b", trace_text)]
        lines = [
            "Root access: " + (badge("Granted", "good") if granted else badge("Denied or unavailable", "bad")),
            "Root managers: " + (badge(", ".join(managers), "good") if managers else badge("None found")),
        ]
        if traces:
            lines.append("Traces: " + html.escape(", ".join(traces)))
        self.root_label.setText("<br>".join(lines))
        knox = self.knox(props)
        self.knox_label.setText("<br>".join(knox["lines"]))
        battery = split_sections(text).get("BATT", "")
        level = re.search(r"level:\s*(\d+)", battery)
        temp = re.search(r"temperature:\s*(\d+)", battery)
        df = sec.get("DF", "").split()
        mem = re.search(r"MemTotal:\s*(\d+)", sec.get("MEM", ""))
        size = re.search(r"Physical size:\s*(\S+)", sec.get("WM", ""))
        density = re.search(r"Physical density:\s*(\S+)", sec.get("WM", ""))
        rows = [
            ("Manufacturer", props.get("ro.product.manufacturer", "")),
            ("Model", props.get("ro.product.model", "")),
            ("Device", props.get("ro.product.device", "")),
            ("Android", props.get("ro.build.version.release", "") + (f" (SDK {props['ro.build.version.sdk']})" if props.get("ro.build.version.sdk") else "")),
            ("Security patch", props.get("ro.build.version.security_patch", "")),
            ("Build", props.get("ro.build.display.id", "")),
            ("Firmware (PDA)", props.get("ro.build.PDA", "")),
            ("CSC", props.get("ro.csc.sales_code", "")),
            ("Bootloader", props.get("ro.bootloader", "")),
            ("Baseband", props.get("gsm.version.baseband", "")),
            ("CPU ABI", props.get("ro.product.cpu.abi", "")),
            ("Serial", self.ctx.target.serial),
            ("Kernel", sec.get("KERNEL", "").strip()),
            ("Battery", f"{level.group(1)}%" + (f", {int(temp.group(1)) / 10:.1f} °C" if temp else "") if level else ""),
            ("Storage (/data)", f"{df[2]} used of {df[1]} ({df[4]})" if len(df) >= 5 else ""),
            ("RAM", f"{int(mem.group(1)) / 1048576:.1f} GB" if mem else ""),
            ("Display", f"{size.group(1)} @ {density.group(1)} dpi" if size and density else (size.group(1) if size else "")),
        ]
        self.set_rows(rows)
        self.csc_label.setText("Current CSC: " + badge(props.get("ro.csc.sales_code") or "unknown"))
        self.show_results(True, True)
        self.report = {
            "root": {"granted": granted, "managers": managers, "traces": traces},
            "knox": knox["data"],
            "info": {k: v for k, v in rows if v},
        }
        self.status.setText("Done")

    def knox(self, props):
        bit = props.get("ro.boot.warranty_bit") or props.get("ro.warranty_bit") or ""
        em = props.get("ro.boot.em.status", "")
        if bit:
            tripped = bit != "0"
        elif em:
            tripped = em.lower() not in ("0x0", "0")
        else:
            tripped = None
        locked_raw = props.get("ro.boot.flash.locked") or props.get("ro.boot.vbmeta.device_state") or ""
        locked, locked_tone = interpret_locked(locked_raw)
        verified = props.get("ro.boot.verifiedbootstate", "")
        samsung = props.get("ro.product.manufacturer", "").lower() == "samsung"
        lines = []
        if samsung:
            if tripped is None:
                lines.append("Knox warranty: " + badge("Unknown"))
            else:
                lines.append("Knox warranty: " + (badge("Tripped (0x1)", "bad") if tripped else badge("Intact (0x0)", "good")))
            if bit:
                lines.append("Warranty bit: " + html.escape(bit))
            if em:
                lines.append("EM status: " + html.escape(em))
            if props.get("ro.config.knox"):
                lines.append("Knox version: " + html.escape(props["ro.config.knox"]))
        else:
            lines.append(badge("Not a Samsung phone, Knox checks do not apply"))
        lines.append("Bootloader: " + badge(locked, locked_tone))
        if verified:
            lines.append("Verified boot: " + html.escape(verified))
        data = {"samsung": samsung, "tripped": tripped, "warranty_bit": bit, "em_status": em, "bootloader": locked, "verified_boot": verified}
        return {"lines": lines, "data": data}

    def change_csc(self):
        ctx = self.ctx
        if not ctx.need_device(self, "adb"):
            return
        code = self.csc_input.text().strip().upper()
        if not re.fullmatch(r"[A-Z0-9]{3}", code):
            QMessageBox.warning(self, APP, "A CSC is three letters or digits, for example XEO.")
            return
        self.csc_btn.setEnabled(False)
        self.csc_log.push("Looking for CSC files…")
        cmd = ctx.shell("su -c 'id; ls " + " ".join(CSC_FILES) + " 2>/dev/null'")
        background(lambda: run_cmd(cmd, 25), lambda r: self.csc_found(code, r))

    def csc_found(self, code, result):
        self.csc_btn.setEnabled(True)
        if isinstance(result, Exception):
            self.csc_log.push(str(result))
            return
        if "uid=0" not in result[1]:
            self.csc_log.push("Root access was not granted. Approve the root prompt on the phone and try again.")
            return
        files = [l.strip() for l in result[1].splitlines() if l.strip() in CSC_FILES]
        if not files:
            self.csc_log.push("No known CSC file was found on this phone, nothing was changed.")
            return
        answer = QMessageBox.question(
            self,
            APP,
            f"Change the CSC to {code}?\n\nFiles: {', '.join(files)}\n\nThis edits protected system data. A wrong CSC can cause network or region problems, and a backup is saved to /sdcard first.",
        )
        if answer != QMessageBox.Yes:
            return
        ctx = self.ctx
        backup = f"/sdcard/csc_backup_{datetime.now():%Y%m%d_%H%M%S}"
        backup_jobs = [("Create backup folder", ctx.shell(f"su -c 'mkdir -p {backup}'"))]
        for i, f in enumerate(files):
            backup_jobs.append((f"Back up {f}", ctx.shell(f"su -c 'cp {f} {backup}/{i}_{posixpath.basename(f)}'")))
        write_jobs = []
        for f in files:
            inner = f"mount -o rw,remount /system; printf %s {code} > {f}; mount -o ro,remount /system" if f.startswith("/system") else f"printf %s {code} > {f}"
            write_jobs.append((f"Write {code} to {f}", ctx.shell(f'su -c "{inner}"')))
            write_jobs.append((f"Verify {f}", ctx.shell(f"su -c 'cat {f}'")))
        if self.csc_reboot.isChecked():
            write_jobs.append(("Reboot", ctx.adb("reboot")))
        self.csc_jobs = write_jobs
        self.csc_phase = "backup"
        self.csc_btn.setEnabled(False)
        self.csc_queue.start(backup_jobs)

    def csc_step_done(self, ok):
        if self.csc_phase == "backup":
            if not ok:
                self.csc_phase = ""
                self.csc_btn.setEnabled(True)
                self.csc_log.push("Backup failed, nothing was changed.")
                return
            self.csc_phase = "write"
            self.csc_queue.start(self.csc_jobs)
            return
        self.csc_phase = ""
        self.csc_btn.setEnabled(True)
        self.csc_log.push("Done. Run the checks again to confirm the new CSC." if ok else "Finished with errors, check the log above.")

    def fw_auto(self):
        self.fw_auto_btn.setChecked(True)
        self.fw_model.setReadOnly(True)
        self.fw_csc.setReadOnly(True)
        if not self.ctx.need_device(self, "adb"):
            self.fw_manual_btn.setChecked(True)
            self.fw_model.setReadOnly(False)
            self.fw_csc.setReadOnly(False)
            return
        self.fw_result.setText(badge("Reading the phone…"))
        cmd = self.ctx.shell(FW_DETECT)
        background(lambda: run_cmd(cmd, 15), self.fw_detected)

    def fw_manual(self):
        self.fw_manual_btn.setChecked(True)
        self.fw_model.setReadOnly(False)
        self.fw_csc.setReadOnly(False)

    def fw_detected(self, result):
        if isinstance(result, Exception) or result[0] != 0:
            self.fw_result.setText(badge("Could not read the phone", "bad"))
            return
        sec = split_sections(result[1])
        model = next((l.strip() for l in sec["PROPS"].splitlines() if l.strip()), "")
        csc = next((l.strip() for l in sec.get("B", "").splitlines() if l.strip()), "")
        self.fw_current = next((l.strip() for l in sec.get("C", "").splitlines() if l.strip()), "")
        self.fw_model.setText(model.upper())
        self.fw_csc.setText(csc.upper())
        if model and csc:
            self.fw_result.setText(badge(f"Detected {model.upper()} with CSC {csc.upper()}", "good"))
            self.fw_search()
        else:
            self.fw_result.setText(badge("The phone did not report a model and CSC. Choose manually instead.", "warn"))

    def fw_codes(self):
        model = self.fw_model.text().strip().upper()
        csc = self.fw_csc.text().strip().upper()
        if not re.fullmatch(r"[A-Z0-9][A-Z0-9\-]{3,}", model) or not re.fullmatch(r"[A-Z0-9]{3}", csc):
            self.fw_result.setText(badge("Enter a model like SM-J730F and a 3-character CSC like XEO.", "warn"))
            return None
        return model, csc

    def fw_search(self):
        codes = self.fw_codes()
        if not codes:
            return
        model, csc = codes
        self.fw_search_btn.setEnabled(False)
        self.fw_result.setText(badge("Searching…"))
        url = f"https://fota-cloud-dn.ospserver.net/firmware/{csc}/{model}/version.xml"

        def fetch():
            import urllib.error
            import urllib.request
            import xml.etree.ElementTree as ET

            req = urllib.request.Request(url, headers={"User-Agent": "AuroraToolkitDesktop"})
            try:
                with urllib.request.urlopen(req, timeout=15) as r:
                    root = ET.fromstring(r.read())
            except urllib.error.HTTPError as exc:
                return exc.code
            node = root.find("./firmware/version/latest")
            return node.text.strip() if node is not None and node.text else ""

        background(fetch, lambda r: self.fw_found(model, csc, r))

    def fw_found(self, model, csc, result):
        self.fw_search_btn.setEnabled(True)
        if isinstance(result, Exception):
            self.fw_result.setText(badge("Could not reach Samsung's server: " + str(result), "bad"))
            return
        if isinstance(result, int) or not result:
            self.fw_latest = ""
            self.fw_result.setText(badge(f"No firmware found for {model} with CSC {csc}. Check the model and CSC.", "warn"))
            return
        self.fw_latest = result
        parts = result.split("/")
        lines = [badge(f"Latest official build for {model} / {csc}", "good"), "PDA: " + html.escape(parts[0])]
        if len(parts) > 1:
            lines.append("CSC: " + html.escape(parts[1]))
        if len(parts) > 2:
            lines.append("Modem: " + html.escape(parts[2]))
        if self.fw_current:
            same = self.fw_current == parts[0]
            lines.append("Installed on the phone: " + html.escape(self.fw_current) + " " + (badge("up to date", "good") if same else badge("different from the latest", "warn")))
        self.fw_result.setText("<br>".join(lines))

    def fw_open(self):
        codes = self.fw_codes()
        if codes:
            QDesktopServices.openUrl(QUrl(f"https://samfw.com/firmware/{codes[0]}/{codes[1]}"))

    def fw_copy(self):
        if self.fw_latest:
            QGuiApplication.clipboard().setText(self.fw_latest)

    def fw_download(self):
        url = self.fw_url.text().strip()
        if not re.match(r"https?://", url):
            self.fw_log.push("Paste a link that starts with http:// or https://")
            return
        name = Path(QUrl(url).path()).name or "firmware.zip"
        path, _ = LocalPicker.save(self, "Save firmware", str(Path(self.ctx.settings["firmware_dir"]) / name))
        if not path:
            return
        self.ctx.settings.set("firmware_dir", str(Path(path).parent))
        self.fw_dl_btn.setEnabled(False)
        self.fw_stop_btn.setEnabled(True)
        self.fw_started = time.time()
        self.fw_speed = 0.0
        self.fw_last = (self.fw_started, 0)
        self.fw_log.push("Downloading to " + path)
        self.fw_downloader.start(url, path)

    def fw_stop(self):
        self.fw_downloader.stop()

    def fw_progress(self, done, total):
        now = time.time()
        last_time, last_bytes = self.fw_last
        if now - last_time >= 0.5 and done >= last_bytes:
            rate = (done - last_bytes) / (now - last_time)
            self.fw_speed = rate if self.fw_speed == 0 else 0.35 * rate + 0.65 * self.fw_speed
            self.fw_last = (now, done)
        if total > 0:
            parts = [f"Downloaded {fmt_mb(done)} of {fmt_mb(total)} ({done * 100 / total:.0f}%)"]
        else:
            parts = [f"Downloaded {fmt_mb(done)}"]
        if self.fw_speed > 0:
            parts.append(f"{self.fw_speed / 1048576:.1f} MB/s")
            if total > 0:
                parts.append(f"about {fmt_time((total - done) / self.fw_speed)} left")
        self.fw_log.status("  ·  ".join(parts))

    def fw_finished(self, ok, message):
        self.fw_dl_btn.setEnabled(True)
        self.fw_stop_btn.setEnabled(False)
        if ok:
            self.fw_log.push(f"Finished in {fmt_time(time.time() - self.fw_started)}: {message}")
            QDesktopServices.openUrl(QUrl.fromLocalFile(str(Path(message).parent)))
        else:
            self.fw_log.push(message)

    def copy(self):
        lines = [f"{k}: {v}" for k, v in self.report.get("info", self.report).items()]
        QGuiApplication.clipboard().setText("\n".join(lines))

    def export(self):
        if not self.report:
            return
        path, _ = LocalPicker.save(self, "Export report", str(Path.home() / "device-report.json"), "JSON (*.json)")
        if path:
            Path(path).write_text(json.dumps(self.report, indent=2, ensure_ascii=False), encoding="utf-8")


IMEI_SCRIPT = (
    "for k in ril.gsm.imei gsm.imei gsm.imei1 gsm.imei2 gsm.m_imei1 gsm.m_imei2 ril.imei ro.ril.gprs_imei "
    "persist.radio.imei persist.radio.imei1 persist.radio.imei2; do getprop $k; done; "
    "echo ::DUMP; dumpsys iphonesubinfo 2>&1; "
    "echo ::P1; service call iphonesubinfo 1 s16 com.android.shell 2>&1; "
    "echo ::P2; service call iphonesubinfo 2 s16 com.android.shell 2>&1; "
    "echo ::P3; service call iphonesubinfo 3 s16 com.android.shell 2>&1; "
    "echo ::P4; service call iphonesubinfo 1 i32 0 s16 com.android.shell 2>&1; "
    "echo ::P5; service call iphonesubinfo 1 i32 1 s16 com.android.shell 2>&1"
)

IMEI_ROOT_SCRIPT = (
    "echo ::DUMP; su -c 'dumpsys iphonesubinfo' 2>&1; "
    "echo ::P1; su -c 'service call iphonesubinfo 1 s16 com.android.shell' 2>&1"
)

FRP_SCRIPT = (
    "dumpsys account 2>/dev/null | grep -ci 'com.google'; echo ::OEM; getprop sys.oem_unlock_allowed; "
    "echo ::LOCK; getprop ro.boot.flash.locked"
)


class ImeiPage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "IMEI Check", "Validate an IMEI, read it from the phone and check FRP and bootloader state")
        enter = self.card("Enter IMEI")
        self.input = QLineEdit()
        self.input.setPlaceholderText("15-digit IMEI number")
        self.input.setMaxLength(15)
        self.input.textChanged.connect(self.analyse)
        self.read_btn = button("Read from phone", self.read_device, True)
        enter.addLayout(hbox(self.input, self.read_btn))
        self.count = muted("0 / 15 digits")
        enter.addWidget(self.count)
        self.found = QListWidget()
        self.found.setFixedHeight(84)
        self.found.hide()
        self.found.itemClicked.connect(lambda i: self.input.setText(i.data(Qt.UserRole)))
        enter.addWidget(self.found)
        analysis = self.card("Analysis and validation")
        self.result = rich_label()
        analysis.addWidget(self.result)
        analysis.addLayout(
            hbox(
                button("Copy IMEI", lambda: QGuiApplication.clipboard().setText(self.digits())),
                button("Check on IMEI.info", lambda: QDesktopServices.openUrl(QUrl(f"https://www.imei.info/check/?imei={self.digits()}"))),
                button("iCloud / Lost Mode check", lambda: QDesktopServices.openUrl(QUrl("https://sndeep.info/en"))),
                stretch=True,
            )
        )
        analysis.addWidget(muted("FRP lock, iCloud lock and carrier blacklist status need an online database. The buttons open trusted external lookup services."))
        self.analysis_frame = self.last
        frp = self.card("FRP and lock status of the connected phone")
        self.frp_frame = self.last
        self.frp_btn = button("Check FRP and bootloader lock", self.check_frp, True)
        frp.addLayout(hbox(self.frp_btn, stretch=True))
        self.frp_label = rich_label()
        frp.addWidget(self.frp_label)
        self.frp_frame.hide()
        self.analyse()
        self.finish()

    def digits(self):
        return re.sub(r"\D", "", self.input.text())

    def analyse(self):
        d = self.digits()
        self.count.setText(f"{len(d)} / 15 digits")
        self.analysis_frame.setVisible(bool(d))
        if not d:
            self.result.setText("")
            return
        valid = luhn_valid(d)
        kind = "Cellular mobile device" if d.startswith(("35", "86", "01")) else "Unknown / other"
        lines = [
            badge("Valid IMEI (Luhn checksum passed)", "good") if valid else badge("Invalid IMEI format or checksum", "bad"),
            "IMEI: " + html.escape(mask_imei(d, self.ctx.settings["hide_imei"])),
            "TAC (type allocation code): " + (d[:8] if len(d) >= 8 else "N/A"),
            "Device type: " + kind,
        ]
        if len(d) == 14:
            lines.append(f"Check digit for these 14 digits: {luhn_check_digit(d)}")
        self.result.setText("<br>".join(lines))

    def read_device(self):
        if not self.ctx.need_device(self, "adb"):
            return
        self.read_btn.setEnabled(False)
        shell = self.ctx.shell
        background(lambda: (run_cmd(shell(IMEI_SCRIPT), 30)[1], run_cmd(shell(IMEI_ROOT_SCRIPT), 20)[1]), self.read_done)

    def collect(self, text):
        sec = split_sections(text)
        found = imeis_from_text(sec["PROPS"]) + imeis_from_dump(sec.get("DUMP", ""))
        for key in ("P1", "P2", "P3", "P4", "P5"):
            found += imeis_from_parcel(sec.get(key, ""))
        return found

    def read_done(self, result):
        self.read_btn.setEnabled(True)
        if isinstance(result, Exception):
            return
        found = self.collect(result[0])
        if not found:
            found = self.collect(result[1])
        unique = list(dict.fromkeys(found))
        self.found.clear()
        self.found.setVisible(True)
        if not unique:
            self.found.addItem("IMEI unavailable. Some Android versions only expose it to root.")
            return
        for imei in unique:
            item = QListWidgetItem(mask_imei(imei, self.ctx.settings["hide_imei"]))
            item.setData(Qt.UserRole, imei)
            self.found.addItem(item)
        self.input.setText(unique[0])
        self.frp_label.setText("")
        self.frp_frame.show()
        self.check_frp()

    def check_frp(self):
        if not self.ctx.need_device(self, "adb"):
            return
        self.frp_btn.setEnabled(False)
        cmd = self.ctx.shell(FRP_SCRIPT)
        background(lambda: run_cmd(cmd, 25), self.frp_done)

    def frp_done(self, result):
        self.frp_btn.setEnabled(True)
        if isinstance(result, Exception):
            self.frp_label.setText(str(result))
            return
        sec = split_sections(result[1])
        first = sec["PROPS"].strip().splitlines()
        accounts = int(first[0]) if first and first[0].strip().isdigit() else None
        oem = sec.get("OEM", "").strip()
        locked, tone = interpret_locked(sec.get("LOCK", "").strip())
        if accounts is None:
            account = badge("Unknown, account access needed")
        elif accounts > 0:
            account = badge("Google account registered, FRP will be enabled", "warn")
        else:
            account = badge("No Google account found, FRP clear", "good")
        oem_text = {"1": "Yes (1)", "0": "No (0)"}.get(oem, "Not reported")
        self.frp_label.setText(
            f"{self.ctx.target.label}<br>Google account: {account}<br>OEM unlock allowed: {oem_text}<br>Bootloader: {badge(locked, tone)}"
        )


ODIN_SLOTS = [("BL", "-b"), ("AP", "-a"), ("CP", "-c"), ("CSC", "-s"), ("USERDATA", "-u")]
ODIN_PREFIXES = [("HOME_CSC_", "HOME_CSC"), ("CSC_", "CSC"), ("BL_", "BL"), ("AP_", "AP"), ("CP_", "CP"), ("USERDATA_", "USERDATA")]
FIRMWARE_SUFFIXES = (".tar", ".md5", ".tar.md5", ".lz4", ".img")


class FlashPage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "Flash" if IS_LINUX else "Sideload", "Flash a Samsung phone in Download mode using the backend selected in Settings" if IS_LINUX else "Sideload files to a phone in recovery with adb")
        files = self.card("Firmware files")
        files_frame = self.last
        self.edits = {}
        for slot, _flag in ODIN_SLOTS:
            edit = QLineEdit()
            edit.setPlaceholderText(f"{slot} file")
            self.edits[slot] = edit
            label = QLabel(slot)
            label.setFixedWidth(80)
            files.addLayout(hbox(label, edit, button("Browse…", lambda s=slot: self.browse(s)), button("✕", edit.clear)))
        self.keep = QCheckBox("Keep data (use HOME_CSC when auto-filling)")
        files.addLayout(hbox(button("Auto-fill from folder…", self.from_folder), button("Clear all", self.clear_all), self.keep, stretch=True))
        files.addWidget(muted("You can also drop firmware files or a firmware folder anywhere on the window. Files are matched by their BL_, AP_, CP_, CSC_ and HOME_CSC_ prefixes."))
        options = self.card("Phone and options")
        options_frame = self.last
        self.devices = ToolkitCombo()
        self.devices.setMinimumWidth(260)
        self.erase = QCheckBox("Erase userdata (-e)")
        self.scan_btn = button("Scan Download mode", self.scan)
        options.addLayout(hbox(self.devices, self.scan_btn, self.erase, stretch=True))
        options.addWidget(muted("Reboot-after-flash and validation come from Settings. On Linux, odin4 needs USB access: add a udev rule or start the toolkit with sudo."))
        heim = self.card("Heimdall · raw partition image")
        heim_frame = self.last
        self.partition = QLineEdit()
        self.partition.setPlaceholderText("Exact partition name from the device PIT")
        self.image_path = QLineEdit()
        self.image_path.setPlaceholderText("Uncompressed partition image")
        def browse_image():
            path = pick_file(self, "Select raw partition image", "Raw images (*.img *.bin);;All files (*)")
            if path:
                self.image_path.setText(path)
        heim.addWidget(self.partition)
        heim.addLayout(hbox(self.image_path, button("Browse…", browse_image)))
        heim.addWidget(muted("Connect only the intended Download mode device. Use the partition name from its PIT and an image built for that partition."))
        def backend_changed():
            enabled = ctx.settings["use_heimdall"]
            files_frame.setVisible(IS_LINUX and not enabled)
            options_frame.setVisible(IS_LINUX and not enabled)
            heim_frame.setVisible(IS_LINUX and enabled)
        ctx.settings.changed.connect(backend_changed)
        backend_changed()
        side = self.card("Sideload (adb)")
        self.file_btn = button("File", self.sideload)
        self.stop_side = button("Stop", self.stop, danger=True)
        self.stop_side.setEnabled(False)
        side.addLayout(hbox(self.file_btn, self.stop_side, stretch=True))
        side.addWidget(muted("Pick a file and run adb sideload on it. The phone must be in recovery with Apply update or ADB Sideload on. Use this for ROM files or bootlogos, NOT stock rom."))
        run = self.card("Flash")
        run_frame = self.last
        self.flash_btn = button("Start flashing", self.flash, True)
        self.stop_btn = button("Stop", self.stop, danger=True)
        self.stop_btn.setEnabled(False)
        run.addLayout(hbox(self.flash_btn, self.stop_btn, stretch=True))
        out = self.card("Output")
        self.log = LogView(ctx)
        out.addWidget(self.log)
        out.addLayout(self.log.tools())
        if not IS_LINUX:
            for frame in (files_frame, options_frame, run_frame):
                frame.hide()
        self.queue = Queue(self)
        self.queue.line.connect(self.log.push)
        self.queue.finished.connect(self.flash_done)
        self.beat = QTimer(self)
        self.beat.timeout.connect(self.heartbeat)
        self.beat_seconds = 0
        self.finish()

    def odin(self):
        path = find_tool("odin4")
        if not path:
            QMessageBox.warning(self, APP, "odin4 was not found. Set its location in Settings. It is a Linux binary.")
        return path

    def browse(self, slot):
        path = pick_file(self, f"Select {slot} file", "Firmware (*.tar *.md5 *.tar.md5 *.lz4 *.img);;All files (*)")
        if path:
            self.edits[slot].setText(path)

    def clear_all(self):
        for edit in self.edits.values():
            edit.clear()

    def from_folder(self):
        folder = LocalPicker.folder(self, "Firmware folder", str(Path.home()))
        if folder:
            self.assign([folder])

    def assign(self, paths):
        files = []
        for p in paths:
            path = Path(p)
            files += sorted(x for x in path.iterdir() if x.is_file()) if path.is_dir() else [path]
        picked = {}
        for f in files:
            up = f.name.upper()
            for prefix, slot in ODIN_PREFIXES:
                if up.startswith(prefix) and up.endswith(FIRMWARE_SUFFIXES):
                    picked.setdefault(slot, str(f))
                    break
        home = picked.pop("HOME_CSC", None)
        if home and (self.keep.isChecked() or "CSC" not in picked):
            picked["CSC"] = home
        for slot, path in picked.items():
            self.edits[slot].setText(path)
        self.log.push("Matched slots: " + (", ".join(picked) if picked else "none"))

    def scan(self):
        odin = self.odin()
        if not odin:
            return
        self.scan_btn.setEnabled(False)
        background(lambda: run_cmd([odin, "-l"], 15), self.scan_done)

    def scan_done(self, result):
        self.scan_btn.setEnabled(True)
        text = result[1] if not isinstance(result, Exception) else str(result)
        found = [l.strip() for l in text.splitlines() if l.strip().startswith("/dev/")]
        self.devices.clear()
        self.devices.addItems(found)
        if found:
            self.log.push(f"Found {len(found)} phone(s) in Download mode")
        else:
            self.log.push("No Download mode phone found")
            if text:
                self.log.push(text)

    def flash(self):
        if self.ctx.settings["use_heimdall"]:
            tool = find_tool("heimdall")
            partition = self.partition.text().strip()
            image = Path(self.image_path.text().strip()).expanduser()
            if not tool:
                QMessageBox.warning(self, APP, "Set the Heimdall executable in Settings.")
                return
            if not re.fullmatch(r"[A-Z0-9_]+", partition) or not image.is_file() or image.suffix.lower() not in (".img", ".bin"):
                QMessageBox.warning(self, APP, "Select a raw .img or .bin and enter the uppercase PIT partition name or numeric ID.")
                return
            args = [tool, "flash", "--" + partition, str(image.resolve())]
            if not self.ctx.settings["reboot_after_flash"]:
                args.append("--no-reboot")
            if self.ctx.confirm(self, f"Flash {image.name} to {partition} on the attached Download mode device?"):
                self.set_busy(True)
                self.queue.start([(shlex.join(args), args)])
            return
        odin = self.odin()
        if not odin:
            return
        args = [odin]
        chosen = []
        for slot, flag in ODIN_SLOTS:
            path = self.edits[slot].text().strip()
            if path:
                if not Path(path).is_file():
                    QMessageBox.warning(self, APP, f"{slot} file does not exist:\n{path}")
                    return
                args += [flag, path]
                chosen.append(slot)
        if not chosen:
            QMessageBox.information(self, APP, "Pick at least one firmware file.")
            return
        s = self.ctx.settings
        if s["reboot_after_flash"]:
            args.append("--reboot")
        if s["validate"]:
            args.append("-V")
        if self.erase.isChecked():
            args.append("-e")
        if self.devices.currentText():
            args += ["-d", self.devices.currentText()]
        if not self.ctx.confirm(self, f"Flash {', '.join(chosen)} now? Do not unplug the phone while flashing."):
            return
        self.set_busy(True)
        self.queue.start([("odin4 " + " ".join(shlex.quote(a) for a in args[1:]), args)])

    def sideload(self):
        adb = find_tool("adb")
        if not adb:
            QMessageBox.warning(self, APP, "adb was not found. Set its location in Settings.")
            return
        path = pick_file(self, "File to sideload", "Update packages (*.zip);;All files (*)")
        if not path:
            return
        target = self.ctx.target
        waiting = [d for d in self.ctx.monitor.devices if d.mode == "adb" and d.state == "sideload"]
        serial = waiting[0].serial if waiting else (target.serial if target and target.mode == "adb" else None)
        if not waiting:
            self.log.push("No phone in sideload mode detected. In recovery, choose Apply update from ADB first.")
        if not self.ctx.confirm(self, f"Sideload {Path(path).name} now?"):
            return
        args = [adb] + (["-s", serial] if serial else []) + ["sideload", path]
        self.set_busy(True)
        self.log.push("Sideloading. Large files take several minutes and adb prints no progress here, so watch the phone screen.")
        self.beat_seconds = 0
        self.beat.start(15000)
        self.queue.start([("adb sideload " + path, args)])

    def heartbeat(self):
        if not self.queue.active:
            self.beat.stop()
            return
        self.beat_seconds += 15
        self.log.push(f"Still sideloading… {self.beat_seconds} s")

    def stop(self):
        self.queue.stop()

    def set_busy(self, busy):
        self.flash_btn.setEnabled(not busy)
        self.file_btn.setEnabled(not busy)
        self.stop_btn.setEnabled(busy)
        self.stop_side.setEnabled(busy)

    def flash_done(self, ok):
        self.beat.stop()
        self.set_busy(False)
        self.log.push("Finished" if ok else "Stopped or failed")


class InstallPage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "Install", "Install one or many APKs, or a split set, from your PC")
        files = self.card("APK files")
        self.list = QListWidget()
        self.list.setSelectionMode(QAbstractItemView.ExtendedSelection)
        self.list.setMinimumHeight(170)
        files.addWidget(self.list)
        files.addLayout(hbox(button("Add APKs…", self.add_dialog), button("Remove selected", self.remove), button("Clear", self.list.clear), stretch=True))
        files.addWidget(muted("Drop .apk files anywhere on the window to add them."))
        options = self.card("Options")
        self.split = QCheckBox("Install the listed APKs as one split set")
        self.downgrade = QCheckBox("Allow downgrade (-d)")
        self.grant = QCheckBox("Grant all permissions (-g)")
        self.bypass = QCheckBox("Bypass low target SDK block (--bypass-low-target-sdk-block)")
        self.bypass.setToolTip("Lets Android 14 and newer install old apps that target an SDK below 23. It is skipped automatically on older phones, which do not have this block.")
        self.everyone = QCheckBox("Install on every connected phone")
        for box in (self.split, self.downgrade, self.grant, self.bypass, self.everyone):
            options.addWidget(box)
        run = self.card("Install")
        self.install_btn = button("Install", self.install, True)
        self.stop_btn = button("Stop", self.stop, danger=True)
        self.stop_btn.setEnabled(False)
        run.addLayout(hbox(self.install_btn, self.stop_btn, stretch=True))
        self.log = LogView(ctx, 200)
        run.addWidget(self.log)
        run.addLayout(self.log.tools())
        self.queue = Queue(self)
        self.queue.line.connect(self.log.push)
        self.queue.finished.connect(self.done)
        self.sdk = {}
        self.everyone.toggled.connect(lambda _checked: self.refresh_bypass())
        ctx.targetChanged.connect(self.refresh_bypass)
        self.finish()

    def on_show(self):
        self.refresh_bypass()

    def refresh_bypass(self):
        ctx = self.ctx
        if self.everyone.isChecked():
            serials = [d.serial for d in ctx.monitor.devices if d.mode == "adb" and d.ready]
        else:
            serials = [ctx.target.serial] if ctx.target and ctx.target.mode == "adb" and ctx.target.ready else []
        adb = find_tool("adb")
        missing = [x for x in serials if x not in self.sdk]
        if adb and missing:
            background(lambda: {x: run_cmd([adb, "-s", x, "shell", "getprop", "ro.build.version.sdk"], 10)[1].strip() for x in missing}, lambda r: self.sdk_loaded(r, serials))
        else:
            self.apply_bypass(serials)

    def sdk_loaded(self, result, serials):
        if isinstance(result, Exception):
            return
        for serial, value in result.items():
            if value.isdigit():
                self.sdk[serial] = int(value)
        self.apply_bypass(serials)

    def apply_bypass(self, serials):
        levels = [self.sdk[x] for x in serials if x in self.sdk]
        old = bool(serials) and len(levels) == len(serials) and all(level < 34 for level in levels)
        self.bypass.setVisible(not old)
        if old:
            self.bypass.setChecked(False)

    def add_paths(self, paths):
        existing = {self.list.item(i).data(Qt.UserRole) for i in range(self.list.count())}
        for p in paths:
            if p not in existing and p.lower().endswith(".apk"):
                item = QListWidgetItem(Path(p).name)
                item.setData(Qt.UserRole, p)
                item.setToolTip(p)
                self.list.addItem(item)

    def add_dialog(self):
        paths, _ = LocalPicker.open_files(self, "Select APKs", str(Path.home()), "APK (*.apk)")
        self.add_paths(paths)

    def remove(self):
        for item in self.list.selectedItems():
            self.list.takeItem(self.list.row(item))

    def install(self):
        ctx = self.ctx
        paths = [self.list.item(i).data(Qt.UserRole) for i in range(self.list.count())]
        if not paths:
            QMessageBox.information(self, APP, "Add at least one APK.")
            return
        if self.everyone.isChecked():
            serials = [d.serial for d in ctx.monitor.devices if d.mode == "adb" and d.ready]
            if not find_tool("adb") or not serials:
                QMessageBox.warning(self, APP, "No ready adb phones found.")
                return
        else:
            if not ctx.need_device(self, "adb"):
                return
            serials = [ctx.target.serial]
        adb = find_tool("adb")
        self.install_btn.setEnabled(False)
        if not self.bypass.isChecked():
            self.build_jobs(adb, serials, paths, {})
            return
        self.log.push("Checking Android versions…")
        background(lambda: {x: run_cmd([adb, "-s", x, "shell", "getprop", "ro.build.version.sdk"], 10)[1].strip() for x in serials}, lambda r: self.build_jobs(adb, serials, paths, {} if isinstance(r, Exception) else r))

    def build_jobs(self, adb, serials, paths, sdk):
        base = ["-r"] + (["-d"] if self.downgrade.isChecked() else []) + (["-g"] if self.grant.isChecked() else [])
        jobs = []
        for serial in serials:
            flags = list(base)
            if self.bypass.isChecked():
                level = int(sdk.get(serial, "0")) if str(sdk.get(serial, "")).isdigit() else 0
                if level >= 34:
                    flags.append("--bypass-low-target-sdk-block")
                else:
                    self.log.push(f"{serial}: bypass skipped, this phone runs Android SDK {level or 'unknown'} and only Android 14 (SDK 34) and newer has the block")
            if self.split.isChecked():
                jobs.append((f"{len(paths)} APKs as one split set on {serial}", [adb, "-s", serial, "install-multiple"] + flags + paths))
            else:
                for p in paths:
                    jobs.append((f"{Path(p).name} on {serial}", [adb, "-s", serial, "install"] + flags + [p]))
        self.stop_btn.setEnabled(True)
        self.queue.start(jobs)

    def stop(self):
        self.queue.stop()

    def done(self, ok):
        self.install_btn.setEnabled(True)
        self.stop_btn.setEnabled(False)
        self.log.push("Finished" if ok else "Finished with errors or stopped")


class AppsPage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "Apps", "Search, debloat, disable and extract apps on the phone")
        top = self.card()
        self.filter = QLineEdit()
        self.filter.setPlaceholderText("Search packages")
        self.filter.textChanged.connect(self.apply_filter)
        self.kind = ToolkitCombo()
        self.kind.addItems(["All", "User apps", "System apps", "Disabled"])
        self.kind.currentIndexChanged.connect(self.apply_filter)
        top.addLayout(hbox(self.filter, self.kind, button("Load apps", self.load, True)))
        self.list = QListWidget()
        self.list.setMinimumHeight(360)
        top.addWidget(self.list)
        self.count = muted("")
        top.addWidget(self.count)
        top.addLayout(hbox(button("Check visible", lambda: self.mark(True)), button("Uncheck all", lambda: self.mark(False)), button("Export list…", self.export), stretch=True))
        actions = self.card("Actions on checked apps")
        actions.addLayout(
            hbox(
                button("Uninstall (user 0)", lambda: self.act("Uninstall", "pm uninstall --user 0 {}", True), danger=True),
                button("Disable", lambda: self.act("Disable", "pm disable-user --user 0 {}", True)),
                button("Enable", lambda: self.act("Enable", "pm enable {}", False)),
                button("Clear data", lambda: self.act("Clear data", "pm clear {}", True)),
                button("Force stop", lambda: self.act("Force stop", "am force-stop {}", False)),
                button("Extract APK…", self.extract),
                stretch=True,
            )
        )
        self.log = LogView(ctx, 180)
        actions.addWidget(self.log)
        self.queue = Queue(self)
        self.queue.line.connect(self.log.push)
        self.queue.finished.connect(self.after)
        self.reload_after = False
        self.finish()

    def load(self):
        if not self.ctx.need_device(self, "adb"):
            return
        cmd = self.ctx.shell("pm list packages -f; echo ::USER; pm list packages -3; echo ::OFF; pm list packages -d")
        self.count.setText("Loading…")
        background(lambda: run_cmd(cmd, 40), self.loaded)

    def loaded(self, result):
        if isinstance(result, Exception):
            self.count.setText(str(result))
            return
        sec = split_sections(result[1])
        user = {l.removeprefix("package:").strip() for l in sec.get("USER", "").splitlines()}
        off = {l.removeprefix("package:").strip() for l in sec.get("OFF", "").splitlines()}
        entries = []
        for line in sec["PROPS"].splitlines():
            if line.startswith("package:"):
                path, _, pkg = line[8:].rpartition("=")
                if pkg:
                    entries.append((pkg.strip(), path, pkg.strip() in user, pkg.strip() in off))
        self.list.clear()
        for pkg, path, is_user, disabled in sorted(entries):
            item = QListWidgetItem(pkg + ("   [disabled]" if disabled else ""))
            item.setFlags(item.flags() | Qt.ItemIsUserCheckable)
            item.setCheckState(Qt.Unchecked)
            item.setData(Qt.UserRole, (pkg, path, is_user, disabled))
            self.list.addItem(item)
        self.apply_filter()

    def apply_filter(self):
        text = self.filter.text().strip().lower()
        kind = self.kind.currentIndex()
        shown = 0
        for i in range(self.list.count()):
            item = self.list.item(i)
            pkg, _path, is_user, disabled = item.data(Qt.UserRole)
            ok = text in pkg.lower() and (kind == 0 or (kind == 1 and is_user) or (kind == 2 and not is_user) or (kind == 3 and disabled))
            item.setHidden(not ok)
            shown += ok
        self.count.setText(f"{shown} shown of {self.list.count()}")

    def mark(self, state):
        for i in range(self.list.count()):
            item = self.list.item(i)
            item.setCheckState(Qt.Checked if state and not item.isHidden() else Qt.Unchecked)

    def checked(self):
        return [self.list.item(i).data(Qt.UserRole) for i in range(self.list.count()) if self.list.item(i).checkState() == Qt.Checked]

    def export(self):
        path, _ = LocalPicker.save(self, "Export package list", str(Path.home() / "packages.txt"))
        if path:
            Path(path).write_text("\n".join(self.list.item(i).data(Qt.UserRole)[0] for i in range(self.list.count())), encoding="utf-8")

    def act(self, title, template, dangerous):
        packages = self.checked()
        if not packages or not self.ctx.need_device(self, "adb"):
            return
        if dangerous and not self.ctx.confirm(self, f"{title} {len(packages)} app(s) on {self.ctx.target.label}?"):
            return
        jobs = [(f"{title} {p[0]}", self.ctx.shell(template.format(shlex.quote(p[0])))) for p in packages]
        self.reload_after = True
        self.queue.start(jobs)

    def extract(self):
        packages = self.checked()
        if not packages or not self.ctx.need_device(self, "adb"):
            return
        folder = LocalPicker.folder(self, "Save APKs to", str(Path.home()))
        if not folder:
            return
        jobs = [(f"Extract {p[0]}", self.ctx.adb("pull", p[1], str(Path(folder) / f"{p[0]}.apk"))) for p in packages]
        self.reload_after = False
        self.queue.start(jobs)

    def after(self, _ok):
        if self.reload_after:
            self.reload_after = False
            self.load()


POWER_ACTIONS = [
    ("Reboot", "Restart normally", ("reboot",), ("reboot",)),
    ("Recovery", "Restart into recovery", ("reboot", "recovery"), ("reboot", "recovery")),
    ("Bootloader", "Restart into the bootloader or fastboot screen", ("reboot", "bootloader"), ("reboot", "bootloader")),
    ("Download mode", "Samsung Download mode for odin", ("reboot", "download"), None),
    ("Fastbootd", "Userspace fastboot", ("reboot", "fastboot"), ("reboot", "fastboot")),
    ("EDL", "Qualcomm emergency download mode", ("reboot", "edl"), ("oem", "edl")),
    ("Soft reboot", "Restart only the Android framework (root)", ("shell", "su -c 'setprop ctl.restart zygote'"), None),
    ("Shut down", "Power the phone off", ("shell", "reboot -p"), None),
]


class PowerPage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "Power", "Reboot, recovery, Download mode, bootloader and shutdown")
        grid_card = self.card("Actions")
        grid = QGridLayout()
        grid.setSpacing(10)
        for i, (label, desc, adb_args, fb_args) in enumerate(POWER_ACTIONS):
            b = button(f"{label}\n{desc}")
            b.setProperty("card", True)
            b.clicked.connect(lambda _c=False, l=label, a=adb_args, f=fb_args: self.run(l, a, f))
            grid.addWidget(b, i // 2, i % 2)
        grid_card.addLayout(grid)
        out = self.card("Output")
        self.log = LogView(ctx, 150)
        out.addWidget(self.log)
        self.stream = Stream(self)
        self.stream.line.connect(self.log.push)
        self.finish()

    def run(self, label, adb_args, fb_args):
        ctx = self.ctx
        target = ctx.target
        if not target:
            QMessageBox.warning(self, APP, "Select a phone in the sidebar.")
            return
        if target.mode == "fastboot":
            if not fb_args:
                QMessageBox.information(self, APP, f"{label} is not available in fastboot mode.")
                return
            if not ctx.need_device(self, "fastboot"):
                return
            cmd = ctx.fastboot(*fb_args)
        else:
            if not ctx.need_device(self, "adb"):
                return
            cmd = ctx.adb(*adb_args)
        if not ctx.confirm(self, f"{label} on {target.label}?"):
            return
        self.log.push(f"{label} on {target.label}")
        self.stream.start(cmd)


class FilesPage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "Files", "Browse the phone storage, pull and push files")
        card = self.card()
        self.path = QLineEdit("/sdcard/")
        self.path.returnPressed.connect(self.refresh)
        card.addLayout(hbox(button("Up", self.up), self.path, button("Go", self.refresh, True)))
        self.list = QListWidget()
        self.list.setSelectionMode(QAbstractItemView.ExtendedSelection)
        self.list.setMinimumHeight(340)
        self.list.itemDoubleClicked.connect(self.open_item)
        card.addWidget(self.list)
        card.addLayout(
            hbox(
                button("Pull selected…", self.pull),
                button("Push files…", self.push),
                button("New folder", self.mkdir),
                button("Delete", self.delete, danger=True),
                stretch=True,
            )
        )
        self.log = LogView(ctx, 130)
        card.addWidget(self.log)
        self.queue = Queue(self)
        self.queue.line.connect(self.log.push)
        self.queue.line.connect(self.track_push)
        self.queue.finished.connect(self.queue_finished)
        self.push_sizes = []
        self.push_remote = []
        self.push_index = -1
        self.push_started = 0.0
        self.push_speed = 0.0
        self.push_last = (0.0, 0)
        self.push_polling = False
        self.push_timer = QTimer(self)
        self.push_timer.timeout.connect(self.poll_push)
        self.auto_timer = QTimer(self)
        self.auto_timer.timeout.connect(self.auto_refresh)
        self.listing = False
        self.listing_key = None
        ctx.targetChanged.connect(self.auto_refresh)
        self.finish()

    def cwd(self):
        return posixpath.normpath(self.path.text().strip() or "/")

    def refresh(self, silent=False):
        if silent:
            target = self.ctx.target
            if self.listing or not (target and target.mode == "adb" and target.ready and find_tool("adb")):
                return
        elif not self.ctx.need_device(self, "adb"):
            return
        self.listing = True
        path = self.cwd()
        cmd = self.ctx.shell("ls -la " + shlex.quote(path.rstrip("/") + "/"))
        background(lambda: run_cmd(cmd, 20), lambda r: self.listed(r, path))

    def auto_refresh(self):
        if self.isVisible() and not self.queue.active:
            self.refresh(True)

    def showEvent(self, event):
        super().showEvent(event)
        self.auto_timer.start(3000)
        self.refresh(True)

    def hideEvent(self, event):
        super().hideEvent(event)
        self.auto_timer.stop()

    def listed(self, result, path=None):
        self.listing = False
        if isinstance(result, Exception) or (path is not None and path != self.cwd()):
            return
        entries = []
        for line in result[1].splitlines():
            m = re.search(r"(\d{4}-\d{2}-\d{2})\s+(\d{2}:\d{2})\s+(.*)$", line)
            if not m or not line or line[0] not in "dl-":
                continue
            name = m.group(3).split(" -> ")[0]
            if name in (".", ".."):
                continue
            size = re.search(r"(\d+)\s+\d{4}-\d{2}-\d{2}", line)
            entries.append((name, line[0] in "dl", int(size.group(1)) if size else 0))
        ordered = sorted(entries, key=lambda e: (not e[1], e[0].lower()))
        message = result[1].splitlines()[0] if not entries and result[1] else ""
        key = (path, tuple(ordered), message)
        if key == self.listing_key:
            return
        self.listing_key = key
        keep = {i.data(Qt.UserRole)[0] for i in self.list.selectedItems() if i.data(Qt.UserRole)}
        scroll = self.list.verticalScrollBar().value()
        self.list.clear()
        if message:
            self.list.addItem(message)
        for name, is_dir, size in ordered:
            text = f"📁  {name}" if is_dir else f"📄  {name}    {self.human(size)}"
            item = QListWidgetItem(text)
            item.setData(Qt.UserRole, (name, is_dir))
            self.list.addItem(item)
            if name in keep:
                item.setSelected(True)
        self.list.verticalScrollBar().setValue(scroll)

    @staticmethod
    def human(size):
        for unit in ("B", "KB", "MB", "GB"):
            if size < 1024 or unit == "GB":
                return f"{size:.0f} {unit}" if unit == "B" else f"{size:.1f} {unit}"
            size /= 1024

    def up(self):
        self.path.setText(posixpath.dirname(self.cwd()) or "/")
        self.refresh()

    def open_item(self, item):
        data = item.data(Qt.UserRole)
        if data and data[1]:
            self.path.setText(posixpath.join(self.cwd(), data[0]))
            self.refresh()

    def selected(self):
        return [i.data(Qt.UserRole) for i in self.list.selectedItems() if i.data(Qt.UserRole)]

    def pull(self):
        items = self.selected()
        if not items or not self.ctx.need_device(self, "adb"):
            return
        folder = LocalPicker.folder(self, "Save to", str(Path.home()))
        if folder:
            self.queue.start([(f"Pull {n}", self.ctx.adb("pull", posixpath.join(self.cwd(), n), folder)) for n, _d in items])

    def push(self):
        if not self.ctx.need_device(self, "adb"):
            return
        paths, _ = LocalPicker.open_files(self, "Files to push", str(Path.home()))
        if not paths:
            return
        folder = self.cwd().rstrip("/") + "/"
        self.push_sizes = [Path(p).stat().st_size for p in paths]
        self.push_remote = [folder + Path(p).name for p in paths]
        self.push_index = -1
        self.push_started = time.time()
        self.push_speed = 0.0
        self.push_last = (self.push_started, 0)
        self.push_polling = False
        total = sum(self.push_sizes)
        self.log.push(f"Pushing {len(paths)} file(s), {fmt_mb(total)} in total")
        self.queue.start([(f"Push {Path(p).name}", self.ctx.adb("push", p, folder)) for p in paths])

    def track_push(self, line):
        if self.push_sizes and line.startswith("> Push "):
            self.push_index += 1
            self.push_last = (time.time(), sum(self.push_sizes[: self.push_index]))
            self.push_polling = False
            self.log.status("Starting transfer…")
            if not self.push_timer.isActive():
                self.push_timer.start(1000)

    def poll_push(self):
        if not self.queue.active or self.push_polling or not 0 <= self.push_index < len(self.push_sizes):
            return
        self.push_polling = True
        index = self.push_index
        remote = shlex.quote(self.push_remote[index])
        cmd = self.ctx.shell(f"stat -c %s {remote} 2>/dev/null || ls -l {remote}")
        background(lambda: run_cmd(cmd, 5), lambda r: self.push_progress(index, r))

    def push_progress(self, index, result):
        self.push_polling = False
        if isinstance(result, Exception) or index != self.push_index or not self.queue.active:
            return
        output = result[1].strip()
        first = output.splitlines()[0].strip() if output else ""
        size = None
        if first.isdigit():
            size = int(first)
        else:
            m = re.search(r"(\d+)\s+\d{4}-\d{2}-\d{2}", output)
            if m:
                size = int(m.group(1))
        if size is None:
            return
        total = sum(self.push_sizes)
        done = sum(self.push_sizes[:index]) + min(size, self.push_sizes[index])
        now = time.time()
        last_time, last_bytes = self.push_last
        if now > last_time and done >= last_bytes:
            rate = (done - last_bytes) / (now - last_time)
            self.push_speed = rate if self.push_speed == 0 else 0.35 * rate + 0.65 * self.push_speed
        self.push_last = (now, done)
        parts = [f"Pushed {fmt_mb(done)} of {fmt_mb(total)} ({done * 100 / total if total else 100:.0f}%)"]
        if self.push_speed > 0:
            parts.append(f"{self.push_speed / 1048576:.1f} MB/s")
            parts.append(f"about {fmt_time((total - done) / self.push_speed)} left")
        if len(self.push_sizes) > 1:
            parts.append(f"file {index + 1} of {len(self.push_sizes)}")
        self.log.status("  ·  ".join(parts))

    def queue_finished(self, ok):
        self.push_timer.stop()
        if self.push_sizes:
            total = sum(self.push_sizes)
            took = max(0.1, time.time() - self.push_started)
            if ok:
                self.log.push(f"Pushed {len(self.push_sizes)} file(s), {fmt_mb(total)} in {fmt_time(took)} (average {total / 1048576 / took:.1f} MB/s)")
            self.push_sizes = []
        self.refresh(True)

    def mkdir(self):
        from PySide6.QtWidgets import QInputDialog

        name, ok = QInputDialog.getText(self, APP, "Folder name")
        if ok and name.strip() and self.ctx.need_device(self, "adb"):
            self.queue.start([("Create " + name, self.ctx.shell("mkdir -p " + shlex.quote(posixpath.join(self.cwd(), name.strip()))))])

    def delete(self):
        items = self.selected()
        if not items or not self.ctx.need_device(self, "adb"):
            return
        if QMessageBox.question(self, APP, f"Permanently delete {len(items)} item(s) from the phone?") != QMessageBox.Yes:
            return
        self.queue.start([(f"Delete {n}", self.ctx.shell("rm -rf " + shlex.quote(posixpath.join(self.cwd(), n)))) for n, _d in items])


class LogcatPage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "Logcat", "Live log from the phone with level and text filtering")
        card = self.card()
        self.level = ToolkitCombo()
        for name, code in (("Verbose", "V"), ("Debug", "D"), ("Info", "I"), ("Warning", "W"), ("Error", "E")):
            self.level.addItem(name, code)
        self.level.setCurrentIndex(2)
        self.filter = QLineEdit()
        self.filter.setPlaceholderText("Only lines containing…")
        self.paused = QCheckBox("Pause")
        self.start_btn = button("Start", self.start, True)
        self.stop_btn = button("Stop", self.stop)
        self.stop_btn.setEnabled(False)
        card.addLayout(hbox(self.level, self.filter, self.paused, self.start_btn, self.stop_btn, button("Clear phone buffer", self.clear_device)))
        self.log = LogView(ctx, 520)
        card.addWidget(self.log)
        card.addLayout(self.log.tools())
        self.stream = Stream(self)
        self.stream.line.connect(self.line)
        self.stream.finished.connect(lambda _c: self.set_running(False))
        self.finish()

    def set_running(self, running):
        self.start_btn.setEnabled(not running)
        self.stop_btn.setEnabled(running)

    def start(self):
        if not self.ctx.need_device(self, "adb"):
            return
        self.stream.stop()
        self.set_running(True)
        self.stream.start(self.ctx.adb("logcat", "-v", "time", "*:" + self.level.currentData()))

    def stop(self):
        self.stream.stop()

    def line(self, text):
        needle = self.filter.text().strip().lower()
        if self.paused.isChecked() or (needle and needle not in text.lower()):
            return
        self.log.push(text)

    def clear_device(self):
        if self.ctx.need_device(self, "adb"):
            cmd = self.ctx.adb("logcat", "-c")
            background(lambda: run_cmd(cmd, 10), lambda _r: self.log.push("Phone log buffer cleared"))


class WirelessPage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "Wireless", "Connect to phones over Wi-Fi with adb")
        connect = self.card("Connect")
        self.address = QLineEdit(ctx.settings["last_wifi"])
        self.address.setPlaceholderText("192.168.1.20:5555")
        connect.addLayout(hbox(self.address, button("Connect", self.connect, True), button("Disconnect", self.disconnect), button("Disconnect all", self.disconnect_all)))
        pair = self.card("Pair (Android 11 and newer)")
        self.pair_address = QLineEdit()
        self.pair_address.setPlaceholderText("IP:port shown in Wireless debugging")
        self.pair_code = QLineEdit()
        self.pair_code.setPlaceholderText("6-digit code")
        self.pair_code.setMaximumWidth(160)
        pair.addLayout(hbox(self.pair_address, self.pair_code, button("Pair", self.pair, True)))
        usb = self.card("From a USB-connected phone")
        usb.addLayout(hbox(button("Enable TCP/IP on 5555", self.tcpip), button("Find phone IP", self.find_ip), stretch=True))
        self.log = LogView(ctx, 200)
        usb.addWidget(self.log)
        self.queue = Queue(self)
        self.queue.line.connect(self.log.push)
        self.queue.finished.connect(lambda _ok: ctx.monitor.refresh())
        self.finish()

    def adb(self):
        path = find_tool("adb")
        if not path:
            QMessageBox.warning(self, APP, "adb was not found. Set its location in Settings.")
        return path

    def connect(self):
        adb = self.adb()
        addr = self.address.text().strip()
        if adb and addr:
            self.ctx.settings.set("last_wifi", addr)
            self.queue.start([("adb connect " + addr, [adb, "connect", addr])])

    def disconnect(self):
        adb = self.adb()
        addr = self.address.text().strip()
        if adb and addr:
            self.queue.start([("adb disconnect " + addr, [adb, "disconnect", addr])])

    def disconnect_all(self):
        adb = self.adb()
        if adb:
            self.queue.start([("adb disconnect", [adb, "disconnect"])])

    def pair(self):
        adb = self.adb()
        addr, code = self.pair_address.text().strip(), self.pair_code.text().strip()
        if adb and addr and code:
            self.queue.start([("adb pair " + addr, [adb, "pair", addr, code])])

    def tcpip(self):
        if self.ctx.need_device(self, "adb"):
            self.queue.start([("adb tcpip 5555", self.ctx.adb("tcpip", "5555"))])

    def find_ip(self):
        if self.ctx.need_device(self, "adb"):
            self.queue.start([("ip route", self.ctx.shell("ip route"))])


class ScreenPage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "Screen", "Screenshots and live mirroring with scrcpy")
        shot = self.card("Screenshot")
        self.preview = QLabel("No screenshot yet")
        self.preview.setAlignment(Qt.AlignCenter)
        self.preview.setMinimumHeight(320)
        self.image = None
        shot.addLayout(hbox(button("Capture", self.capture, True), button("Copy", self.copy), button("Save as…", self.save_as), button("Open folder", self.open_folder), stretch=True))
        shot.addWidget(self.preview)
        self.note = muted("")
        shot.addWidget(self.note)
        mirror = self.card("Mirror and control (scrcpy)")
        self.max_size = ToolkitCombo()
        self.max_size.addItems(["Original size", "1920", "1280", "1024", "800"])
        self.bitrate = QSpinBox()
        self.bitrate.setRange(1, 64)
        self.bitrate.setValue(8)
        self.bitrate.setSuffix(" Mbps")
        self.screen_off = QCheckBox("Turn phone screen off")
        self.awake = QCheckBox("Stay awake")
        self.top = QCheckBox("Always on top")
        self.record = QLineEdit()
        self.record.setPlaceholderText("Optional: record to file (.mp4)")
        mirror.addLayout(hbox(QLabel("Max size"), self.max_size, QLabel("Bitrate"), self.bitrate, stretch=True))
        mirror.addLayout(hbox(self.screen_off, self.awake, self.top, stretch=True))
        mirror.addLayout(hbox(self.record, button("Browse…", self.pick_record)))
        mirror.addLayout(hbox(button("Launch scrcpy", self.launch, True), stretch=True))
        self.finish()

    def capture(self):
        if not self.ctx.need_device(self, "adb"):
            return
        cmd = self.ctx.adb("exec-out", "screencap", "-p")
        self.note.setText("Capturing…")
        background(lambda: run_bytes(cmd, 25), self.captured)

    def captured(self, result):
        if isinstance(result, Exception) or result[0] != 0:
            self.note.setText("Capture failed")
            return
        image = QImage.fromData(result[1])
        if image.isNull():
            self.note.setText("The phone returned an unreadable image")
            return
        self.image = image
        self.show_image()
        folder = Path(self.ctx.settings["screenshot_dir"])
        try:
            folder.mkdir(parents=True, exist_ok=True)
            path = folder / f"phone-{datetime.now():%Y%m%d-%H%M%S}.png"
            image.save(str(path))
            self.note.setText("Saved to " + str(path))
        except OSError:
            self.note.setText("Captured, but could not save to the screenshot folder")

    def show_image(self):
        if self.image:
            self.preview.setPixmap(QPixmap.fromImage(self.image).scaledToHeight(520, Qt.SmoothTransformation))

    def copy(self):
        if self.image:
            QGuiApplication.clipboard().setImage(self.image)

    def save_as(self):
        if self.image:
            path, _ = LocalPicker.save(self, "Save screenshot", str(Path.home() / "screenshot.png"), "PNG (*.png)")
            if path:
                self.image.save(path)

    def open_folder(self):
        QDesktopServices.openUrl(QUrl.fromLocalFile(self.ctx.settings["screenshot_dir"]))

    def pick_record(self):
        path, _ = LocalPicker.save(self, "Record to", str(Path.home() / "phone.mp4"), "MP4 (*.mp4)")
        if path:
            self.record.setText(path)

    def launch(self):
        scrcpy = find_tool("scrcpy")
        if not scrcpy:
            QMessageBox.warning(self, APP, "scrcpy was not found. Install it from github.com/Genymobile/scrcpy or set its location in Settings.")
            return
        args = []
        if self.ctx.target and self.ctx.target.mode == "adb":
            args += ["-s", self.ctx.target.serial]
        if self.max_size.currentIndex() > 0:
            args += ["-m", self.max_size.currentText()]
        args += ["-b", f"{self.bitrate.value()}M"]
        if self.screen_off.isChecked():
            args.append("-S")
        if self.awake.isChecked():
            args.append("-w")
        if self.top.isChecked():
            args.append("--always-on-top")
        if self.record.text().strip():
            args += ["-r", self.record.text().strip()]
        subprocess.Popen(
            [scrcpy] + args,
            stdin=subprocess.DEVNULL,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            creationflags=NO_WINDOW,
            start_new_session=os.name != "nt",
        )


class HistoryLine(QLineEdit):
    def __init__(self):
        super().__init__()
        self.history = []
        self.index = 0

    def remember(self, text):
        if text in self.history:
            self.history.remove(text)
        self.history.append(text)
        self.history = self.history[-100:]
        self.index = len(self.history)

    def keyPressEvent(self, event):
        if event.key() == Qt.Key_Up and self.history:
            self.index = max(0, self.index - 1)
            self.setText(self.history[self.index])
        elif event.key() == Qt.Key_Down and self.history:
            self.index = min(len(self.history), self.index + 1)
            self.setText(self.history[self.index] if self.index < len(self.history) else "")
        else:
            super().keyPressEvent(event)


class TerminalPage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "Terminal", "Run phone shell, adb, fastboot or local commands, one at a time")
        card = self.card()
        self.mode = ToolkitCombo()
        self.mode.addItems(["Phone shell", "adb", "fastboot", "This PC"])
        self.input = HistoryLine()
        self.input.setPlaceholderText("Command, Up and Down browse history")
        self.input.returnPressed.connect(self.run)
        self.stop_btn = button("Stop", self.stop, danger=True)
        self.stop_btn.setEnabled(False)
        card.addLayout(hbox(self.mode, self.input, button("Run", self.run, True), self.stop_btn))
        self.log = LogView(ctx, 560)
        card.addWidget(self.log)
        card.addLayout(self.log.tools())
        self.stream = Stream(self)
        self.stream.line.connect(self.log.push)
        self.stream.finished.connect(self.finished)
        self.finish()

    def tokens(self, line):
        return [t.strip('"') for t in shlex.split(line, posix=os.name != "nt")]

    def run(self):
        line = self.input.text().strip()
        if not line or self.stream.running():
            return
        if line == "clear":
            self.log.clear()
            self.input.clear()
            return
        ctx = self.ctx
        mode = self.mode.currentText()
        try:
            if mode == "Phone shell":
                if not ctx.need_device(self, "adb"):
                    return
                cmd, prompt = ctx.shell(line), "$ "
            elif mode == "adb":
                if not find_tool("adb"):
                    QMessageBox.warning(self, APP, "adb was not found.")
                    return
                cmd, prompt = ctx.adb(*self.tokens(line)), "adb> "
            elif mode == "fastboot":
                if not find_tool("fastboot"):
                    QMessageBox.warning(self, APP, "fastboot was not found.")
                    return
                cmd, prompt = ctx.fastboot(*self.tokens(line)), "fastboot> "
            else:
                cmd, prompt = (["cmd", "/c", line] if os.name == "nt" else ["sh", "-c", line]), "pc$ "
        except ValueError as exc:
            self.log.push(f"Error: {exc}")
            return
        self.input.remember(line)
        self.input.clear()
        self.log.push(prompt + line)
        self.stop_btn.setEnabled(True)
        self.stream.start(cmd)

    def stop(self):
        self.stream.stop()
        self.log.push("^C")

    def finished(self, _code):
        self.stop_btn.setEnabled(False)


class ColorTest(QWidget):
    COLORS = ["#FFFFFF", "#000000", "#FF0000", "#00FF00", "#0000FF", "#00FFFF", "#FF00FF", "#FFFF00", "#808080"]

    def __init__(self):
        super().__init__()
        self.setWindowTitle("Stuck pixel test")
        self.index = 0
        self.hint = True

    def paintEvent(self, _e):
        p = QPainter(self)
        color = QColor(self.COLORS[self.index])
        p.fillRect(self.rect(), color)
        if self.hint:
            p.setPen(QColor("#000000") if color.lightness() > 128 else QColor("#FFFFFF"))
            p.drawText(self.rect().adjusted(20, 20, -20, -20), Qt.AlignTop | Qt.AlignHCenter, f"Color {self.index + 1}/{len(self.COLORS)}   click, Space or Right: next   Left: back   H: hide this text   Esc: exit")

    def mousePressEvent(self, _e):
        self.step(1)

    def step(self, delta):
        self.index = (self.index + delta) % len(self.COLORS)
        self.update()

    def keyPressEvent(self, e):
        if e.key() == Qt.Key_Escape:
            self.close()
        elif e.key() in (Qt.Key_Space, Qt.Key_Right):
            self.step(1)
        elif e.key() == Qt.Key_Left:
            self.step(-1)
        elif e.key() == Qt.Key_H:
            self.hint = not self.hint
            self.update()


class TouchTest(QWidget):
    PALETTE = ["#FF6B6B", "#4ECDC4", "#FFE66D", "#95E1D3", "#F38181", "#AA96DA", "#A8D8EA", "#FCBAD3"]

    def __init__(self):
        super().__init__()
        self.setWindowTitle("Touch and mouse test")
        self.setAttribute(Qt.WA_AcceptTouchEvents)
        self.strokes = []
        self.current = None
        self.touches = {}

    def paintEvent(self, _e):
        p = QPainter(self)
        p.setRenderHint(QPainter.Antialiasing)
        p.fillRect(self.rect(), QColor("#0F172A"))
        p.setPen(QColor("#C4D3E3"))
        p.drawText(self.rect().adjusted(20, 20, -20, -20), Qt.AlignTop | Qt.AlignHCenter, "Draw with the mouse or touch the screen. C: clear   Esc: exit")
        pen = QPen(QColor("#8EC5FF"), 4, Qt.SolidLine, Qt.RoundCap, Qt.RoundJoin)
        p.setPen(pen)
        for stroke in self.strokes + ([self.current] if self.current else []):
            for a, b in zip(stroke, stroke[1:]):
                p.drawLine(a, b)
        for i, (_tid, pos) in enumerate(self.touches.items()):
            p.setBrush(QColor(self.PALETTE[i % len(self.PALETTE)]))
            p.setPen(Qt.NoPen)
            p.drawEllipse(pos, 34, 34)

    def event(self, e):
        if e.type() in (e.Type.TouchBegin, e.Type.TouchUpdate, e.Type.TouchEnd):
            self.touches = {pt.id(): pt.position() for pt in e.points() if pt.state() != pt.State.Released}
            self.update()
            e.accept()
            return True
        return super().event(e)

    def mousePressEvent(self, e):
        self.current = [e.position()]

    def mouseMoveEvent(self, e):
        if self.current is not None:
            self.current.append(e.position())
            self.update()

    def mouseReleaseEvent(self, _e):
        if self.current:
            self.strokes.append(self.current)
        self.current = None
        self.update()

    def keyPressEvent(self, e):
        if e.key() == Qt.Key_Escape:
            self.close()
        elif e.key() == Qt.Key_C:
            self.strokes.clear()
            self.update()


def has_touchscreen():
    return any(d.type() == QInputDevice.DeviceType.TouchScreen for d in QInputDevice.devices())


class ScreenTestPage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "Screen Test", "Fullscreen tests for the monitor or touchscreen of this computer")
        a = self.card("Stuck pixels and burn-in")
        a.addWidget(muted("Fills the screen with solid colors so dead or stuck pixels and burn-in are easy to spot."))
        a.addLayout(hbox(button("Start color test", lambda: self.open(ColorTest()), True), stretch=True))
        b = self.card("Touch test")
        self.touch_frame = self.last
        b.addWidget(muted("Draw anywhere. Every finger on the touchscreen is tracked at the same time."))
        b.addLayout(hbox(button("Start touch test", lambda: self.open(TouchTest()), True), stretch=True))
        self.window_ref = None
        self.finish()
        self.on_show()

    def on_show(self):
        self.touch_frame.setVisible(has_touchscreen())

    def open(self, widget):
        self.window_ref = widget
        widget.showFullScreen()
        widget.setFocus()


# --- Guides Page Implementation ---
class CollapsibleCategory(QFrame):
    def __init__(self, title, content_widgets):
        super().__init__()
        self.setObjectName("card")
        layout = QVBoxLayout(self)
        layout.setContentsMargins(20, 17, 20, 18)
        layout.setSpacing(10)

        self.is_expanded = False
        # Escape any ampersand characters so Qt doesn't parse keyboard shortcuts/underlines
        clean_title = title.replace("&", "and")
        self.header_btn = QPushButton(f"▶  {clean_title}")
        self.header_btn.setCursor(Qt.PointingHandCursor)
        self.header_btn.setStyleSheet("text-align: left; font-size: 15px; font-weight: 700; background: transparent; border: none; color: #8EC5FF;")
        self.header_btn.clicked.connect(self.toggle)
        layout.addWidget(self.header_btn)

        self.container = QWidget()
        self.container_layout = QVBoxLayout(self.container)
        self.container_layout.setContentsMargins(0, 0, 0, 0)
        self.container_layout.setSpacing(10)
        for widget in content_widgets:
            self.container_layout.addWidget(widget)

        self.container.setVisible(False)  # Minimized by default
        layout.addWidget(self.container)

    def toggle(self):
        self.is_expanded = not self.is_expanded
        self.container.setVisible(self.is_expanded)
        title_text = self.header_btn.text()[2:].strip()
        self.header_btn.setText(f"{'▼' if self.is_expanded else '▶'}  {title_text}")


class GuidesPage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "Guides", "Open the original thread for the supported models, required firmware and installation sequence.")
        card = self.card("Installation guides")
        for title, url in [["NevaOS Pure10 · Galaxy J7 (2016)","https://xdaforums.com/t/rom-10-j710x-updated-nevaos-pure10-6-0-for-galaxy-j7-2016.4226919/"],["One UI 7 · Galaxy A21s","https://xdaforums.com/t/install-oneui-7-on-the-samsung-galaxy-a21s-text-gude.4779099/"],["X-ROM One UI 4.1 · Galaxy J7 Prime","https://xdaforums.com/t/x-rom-oneui-4-1-from-galaxy-j6-to-j7-prime-fingerprint-working.4773778/"],["Custom ROM installation · beginner reference","https://xdaforums.com/t/a-beginners-guide-to-installing-a-custom-rom.3510945/"]]:
            card.addWidget(button(title, lambda address=url: QDesktopServices.openUrl(QUrl(address))))
        card.addWidget(button("View all sources", lambda: QDesktopServices.openUrl(
            QUrl.fromLocalFile(str(Path(__file__).with_name("sources.html"))))))
        self.finish()


class SettingsPage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "Settings", "Customize the app")
        s = ctx.settings
        self.sync = []
        look = self.card("Appearance")
        theme = ToolkitCombo()
        theme.addItems(list(THEMES))
        theme.currentTextChanged.connect(lambda v: s.set("theme", v))
        self.sync.append(lambda: theme.setCurrentText(s["theme"]))
        look.addLayout(hbox(QLabel("Theme"), theme, stretch=True))
        look.addLayout(self.slider("Card opacity", 20, 100, "card_opacity", 100, "%"))
        look.addLayout(self.slider("Interface blur", 0, 100, "card_blur", 1, "%"))
        look.addWidget(self.check("Bold text", "bold"))
        look.addWidget(self.check("Animate pages and sidebar", "page_motion"))
        wall = self.card("Wallpaper")
        wall.addLayout(hbox(button("Choose image…", self.choose_wallpaper), button("Use default", lambda: s.set("wallpaper", "auto")), button("Clear", lambda: s.set("wallpaper", "")), stretch=True))
        wall.addLayout(self.slider("Dimming", 0, 90, "wallpaper_dim", 100, "%"))
        if IS_LINUX and getattr(sys, "frozen", False):
            portable = HOME_DIR == toolkit_setup.portable_path(Path(sys.executable))
            mode = self.card("Portable mode" if portable else "Installed for this user")
            mode.addWidget(muted(f"Settings and logs: {HOME_DIR}"))
            if portable:
                mode.addWidget(button("Install for this user…", self.install_copy))
            else:
                mode.addWidget(button(f"Uninstall {APP}…", self.uninstall_copy, danger=True))
        paths = self.card("Tool locations")
        for name, key, _purpose in TOOLS:
            edit = QLineEdit()
            edit.setPlaceholderText("Auto-detect from PATH")
            edit.editingFinished.connect(lambda e=edit, k=key: s.set(k, e.text().strip()))
            self.sync.append(lambda e=edit, k=key: e.setText(s[k]))
            label = QLabel(name)
            label.setFixedWidth(70)
            paths.addLayout(hbox(label, edit, button("Browse…", lambda e=edit, k=key, n=name: self.browse_tool(e, k, n))))
        behaviour = self.card("Behavior")
        if IS_LINUX:
            behaviour.addWidget(self.check("Use Heimdall for Download mode flashing", "use_heimdall"))
        for text, key, linux_only in (
            ("Ask before dangerous actions", "confirm_dangerous", False),
            ("Reboot after flashing", "reboot_after_flash", True),
            ("Validate binaries when flashing (-V)", "validate", True),
            ("Hide IMEI digits", "hide_imei", False),
        ):
            if IS_LINUX or not linux_only:
                behaviour.addWidget(self.check(text, key))
        behaviour.addLayout(self.spin("Phone scan interval", 1, 30, "poll_seconds", " s"))
        behaviour.addLayout(self.spin("Terminal font size", 8, 24, "terminal_font", " pt"))
        behaviour.addLayout(self.spin("Terminal max lines", 500, 50000, "terminal_max_lines", ""))
        shots = QLineEdit()
        shots.editingFinished.connect(lambda: s.set("screenshot_dir", shots.text().strip()))
        self.sync.append(lambda: shots.setText(s["screenshot_dir"]))
        behaviour.addLayout(hbox(QLabel("Screenshot folder"), shots, button("Browse…", lambda: self.browse_dir(shots))))
        reset = self.card()
        reset.addLayout(hbox(button("Reset all settings", self.reset, danger=True), stretch=True))
        self.finish()
        self.reload()

    def reload(self):
        for fn in self.sync:
            fn()

    def slider(self, title, lo, hi, key, scale, suffix):
        s = self.ctx.settings
        slider = QSlider(Qt.Horizontal)
        slider.setRange(lo, hi)
        value = QLabel()
        value.setFixedWidth(60)
        label = QLabel(title)
        label.setFixedWidth(110)

        def changed(v):
            value.setText(f"{v}{suffix}")
            s.set(key, v / scale if scale != 1 else v)

        slider.valueChanged.connect(changed)

        def load():
            slider.blockSignals(True)
            slider.setValue(int(round(s[key] * scale)))
            slider.blockSignals(False)
            value.setText(f"{slider.value()}{suffix}")

        self.sync.append(load)
        return hbox(label, slider, value)

    def spin(self, title, lo, hi, key, suffix):
        s = self.ctx.settings
        box = QSpinBox()
        box.setRange(lo, hi)
        box.setSuffix(suffix)
        box.valueChanged.connect(lambda v: s.set(key, v))
        self.sync.append(lambda: box.setValue(int(s[key])))
        return hbox(QLabel(title), box, stretch=True)

    def check(self, text, key):
        s = self.ctx.settings
        box = QCheckBox(text)
        box.toggled.connect(lambda v: s.set(key, v))
        self.sync.append(lambda: box.setChecked(bool(s[key])))
        return box

    def browse_tool(self, edit, key, name):
        path = pick_file(self, f"Locate {name}")
        if path:
            edit.setText(path)
            self.ctx.settings.set(key, path)

    def browse_dir(self, edit):
        path = LocalPicker.folder(self, "Folder", edit.text() or str(Path.home()))
        if path:
            edit.setText(path)
            self.ctx.settings.set("screenshot_dir", path)

    def uninstall_copy(self):
        if any(queue.active for queue in self.window().findChildren(Queue)):
            QMessageBox.information(self, APP, "Wait for active jobs to finish before uninstalling.")
            return
        if toolkit_setup.uninstall(RESOURCES / "icon.png", self):
            self.window().close()

    def install_copy(self):
        if QMessageBox.question(self, APP, "Install or update the application menu copy? "
                                "The installed app uses its own settings. This window stays portable.") != QMessageBox.Yes:
            return
        try:
            toolkit_setup.install(Path(sys.executable), RESOURCES / "icon.png")
        except OSError as exc:
            QMessageBox.warning(self, APP, str(exc))
            return
        QMessageBox.information(self, APP, f"Installed. Open {APP} from your application menu.")

    def choose_wallpaper(self):
        path = pick_file(self, "Wallpaper", "Images (*.png *.jpg *.jpeg *.webp *.bmp)")
        if path:
            self.ctx.settings.set("wallpaper", path)

    def choose_reset(self):
        return QMessageBox.question(self, APP, "Reset all settings to their defaults?") == QMessageBox.Yes

    def reset(self):
        if self.choose_reset():
            self.ctx.settings.reset()
            self.reload()


class UpdatePage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "About", "Computer and selected device")
        host = self.card(f"{APP} by Aurora · Computer")
        disk = shutil.disk_usage(Path.home())
        host.addWidget(muted(f"{platform.node()}  ·  {platform.system()} {platform.release()}\n"
                             f"{platform.machine()}  ·  {os.cpu_count()} logical CPUs\n"
                             f"Home drive  ·  {disk.free / 2**30:.1f} GiB free of {disk.total / 2**30:.1f} GiB"))
        phone = self.card("Selected phone")
        self.details = muted("")
        phone.addWidget(self.details)
        phone.addWidget(button("Open device diagnostics", lambda: ctx.navigate("device")))
        diagnostics = self.card("Connection report")
        self.report = muted("")
        self.report.setTextFormat(Qt.PlainText)
        diagnostics.addWidget(self.report)
        diagnostics.addLayout(hbox(button("Refresh", ctx.monitor.refresh),
                                   button("Copy report", lambda: QApplication.clipboard().setText(self.report.text())),
                                   button("Save report…", self.save_report),
                                   stretch=True))
        ctx.settings.changed.connect(self.refresh)
        ctx.targetChanged.connect(self.refresh)
        self.refresh()
        self.finish()

    def save_report(self):
        name = f"aurora-diagnostics-{datetime.now():%Y%m%d-%H%M%S}.txt"
        path, _ = LocalPicker.save(self, "Save connection report", str(Path.home() / name), "Text files (*.txt)")
        if path:
            try:
                Path(path).write_text(self.report.text() + "\n", encoding="utf-8")
            except OSError as exc:
                QMessageBox.warning(self, APP, str(exc))

    def refresh(self):
        d = self.ctx.target
        self.report.setText(connection_report(self.ctx.monitor.devices))
        self.details.setText(f"{d.model or 'Model unavailable'}\nSerial  ·  {d.serial}\nConnection  ·  {d.mode} ({d.state})"
                             if d else "Select a connected phone to see its details.")


BATTERY_HEALTH = {1: "Unknown", 2: "Good", 3: "Overheating", 4: "Dead", 5: "Over voltage", 6: "Failure", 7: "Cold"}
BATTERY_STATUS = {1: "Unknown", 2: "Charging", 3: "Discharging", 4: "Not charging", 5: "Full"}
SYS_DIRS = ("battery", "Battery", "bms")
BATTERY_SYS = (
    "for d in /sys/class/power_supply/battery /sys/class/power_supply/Battery /sys/class/power_supply/bms; do "
    "[ -d $d ] && for f in cycle_count battery_cycle batt_cycle charge_full_design charge_full energy_full_design energy_full "
    "charge_counter capacity health status temp voltage_now current_now technology batt_full_capacity batt_soh soh; do "
    "[ -r $d/$f ] && echo $(basename $d)/$f=$(cat $d/$f 2>/dev/null); done; done; true"
)
BATTERY_SCRIPT = (
    "echo ::DUMPSYS; dumpsys battery 2>/dev/null; echo ::SYS; " + BATTERY_SYS
    + "; echo ::STATS; dumpsys batterystats 2>/dev/null | grep -i -E 'capacity|cycle' | head -n 12"
)


def parse_battery(text, extra=""):
    sec = split_sections(text)
    dump = {}
    for line in sec.get("DUMPSYS", "").splitlines():
        m = re.match(r"\s*([A-Za-z][A-Za-z _]*?):\s*(.+?)\s*$", line)
        if m:
            dump.setdefault(m.group(1).strip().lower(), m.group(2))
    sysfs = {}
    for line in (sec.get("SYS", "") + "\n" + extra).splitlines():
        key, _, value = line.partition("=")
        if "/" in key and value.strip():
            sysfs.setdefault(key.strip(), value.strip())
    stats = sec.get("STATS", "")

    def sysval(*keys):
        for d in SYS_DIRS:
            for k in keys:
                if f"{d}/{k}" in sysfs:
                    return sysfs[f"{d}/{k}"]
        return None

    def num(v):
        try:
            return float(v)
        except (TypeError, ValueError):
            return None

    def mah(v):
        n = num(v)
        if n is None or n <= 0:
            return None
        return n / 1000 if n >= 20000 else n

    def stat_mah(label):
        m = re.search(re.escape(label) + r":\s*([\d.]+)\s*mAh", stats, re.I)
        return float(m.group(1)) if m else None

    cycle_raw = sysval("cycle_count", "battery_cycle", "batt_cycle")
    cycles = int(cycle_raw) if cycle_raw and cycle_raw.isdigit() else None
    if cycles is None:
        m = re.search(r"cycle[ _]count\D{0,3}(\d+)", sec.get("DUMPSYS", "") + "\n" + stats, re.I)
        cycles = int(m.group(1)) if m else None
    design = mah(sysval("charge_full_design")) or stat_mah("Estimated battery capacity")
    learned = stat_mah("Last learned battery capacity")
    full = mah(sysval("charge_full")) or learned
    pct = None
    if design and full:
        ratio = full * 100 / design
        pct = min(100.0, ratio) if 20 <= ratio <= 130 else None

    def dint(key):
        n = num(dump.get(key))
        return int(n) if n is not None else None

    level = dint("level")
    if level is None and num(sysval("capacity")) is not None:
        level = int(num(sysval("capacity")))
    temp = num(dump.get("temperature"))
    if temp is None and num(sysval("temp")) is not None:
        temp = num(sysval("temp"))
    volt = dint("voltage")
    if volt is None and num(sysval("voltage_now")) is not None:
        volt = int(num(sysval("voltage_now")) / 1000)
    sources = [name for key, name in (("ac powered", "AC"), ("usb powered", "USB"), ("wireless powered", "Wireless")) if dump.get(key, "").lower() == "true"]
    rows = [
        ("Condition", BATTERY_HEALTH.get(dint("health")) or sysval("health") or ""),
        ("Level", f"{level}%" if level is not None else ""),
        ("Status", BATTERY_STATUS.get(dint("status"), "")),
        ("Power source", ", ".join(sources) if sources else ("On battery" if dump else "")),
        ("Temperature", f"{temp / 10:.1f} °C" if temp is not None else ""),
        ("Voltage", f"{volt / 1000:.2f} V" if volt else ""),
        ("Technology", dump.get("technology") or sysval("technology") or ""),
        ("Design capacity", f"{design:.0f} mAh" if design else ""),
        ("Current full capacity", f"{full:.0f} mAh" if full else ""),
        ("Min learned capacity", f"{stat_mah('Min learned battery capacity'):.0f} mAh" if stat_mah("Min learned battery capacity") else ""),
        ("Max learned capacity", f"{stat_mah('Max learned battery capacity'):.0f} mAh" if stat_mah("Max learned battery capacity") else ""),
        ("Charge counter", f"{mah(dump.get('charge counter')):.0f} mAh" if mah(dump.get("charge counter")) else ""),
        ("Max charging current", f"{num(dump.get('max charging current')) / 1000:.0f} mA" if num(dump.get("max charging current")) else ""),
        ("Max charging voltage", f"{num(dump.get('max charging voltage')) / 1000000:.1f} V" if num(dump.get("max charging voltage")) else ""),
        ("Samsung full capacity", sysval("batt_full_capacity") or ""),
        ("Samsung health value", sysval("batt_soh") or sysval("soh") or ""),
    ]
    return {"pct": pct, "cycles": cycles, "level": level, "design": design, "full": full, "rows": [(k, v) for k, v in rows if v], "found": bool(dump or sysfs)}


class BatteryPage(Page):
    def __init__(self, ctx):
        super().__init__(ctx, "Battery", "Battery health, charge cycles and charging status of the connected phone")
        top = self.card()
        self.read_btn = button("Read battery", self.read, True)
        self.root_box = QCheckBox("Try root if values are hidden")
        top.addLayout(hbox(self.read_btn, button("Copy report", self.copy), self.root_box, stretch=True))
        self.status = muted("")
        top.addWidget(self.status)
        summary = self.card("Summary")
        self.summary_frame = self.last
        self.summary = rich_label()
        summary.addWidget(self.summary)
        details = self.card("Details")
        self.details_frame = self.last
        self.table = QTableWidget(0, 2)
        self.table.horizontalHeader().hide()
        self.table.verticalHeader().hide()
        self.table.horizontalHeader().setSectionResizeMode(QHeaderView.Stretch)
        self.table.setEditTriggers(QAbstractItemView.NoEditTriggers)
        self.table.setSelectionBehavior(QAbstractItemView.SelectRows)
        self.table.setVerticalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        details.addWidget(self.table)
        self.rows = []
        self.read_serial = None
        self.show_results(False)
        ctx.targetChanged.connect(self.target_changed)
        self.finish()

    def show_results(self, visible):
        self.summary_frame.setVisible(visible)
        self.details_frame.setVisible(visible)

    def target_changed(self):
        serial = self.ctx.target.serial if self.ctx.target else None
        if serial != self.read_serial:
            self.show_results(False)
            self.rows = []
            self.status.setText("")

    def read(self):
        ctx = self.ctx
        if not ctx.need_device(self, "adb"):
            return
        self.read_btn.setEnabled(False)
        self.read_serial = ctx.target.serial
        self.show_results(False)
        self.status.setText("Reading the battery…")
        use_root = self.root_box.isChecked()
        cmd = ctx.shell(BATTERY_SCRIPT)
        root_cmd = ctx.shell("su -c '" + BATTERY_SYS + "'")

        def work():
            first = run_cmd(cmd, 30)[1]
            data = parse_battery(first)
            if use_root and (data["cycles"] is None or data["design"] is None or data["full"] is None):
                data = parse_battery(first, run_cmd(root_cmd, 20)[1])
            return data

        background(work, self.done)

    def done(self, result):
        self.read_btn.setEnabled(True)
        if isinstance(result, Exception) or not result["found"]:
            self.status.setText("Could not read battery information from the phone.")
            return
        pct, cycles = result["pct"], result["cycles"]
        if pct is None:
            health = badge("Not available")
        else:
            health = badge(f"{pct:.0f}%", "good" if pct >= 80 else ("warn" if pct >= 60 else "bad"))
        lines = [
            f"<span style='font-size:26px'>{health}</span> &nbsp; Battery health",
            "Charge cycles: " + (badge(str(cycles)) if cycles is not None else badge("Not reported by this phone")),
        ]
        if result["level"] is not None:
            lines.append(f"Charge level: {result['level']}%")
        if pct is None:
            lines.append(badge("This phone does not report its design and full capacity to adb. Tick Try root and read again."))
        elif cycles == 0:
            lines.append(badge("The phone reports 0 cycles. Some phones do not track them."))
        self.summary.setText("<br>".join(lines))
        self.rows = result["rows"]
        self.table.setRowCount(len(self.rows))
        for r, (k, v) in enumerate(self.rows):
            self.table.setItem(r, 0, QTableWidgetItem(k))
            self.table.setItem(r, 1, QTableWidgetItem(v))
        self.table.setFixedHeight(len(self.rows) * 30 + 12)
        self.show_results(True)
        self.status.setText("Done")

    def copy(self):
        QGuiApplication.clipboard().setText("\n".join(f"{k}: {v}" for k, v in self.rows))


PAGES = [
    ("home", "🏠", "Home", "Tools and connected phones", HomePage),
    ("device", "🔍", "Device", "Root, Knox and hardware info", DevicePage),
    ("battery", "🔋", "Battery", "Health, charge cycles and status", BatteryPage),
    ("imei", "🪪", "IMEI Check", "Validate IMEI, FRP and lock status", ImeiPage),
    ("guides", "📖", "Guides", "XDA custom ROM installation guides", GuidesPage),
    ("flash", "⚡", "Flash" if IS_LINUX else "Sideload", "Flash Samsung firmware in Download mode" if IS_LINUX else "Sideload files with adb", FlashPage),
    ("install", "📦", "Install", "Install APKs and split sets", InstallPage),
    ("apps", "🧩", "Apps", "Debloat, disable and extract apps", AppsPage),
    ("power", "🔌", "Power", "Reboot, recovery, Download mode", PowerPage),
    ("files", "🗂️", "Files", "Browse, pull and push files", FilesPage),
    ("screen", "🖼️", "Screen", "Screenshots and scrcpy mirroring", ScreenPage),
    ("logcat", "📜", "Logcat", "Live phone log with filters", LogcatPage),
    ("wireless", "📡", "Wireless", "adb over Wi-Fi and pairing", WirelessPage),
    ("terminal", "💻", "Terminal", "Shell, adb, fastboot and PC commands", TerminalPage),
    ("screentest", "📱", "Screen Test", "Stuck pixel and touch tests", ScreenTestPage),
    ("settings", "⚙️", "Settings", "Customize the app", SettingsPage),
    ("update", "ℹ️", "About", "Computer and phone information", UpdatePage),
]


class Backdrop(QWidget):
    def __init__(self, settings):
        super().__init__()
        self.settings = settings
        self.pixmap = None
        self.wallpaper_path = None
        self.cache = None
        self.blur_cache = None
        self.blur_key = None
        self.reload()

    def reload(self):
        path = self.settings["wallpaper"]
        if path == "auto":
            path = str(RESOURCES / "wallpaper.jpg")
        if path != self.wallpaper_path:
            self.wallpaper_path = path
            self.pixmap = QPixmap(path) if path else None
            self.cache = None
            self.blur_cache = None
        self.update()

    def scaled_wallpaper(self):
        if self.cache is None:
            scaled = self.pixmap.scaled(self.size(), Qt.KeepAspectRatioByExpanding, Qt.SmoothTransformation)
            self.cache = scaled.copy(
                (scaled.width() - self.width()) // 2, (scaled.height() - self.height()) // 2,
                self.width(), self.height()
            )
        return self.cache

    def resizeEvent(self, e):
        self.cache = None
        self.blur_cache = None
        super().resizeEvent(e)

    def blurred(self):
        strength = int(self.settings["card_blur"])
        if strength <= 0 or self.pixmap is None or self.pixmap.isNull() or self.width() < 2 or self.height() < 2:
            return None
        key = (self.width(), self.height(), strength, self.settings["wallpaper_dim"], self.pixmap.cacheKey())
        if self.blur_cache is not None and self.blur_key == key:
            return self.blur_cache
        w, h = self.width(), self.height()
        base = self.scaled_wallpaper()
        factor = 1 + strength * 0.3
        current = base.scaled(max(2, int(w / factor)), max(2, int(h / factor)), Qt.IgnoreAspectRatio, Qt.SmoothTransformation)
        while current.width() < w or current.height() < h:
            current = current.scaled(min(w, current.width() * 2), min(h, current.height() * 2), Qt.IgnoreAspectRatio, Qt.SmoothTransformation)
        painter = QPainter(current)
        painter.fillRect(current.rect(), QColor(0, 0, 0, int(self.settings["wallpaper_dim"] * 255)))
        painter.end()
        self.blur_cache = current
        self.blur_key = key
        return current

    def paintEvent(self, _e):
        painter = QPainter(self)
        theme = self.settings["theme"]
        painter.fillRect(self.rect(), QColor(THEMES.get(theme, THEMES["Aurora"])["bg"]))
        if self.pixmap and not self.pixmap.isNull():
            painter.drawPixmap(0, 0, self.scaled_wallpaper())
            painter.fillRect(self.rect(), QColor(0, 0, 0, int(self.settings["wallpaper_dim"] * 255)))
        elif theme == "Aurora":
            glow = QLinearGradient(self.width(), 0, self.width() * 0.45, self.height())
            glow.setColorAt(0, QColor("#242641"))
            glow.setColorAt(0.6, QColor("#141D29"))
            glow.setColorAt(1, QColor("#111420"))
            painter.fillRect(self.rect(), glow)


class PhoneMenu(QMenu):
    def resizeEvent(self, event):
        super().resizeEvent(event)
        outline = QPainterPath()
        outline.addRoundedRect(QRectF(self.rect()), 10, 10)
        self.setMask(QRegion(outline.toFillPolygon().toPolygon()))


class MainWindow(QMainWindow):
    def __init__(self, ctx):
        super().__init__()
        self.ctx = ctx
        self.setWindowTitle(APP)
        self.resize(1280, 820)
        self.setAcceptDrops(True)
        root = Backdrop(ctx.settings)
        self.backdrop = root
        set_backdrop(root)
        self.setCentralWidget(root)
        layout = QHBoxLayout(root)
        layout.setContentsMargins(0, 0, 0, 0)
        layout.setSpacing(0)
        self.nav = QListWidget()
        self.nav.setObjectName("nav")
        sidebar = GlassCard()
        sidebar.setObjectName("sidebar")
        self.sidebar = sidebar
        self.nav.setHorizontalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        self.nav.setVerticalScrollMode(QAbstractItemView.ScrollPerPixel)
        self.sidebar_motion = QVariantAnimation(self)
        self.sidebar_motion.setDuration(230)
        self.sidebar_motion.setEasingCurve(QEasingCurve.InOutCubic)
        self.sidebar_motion.valueChanged.connect(self.apply_sidebar_width)
        self.sidebar_motion.finished.connect(self.finish_sidebar)
        rail = QVBoxLayout(sidebar)
        rail.setContentsMargins(0, 12, 0, 8)
        brand = QLabel("Toolkit")
        logo = QLabel()
        logo.setPixmap(make_icon().pixmap(30, 30))
        self.sidebar_toggle = button("", self.toggle_sidebar)
        self.sidebar_toggle.setFixedSize(34, 32)
        self.sidebar_toggle.setStyleSheet("QPushButton { padding: 0; }")
        self.sidebar_toggle.setIconSize(QSize(20, 20))
        header = QWidget()
        header.setFixedHeight(39)
        self.sidebar_toggle.setParent(header)
        self.sidebar_toggle.move(15, 0)
        logo.setParent(header)
        logo.setGeometry(65, 0, 32, 32)
        brand.setParent(header)
        brand.setObjectName("brand")
        brand.setGeometry(103, 0, 94, 32)
        rail.addWidget(header)

        phone_row = QWidget()
        phone_row.setFixedHeight(34)
        self.phone_button = button("", self.phone_menu)
        self.phone_button.setParent(phone_row)
        self.phone_button.setAccessibleName("Select or refresh phone")
        self.phone_button.setStyleSheet("padding: 0;")
        phone_icon = QLabel(self.phone_button)
        phone_icon.setPixmap(tool_icon("device").pixmap(18, 18))
        phone_icon.setGeometry(8, 8, 18, 18)
        self.phone_name = QLabel(self.phone_button)
        self.phone_name.setGeometry(40, 0, 88, 34)
        for child in (phone_icon, self.phone_name):
            child.setAttribute(Qt.WA_TransparentForMouseEvents)
        refresh = button("", ctx.monitor.refresh)
        refresh.setParent(phone_row)
        refresh.setGeometry(158, 0, 34, 34)
        refresh.setAccessibleName("Refresh devices")
        refresh.setToolTip("Refresh devices (F5)")
        refresh.setIcon(tool_icon("refresh"))
        refresh.setStyleSheet("padding: 0;")
        rail.addWidget(phone_row)
        rail.addWidget(self.nav, 1)
        layout.addWidget(sidebar)
        self.stack = QStackedWidget()
        layout.addWidget(self.stack, 1)
        self.pages = {}
        self.order = []
        self.current_row = -1
        self.appearance = self.appearance_settings()
        self.nav.setIconSize(QSize(18, 18))
        for key, _emoji, title, desc, _cls in PAGES:
            self.order.append(key)
            item = QListWidgetItem(tool_icon(key), "  " + title)
            item.setToolTip(f"{title} — {desc}")
            item.setData(Qt.AccessibleTextRole, title)
            self.nav.addItem(item)
        self.collapsed = ctx.settings["sidebar_collapsed"]
        self.set_sidebar(False)
        self.nav.currentRowChanged.connect(self.go)
        ctx.navigate = self.open_page
        ctx.monitor.changed.connect(self.fill_combo)
        ctx.targetChanged.connect(self.fill_combo)
        ctx.settings.changed.connect(self.restyle)
        for i in range(min(9, len(self.order))):
            QShortcut(QKeySequence(f"Ctrl+{i + 1}"), self, activated=lambda n=i: self.nav.setCurrentRow(n))
        QShortcut(QKeySequence("F5"), self, activated=ctx.monitor.refresh)
        QShortcut(QKeySequence("Ctrl+K"), self, activated=self.find_tool_page)
        QShortcut(QKeySequence("Ctrl+Q"), self, activated=self.close)
        geometry = ctx.settings["geometry"]
        if geometry:
            self.restoreGeometry(base64.b64decode(geometry))
        self.nav.setCurrentRow(0)
        self.fill_combo()

    def find_tool_page(self):
        self.open_page("home")
        home = self.get_page("home")
        home.ensureWidgetVisible(home.tool_search)
        home.tool_search.setFocus()
        home.tool_search.selectAll()

    def toggle_sidebar(self):
        self.collapsed = not self.collapsed
        self.ctx.settings.data["sidebar_collapsed"] = self.collapsed
        self.set_sidebar(self.ctx.settings["page_motion"])

    def set_sidebar(self, animate):
        self.sidebar_motion.stop()
        target = 64 if self.collapsed else 202
        action = "expand" if self.collapsed else "collapse"
        self.sidebar_toggle.setIcon(tool_icon(action))
        label = action.capitalize() + " sidebar"
        self.sidebar_toggle.setToolTip(label)
        self.sidebar_toggle.setAccessibleName(label)
        if animate and self.sidebar.width() != target:
            self.sidebar_motion.setStartValue(self.sidebar.width())
            self.sidebar_motion.setEndValue(target)
            self.sidebar_motion.start()
        else:
            self.apply_sidebar_width(target)
            self.finish_sidebar()

    def apply_sidebar_width(self, width):
        self.sidebar.setFixedWidth(width)
        self.phone_button.setGeometry(15, 0, min(136, width - 30), 34)
        show_labels = width > 80
        if getattr(self, "nav_labels_visible", None) != show_labels:
            self.nav_labels_visible = show_labels
            for index, page in enumerate(PAGES):
                self.nav.item(index).setText("  " + page[2] if show_labels else "")

    def finish_sidebar(self):
        if self.nav.currentItem():
            self.nav.scrollToItem(self.nav.currentItem())

    def appearance_settings(self):
        return tuple(self.ctx.settings[key] for key in (
            "theme", "roundness", "card_opacity", "bold", "wallpaper", "wallpaper_dim", "card_blur"
        ))

    def restyle(self):
        if self.collapsed != self.ctx.settings["sidebar_collapsed"]:
            self.collapsed = self.ctx.settings["sidebar_collapsed"]
            self.set_sidebar(False)
        appearance = self.appearance_settings()
        if self.appearance == appearance:
            return
        app = QApplication.instance()
        if self.appearance[0] != appearance[0]:
            app.setPalette(dark_palette(self.ctx.settings))
        if self.appearance[:4] != appearance[:4]:
            app.setStyleSheet(build_qss(self.ctx.settings))
        self.appearance = appearance
        self.backdrop.reload()
        for card in self.findChildren(GlassCard):
            card.update()

    def get_page(self, key):
        if key not in self.pages:
            page_type = PAGES[self.order.index(key)][4]
            page = page_type(self.ctx, PAGES) if key == "home" else page_type(self.ctx)
            self.pages[key] = page
            self.stack.addWidget(page)
        return self.pages[key]

    def go(self, row):
        if row < 0:
            return
        previous_row = self.current_row
        self.current_row = row
        self.finish_transition()
        page = self.get_page(self.order[row])
        self.stack.setCurrentWidget(page)
        page.on_show()
        if not self.isVisible() or not self.ctx.settings["page_motion"] or row == previous_row:
            return
        origin = page.pos()
        effect = QGraphicsOpacityEffect(page)
        page.setGraphicsEffect(effect)
        group = QParallelAnimationGroup(self)
        for target, prop, start, end in (
            (page, b"pos", origin + QPoint(0, 9 if row > previous_row else -9), origin),
            (effect, b"opacity", 0.7, 1.0),
        ):
            animation = QPropertyAnimation(target, prop)
            animation.setDuration(190)
            animation.setStartValue(start)
            animation.setEndValue(end)
            animation.setEasingCurve(QEasingCurve.OutCubic)
            group.addAnimation(animation)
        self.transition = (group, page, origin)
        group.finished.connect(self.finish_transition)
        group.start()

    def finish_transition(self):
        transition = getattr(self, "transition", None)
        if transition:
            group, page, origin = transition
            self.transition = None
            group.stop()
            page.move(origin)
            page.setGraphicsEffect(None)
            group.deleteLater()

    def open_page(self, key):
        self.nav.setCurrentRow(self.order.index(key))

    def phone_menu(self):
        menu = PhoneMenu(self)
        menu.setMinimumWidth(200)
        for device in self.ctx.monitor.devices:
            action = menu.addAction(device.label.replace("&", "&&"))
            action.setCheckable(True)
            action.setChecked(device == self.ctx.target)
            action.triggered.connect(lambda checked, serial=device.serial: self.ctx.select(serial))
        if not self.ctx.monitor.devices:
            menu.addAction(tool_icon("device"), "No phone detected").setEnabled(False)
        menu.addSeparator()
        menu.addAction(tool_icon("refresh"), "Refresh devices (F5)", self.ctx.monitor.refresh)
        anchor = QPoint(self.phone_button.width() + 4, 0) if self.collapsed else QPoint(0, self.phone_button.height() + 4)
        menu.exec(self.phone_button.mapToGlobal(anchor))
        menu.deleteLater()

    def fill_combo(self, *_):
        target = self.ctx.target
        name = (target.model or target.serial).replace("_", " ") if target else "No phone"
        self.phone_name.setText(self.phone_name.fontMetrics().elidedText(name, Qt.ElideRight, self.phone_name.width()))
        self.phone_button.setToolTip(target.label if target else "Select phone or refresh devices")

    def dragEnterEvent(self, e):
        if e.mimeData().hasUrls():
            e.acceptProposedAction()

    def dropEvent(self, e):
        paths = [u.toLocalFile() for u in e.mimeData().urls() if u.isLocalFile()]
        apks = [p for p in paths if p.lower().endswith(".apk")]
        if apks:
            self.get_page("install").add_paths(apks)
            self.open_page("install")
        elif paths and IS_LINUX:
            self.get_page("flash").assign(paths)
            self.open_page("flash")

    def closeEvent(self, e):
        self.ctx.settings.data["geometry"] = base64.b64encode(bytes(self.saveGeometry())).decode("ascii")
        self.ctx.settings.flush()
        super().closeEvent(e)


def draw_icon(size):
    img = QImage(size, size, QImage.Format_ARGB32)
    img.fill(Qt.transparent)
    p = QPainter(img)
    p.setRenderHint(QPainter.Antialiasing)
    bg = QLinearGradient(0, 0, size, size)
    bg.setColorAt(0, QColor("#0F1218"))
    bg.setColorAt(1, QColor("#1D2740"))
    p.setPen(Qt.NoPen)
    p.setBrush(bg)
    p.drawRoundedRect(QRectF(0, 0, size, size), size * 0.22, size * 0.22)
    p.scale(size / 100, size / 100)
    accent = QLinearGradient(18, 77, 80, 24)
    accent.setColorAt(0, QColor("#78DDBF"))
    accent.setColorAt(0.55, QColor("#A5F6DD"))
    accent.setColorAt(1, QColor("#B1A2FF"))
    p.setBrush(accent)
    ridge = QPainterPath()
    ridge.moveTo(17, 77)
    ridge.lineTo(45, 25)
    ridge.quadTo(50, 16, 55, 25)
    ridge.lineTo(83, 77)
    ridge.lineTo(68, 77)
    ridge.lineTo(50, 42)
    ridge.lineTo(32, 77)
    ridge.closeSubpath()
    p.drawPath(ridge)
    sweep = QPainterPath()
    sweep.moveTo(23, 72)
    sweep.cubicTo(36, 57, 60, 51, 78, 55)
    sweep.cubicTo(60, 59, 41, 65, 28, 77)
    sweep.closeSubpath()
    p.drawPath(sweep)
    p.end()
    return img


def make_icon():
    for name in ("icon.ico", "icon.png"):
        path = RESOURCES / name
        if path.exists():
            icon = QIcon(str(path))
            if not icon.isNull():
                return icon
    icon = QIcon()
    for size in (16, 24, 32, 48, 64, 128, 256):
        icon.addPixmap(QPixmap.fromImage(draw_icon(size)))
    return icon


def build_qss(settings):
    t = THEMES.get(settings["theme"], THEMES["Aurora"])
    r = int(settings["roundness"])
    return QSS.substitute(
        chevron=(RESOURCES / "chevron.svg").as_posix(),
        checkmark=(RESOURCES / "check.svg").as_posix(),
        link=t["link"],
        btn=t["btn"],
        hover=t["hover"],
        glow=t["glow"],
        surf=t["surf"],
        input=t.get("input", "#102335"),
        raised=t.get("raised", "#173247"),
        border=t.get("border", "#37546B"),
        field=t.get("input", "rgba(5,15,28,135)"),
        alpha=int(settings["card_opacity"] * 255),
        r=r,
        r2=max(3, r // 2 + 2),
        weight="700" if settings["bold"] else "400",
    )


def dark_palette(settings=DEFAULTS):
    theme = THEMES.get(settings["theme"], THEMES["Aurora"])
    p = QPalette()
    roles = {
        QPalette.Window: theme["bg"],
        QPalette.WindowText: "#ECEFF4",
        QPalette.Base: theme.get("input", "#141820"),
        QPalette.AlternateBase: "#1A1F2A",
        QPalette.Text: "#ECEFF4",
        QPalette.Button: theme.get("panel", "#222736"),
        QPalette.ButtonText: "#ECEFF4",
        QPalette.ToolTipBase: "#222736",
        QPalette.ToolTipText: "#ECEFF4",
        QPalette.Highlight: theme.get("raised", "#4A8AC7"),
        QPalette.HighlightedText: "#FFFFFF",
        QPalette.PlaceholderText: "#A8B4C7",
    }
    for role, color in roles.items():
        p.setColor(role, QColor(color))
    return p


def main():
    global SETTINGS, DISPATCH, HOME_DIR, SETTINGS_FILE, BIN_DIR
    parser = argparse.ArgumentParser()
    parser.add_argument("--tool", choices=[page[0] for page in PAGES], default="home")
    parser.add_argument("--profile", type=Path)
    parser.add_argument("--theme", choices=THEMES)
    parser.add_argument("--serial")
    parser.add_argument("--adb")
    for tool in ("fastboot", "scrcpy", "odin4"):
        parser.add_argument("--" + tool)
    parser.add_argument("--check", action="store_true")
    options, _ = parser.parse_known_args()
    if options.profile is not None:
        HOME_DIR = options.profile
    if os.name == "nt":
        try:
            import ctypes

            ctypes.windll.shell32.SetCurrentProcessExplicitAppUserModelID("aurora.toolkit")
        except (AttributeError, OSError):
            pass
    def log_crash(kind, value, trace):
        try:
            HOME_DIR.mkdir(parents=True, exist_ok=True)
            with open(HOME_DIR / "error.log", "a", encoding="utf-8") as f:
                f.write(f"{datetime.now():%Y-%m-%d %H:%M:%S}\n")
                traceback.print_exception(kind, value, trace, file=f)
        except OSError:
            pass

    sys.excepthook = log_crash
    app = QApplication([sys.argv[0]])
    app.setApplicationName(APP)
    app.setWindowIcon(make_icon())
    app.setStyle("Fusion")
    app.setPalette(dark_palette())
    profile = HOME_DIR
    if options.profile is None and IS_LINUX and getattr(sys, "frozen", False):
        app.setStyleSheet(build_qss(DEFAULTS))
        if "--uninstall" in sys.argv:
            toolkit_setup.uninstall(RESOURCES / "icon.png")
            return
        profile = toolkit_setup.choose_profile(
            Path(sys.executable), RESOURCES / "icon.png", HOME_DIR, "--setup" in sys.argv)
        if profile is None:
            return
    HOME_DIR = profile
    SETTINGS_FILE = profile / "settings.json"
    BIN_DIR = profile / "bin"
    DISPATCH = Dispatcher()
    SETTINGS = Settings()
    if options.theme:
        SETTINGS.data["theme"] = options.theme
    if options.adb and (Path(options.adb).is_file() or shutil.which(options.adb)):
        SETTINGS.data["adb_path"] = options.adb
    for tool in ("fastboot", "scrcpy", "odin4"):
        value = getattr(options, tool)
        if value and (Path(value).is_file() or shutil.which(value)):
            SETTINGS.data[tool + "_path"] = value
    app.setPalette(dark_palette(SETTINGS))
    ctx = Context(SETTINGS)
    ctx.initial_serial = options.serial
    app.setStyleSheet(build_qss(SETTINGS))
    window = MainWindow(ctx)
    if options.profile is not None:
        window.setWindowTitle("Aurora Toolkit · Classic Tools")
    window.open_page(options.tool)
    if options.check:
        for key, *_ in PAGES:
            window.get_page(key)
        return
    window.show()
    ctx.monitor.start()
    sys.exit(app.exec())


if __name__ == "__main__":
    main()
