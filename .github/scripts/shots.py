"""Tap through the tabs, the add-alarm sheet, multi-select, settings, dark mode and the home screen.

Usage: python3 -I shots.py OUT_DIR
Elements are found through a UI Automator dump, so no pixel coordinates are hard-coded.
Each step is independent: a step that cannot find its element is reported and skipped.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.yousser.clock"
TABS = [
    ("1-alarm", "المنبه"),
    ("2-world-clock", "الساعة العالمية"),
    ("3-stopwatch", "ساعة الإيقاف"),
    ("4-timer", "المؤقت"),
]
SEED_ALARM = "منبه تجريبي 1"


def adb(*args):
    return subprocess.run(["adb", *args], check=True, capture_output=True).stdout


def dump_nodes():
    """Dump the UI tree, retrying while the window is busy; returns the parsed root."""
    last = b""
    for _ in range(8):
        subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/window.xml"], capture_output=True)
        time.sleep(1)
        last = subprocess.run(["adb", "shell", "cat", "/sdcard/window.xml"], capture_output=True).stdout
        start = last.find(b"<?xml")
        if start < 0:
            start = last.find(b"<hierarchy")
        if start >= 0:
            try:
                return ET.fromstring(last[start:].strip())
            except ET.ParseError:
                pass
        time.sleep(1)
    raise SystemExit("UI dump failed; first bytes: " + repr(last[:200]))


def center(bounds):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
    x1, y1, x2, y2 = map(int, m.groups())
    return (x1 + x2) // 2, (y1 + y2) // 2


def find(root, text=None, desc=None):
    """Return the lowest matching node (the bottom tab bar sits at the bottom of the screen)."""
    hits = []
    for node in root.iter("node"):
        if text is not None and node.get("text") == text:
            hits.append(node)
        if desc is not None and node.get("content-desc") == desc:
            hits.append(node)
    if not hits:
        return None
    return max(hits, key=lambda n: center(n.get("bounds"))[1])


def find_containing(root, fragment):
    """Lowest node whose text contains the fragment (the alarm label is shown with its repeat text)."""
    hits = [n for n in root.iter("node") if fragment in (n.get("text") or "")]
    if not hits:
        return None
    return max(hits, key=lambda n: center(n.get("bounds"))[1])


def seed_alarm_node():
    """The seeded alarm row. Checked against None: an element with no children is falsy, so `or` would wrongly fail."""
    node = find_containing(dump_nodes(), SEED_ALARM)
    if node is None:
        raise SystemExit("seed alarm not shown")
    return node


def tap_node(node):
    x, y = center(node.get("bounds"))
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(1.5)


def long_press_node(node):
    x, y = center(node.get("bounds"))
    adb("shell", "input", "swipe", str(x), str(y), str(x), str(y), "900")
    time.sleep(1.5)


def screenshot(path):
    with open(path, "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], check=True, capture_output=True).stdout)
    print("saved", path)


def step(name, fn):
    """Runs one capture step; a failure is reported and the other steps still run."""
    try:
        fn()
    except (SystemExit, subprocess.CalledProcessError) as exc:
        print(f"step {name} failed: {exc}")


def tap_text(text, desc=None):
    node = find(dump_nodes(), text=text) if desc is None else find(dump_nodes(), desc=desc)
    if node is None:
        raise SystemExit(f"not found: {text or desc}")
    tap_node(node)


def leave_selection():
    """The system back key clears the multi-select bar; the settings steps need the normal top bar back."""
    subprocess.run(["adb", "shell", "input", "keyevent", "KEYCODE_BACK"], capture_output=True)
    time.sleep(1.5)


def open_settings():
    tap_text(None, desc="القائمة")
    tap_text("الإعدادات")


def back():
    """Use the on-screen back button when the page has one, otherwise the system back key (sheets)."""
    try:
        tap_text(None, desc="رجوع")
    except SystemExit:
        subprocess.run(["adb", "shell", "input", "keyevent", "KEYCODE_BACK"], capture_output=True)
        time.sleep(1.5)


def main(out_dir):
    os.makedirs(out_dir, exist_ok=True)

    for name, label in TABS:
        step(name, lambda name=name, label=label: (tap_text(label), screenshot(os.path.join(out_dir, f"{name}.png"))))

    def add_sheet():
        tap_text("المنبه")
        tap_text(None, desc="إضافة منبه")
        screenshot(os.path.join(out_dir, "5-add-alarm.png"))
        back()
    step("add-alarm", add_sheet)

    def multi_select():
        tap_text("المنبه")
        long_press_node(seed_alarm_node())
        screenshot(os.path.join(out_dir, "6-multi-select.png"))
        leave_selection()
    step("multi-select", multi_select)

    def light_settings():
        open_settings()
        screenshot(os.path.join(out_dir, "7-settings.png"))
        tap_text("إعدادات التنبيهات الإضافية")
        screenshot(os.path.join(out_dir, "8-extra-settings.png"))
        back()
        back()
    step("settings", light_settings)

    subprocess.run(["adb", "shell", "cmd", "uimode", "night", "yes"], capture_output=True)
    time.sleep(3)

    def dark_alarm():
        tap_text("المنبه")
        screenshot(os.path.join(out_dir, "9-dark-alarm.png"))
    step("dark-alarm", dark_alarm)

    def dark_multi_select():
        long_press_node(seed_alarm_node())
        screenshot(os.path.join(out_dir, "10-dark-multi-select.png"))
        leave_selection()
    step("dark-multi-select", dark_multi_select)

    def dark_settings():
        open_settings()
        screenshot(os.path.join(out_dir, "11-dark-settings.png"))
        tap_text("إعدادات التنبيهات الإضافية")
        screenshot(os.path.join(out_dir, "12-dark-extra-settings.png"))
        back()
        back()
    step("dark-settings", dark_settings)

    subprocess.run(["adb", "shell", "cmd", "uimode", "night", "no"], capture_output=True)
    time.sleep(2)

    def home():
        subprocess.run(["adb", "shell", "input", "keyevent", "KEYCODE_HOME"], capture_output=True)
        time.sleep(2)
        screenshot(os.path.join(out_dir, "13-home-screen.png"))
    step("home", home)


if __name__ == "__main__":
    main(sys.argv[1])
