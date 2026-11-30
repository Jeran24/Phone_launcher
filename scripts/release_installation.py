#!/usr/bin/env python3
"""Exercise the owner-signed release, compatible updates and reboot on an emulator."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.eagleport.launcher"
RUNNER = PACKAGE + ".test/" + PACKAGE + ".InstallationChecks"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--candidate", type=Path, default=Path("qa/release-candidate.json"))
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    metadata = json.loads(args.candidate.read_text())
    files = {}
    for role in ["release", "compatible_fixture", "instrumentation"]:
        entry = metadata[role]
        path = Path(entry["file"])
        assert path.is_file() and hashlib.sha256(path.read_bytes()).hexdigest() == entry["sha256"], role + " checksum mismatch"
        files[role] = path
    adb_command = [os.environ.get("ADB", "adb")]
    if os.environ.get("ANDROID_SERIAL"):
        adb_command += ["-s", os.environ["ANDROID_SERIAL"]]

    def adb(*words, binary=False, timeout=120):
        return subprocess.run(adb_command + list(map(str, words)), capture_output=True, text=not binary, timeout=timeout)

    serial = adb("get-serialno").stdout.strip()
    assert serial.startswith("emulator-") and adb("shell", "getprop", "ro.kernel.qemu").stdout.strip() == "1", "Physical devices are forbidden for destructive QA"
    # The UI suite ends on a tablet canvas. Start phone checks at phone size.
    for setting in ("size", "density"):
        result = adb("shell", "wm", setting, "reset")
        if result.returncode:
            raise RuntimeError(result.stderr)
    adb("shell", "settings", "put", "secure", "show_ime_with_hard_keyboard", "1")
    environment = {key: adb("shell", "getprop", key).stdout.strip() for key in [
        "ro.build.version.sdk", "ro.build.version.sdk_full", "ro.build.version.release",
        "ro.build.fingerprint", "ro.product.cpu.abilist", "ro.config.low_ram"]}
    environment["page_size"] = adb("shell", "getconf", "PAGE_SIZE").stdout.strip()
    environment["meminfo"] = adb("shell", "cat", "/proc/meminfo").stdout
    (args.out / "environment.json").write_text(json.dumps(environment, indent=2) + "\n")
    if environment["ro.build.version.sdk"] == "37":
        assert environment["page_size"] == "16384", "The newer ps16k image must actually use 16 KB pages"
    checks = []

    def install(path, label, replace=False, test=False):
        result = adb("install", "--no-streaming", *(["-r"] if replace else []), *(["-t"] if test else []), path)
        (args.out / (label + ".txt")).write_text(result.stdout + result.stderr)
        return result

    def require(condition, message):
        if not condition:
            raise RuntimeError(message)
        checks.append({"assertion": message, "result": "pass"})

    def success(result, label):
        require(result.returncode == 0 and "Success" in result.stdout, label)

    def instrument(phase, label):
        result = adb("shell", "am", "instrument", "-w", "-r", "-e", "phase", phase, RUNNER, timeout=180)
        (args.out / (label + ".txt")).write_text(result.stdout + result.stderr)
        require(result.returncode == 0 and "INSTRUMENTATION_CODE: -1" in result.stdout and "release checks passed" in result.stdout, label)

    def home(label):
        adb("shell", "input", "keyevent", "KEYCODE_HOME")
        for attempt in range(30):
            if attempt % 3 == 0:
                adb("shell", "input", "keyevent", "KEYCODE_HOME")
            state = adb("shell", "dumpsys", "activity", "activities").stdout
            if any(PACKAGE in s for s in state.splitlines() if "ResumedActivity" in s or "topResumedActivity" in s):
                (args.out / (label + ".txt")).write_text(state)
                require(True, label)
                return
            time.sleep(.5)
        (args.out / (label + "-failed.txt")).write_text(state)
        (args.out / (label + "-window.txt")).write_text(adb("shell", "dumpsys", "window").stdout)
        (args.out / (label + "-failed.png")).write_bytes(adb("exec-out", "screencap", "-p", binary=True).stdout)
        raise RuntimeError("Default Home did not resume EaglePort: " + label)

    def visible_node(attribute, value, label):
        # The activity can resume before the window has finished drawing.
        for _ in range(5):
            adb("shell", "rm", "-f", "/data/local/tmp/eagleport-release-ui.xml")
            dump = adb("shell", "uiautomator", "dump", "--compressed", "/data/local/tmp/eagleport-release-ui.xml")
            snapshot = adb("shell", "cat", "/data/local/tmp/eagleport-release-ui.xml").stdout
            (args.out / (label + ".xml")).write_text(snapshot)
            try:
                nodes = ET.fromstring(snapshot).iter("node")
                node = next((n for n in nodes if n.get("package") == PACKAGE and n.get(attribute) == value), None)
                if dump.returncode == 0 and node is not None:
                    return node
            except ET.ParseError:
                pass
            time.sleep(.4)
        raise RuntimeError("Expected visible " + value + " in " + label)

    def bounds(node):
        return list(map(int, re.findall(r"\d+", node.attrib["bounds"])))

    def check_library_keyboard():
        ime = adb("shell", "settings", "get", "secure", "default_input_method").stdout.strip()
        require(bool(ime) and ime != "null" and not ime.startswith(PACKAGE + "/"), "Android supplies the selected keyboard")
        grid = visible_node("content-desc", "Home application grid", "release-home")
        left, top, right, bottom = bounds(grid)
        middle = (left + right) // 2
        adb("shell", "input", "swipe", middle, top + (bottom - top) * 3 // 4, middle, top + (bottom - top) // 5, 270)
        field = visible_node("class", "android.widget.EditText", "release-library")
        left, top, right, bottom = bounds(field)
        adb("shell", "input", "tap", (left + right) // 2, (top + bottom) // 2)
        # Wait for the Android IME to be shown before delivering hardware input.
        for _ in range(50):
            state = adb("shell", "dumpsys", "input_method").stdout
            if re.search(r"(?:mInputShown|inputShown|mIsInputViewShown)=true", state):
                break
            time.sleep(.2)
        (args.out / "release-input-method.txt").write_text(state)
        require(bool(re.search(r"(?:mInputShown|inputShown|mIsInputViewShown)=true", state)), "Android displays its input method for Library search")
        adb("shell", "input", "text", "camera")
        field = visible_node("text", "camera", "release-library-input")
        require(field.get("class") == "android.widget.EditText" and field.get("focused") == "true", "release Library accepts input in its focused search field")
        require(adb("shell", "settings", "get", "secure", "default_input_method").stdout.strip() == ime, "release preserves the selected Android keyboard")
        adb("shell", "input", "keyevent", "KEYCODE_HOME")
        home("home-after-library-search")

    try:
        # Fresh release installation is independent of the compatible-update scenario.
        command = ["python3", "scripts/installation_probe.py", str(files["release"]), "--out", str(args.out / "clean-release")]
        env = os.environ.copy()
        subprocess.run(command, env=env, check=True, timeout=180)
        require(True, "owner-signed release clean installation and startup")
        adb("uninstall", PACKAGE + ".test")
        adb("uninstall", PACKAGE)
        success(install(Path("qa/apks/EaglePort-2.0.1-debug-3cb5858a.apk"), "historical-debug-install"), "historical debug APK clean installation")
        conflict = install(files["release"], "deliberate-certificate-conflict", replace=True)
        require(conflict.returncode != 0 and "INSTALL_FAILED_UPDATE_INCOMPATIBLE" in conflict.stdout + conflict.stderr, "cross-certificate update is rejected by Android as expected")
        adb("uninstall", PACKAGE)
        success(install(files["compatible_fixture"], "compatible-fixture-install"), "same-key historical test fixture clean installation")
        success(install(files["instrumentation"], "instrumentation-install", test=True), "separate test-only instrumentation installation")
        instrument("seed", "seed-update-settings")
        success(install(files["release"], "compatible-release-update", replace=True), "higher version same-key release update")
        require(len(adb("shell", "pm", "path", PACKAGE).stdout.strip().splitlines()) == 1, "release installs as one standalone APK")
        instrument("verify", "verify-update-settings")
        adb("shell", "am", "force-stop", PACKAGE)
        launched = adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity")
        (args.out / "restart.txt").write_text(launched.stdout + launched.stderr)
        require(launched.returncode == 0 and "Error" not in launched.stdout, "release restarts successfully")
        selected = adb("shell", "cmd", "package", "set-home-activity", PACKAGE + "/.MainActivity")
        (args.out / "default-home-selection.txt").write_text(selected.stdout + selected.stderr)
        require(selected.returncode == 0 and "Success" in selected.stdout, "Android accepted the default Home selection")
        resolved = adb("shell", "cmd", "package", "resolve-activity", "--brief", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.HOME")
        (args.out / "default-home-resolved.txt").write_text(resolved.stdout + resolved.stderr)
        require(PACKAGE + "/" in resolved.stdout, "Android resolves the Home intent to EaglePort")
        home("default-home-intent")
        pressure = adb("shell", "am", "send-trim-memory", PACKAGE, "RUNNING_CRITICAL")
        (args.out / "memory-pressure.txt").write_text(pressure.stdout + pressure.stderr)
        require(pressure.returncode == 0, "Android memory-pressure callback delivered")
        home("home-survives-memory-pressure")
        startup = adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity")
        (args.out / "startup.txt").write_text(startup.stdout + startup.stderr)
        visible_node("content-desc", "Home application grid", "release-home")
        require(True, "release Home is visible after restart")
        (args.out / "release-home.png").write_bytes(adb("exec-out", "screencap", "-p", binary=True).stdout)
        for command, name in [("meminfo", "memory"), ("cpuinfo", "cpu"), ("gfxinfo", "frames")]:
            (args.out / (name + ".txt")).write_text(adb("shell", "dumpsys", command, PACKAGE).stdout)
        check_library_keyboard()
        # Older Android versions defer writing preferred Home selection.
        # Let that normal system write settle before a forced ADB reboot.
        time.sleep(12)
        old_boot = adb("shell", "cat", "/proc/sys/kernel/random/boot_id").stdout.strip()
        adb("reboot")
        wait = adb("wait-for-device", timeout=180)
        require(wait.returncode == 0, "emulator reconnects after reboot")
        deadline = time.monotonic() + 180
        while time.monotonic() < deadline:
            if adb("shell", "getprop", "sys.boot_completed", timeout=20).stdout.strip() == "1" and adb("shell", "cat", "/proc/sys/kernel/random/boot_id").stdout.strip() not in ("", old_boot):
                break
            time.sleep(2)
        else:
            raise RuntimeError("Emulator boot timed out")
        adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
        adb("shell", "wm", "dismiss-keyguard")
        home("default-home-after-reboot")
        visible_node("content-desc", "Home application grid", "home-after-reboot")
        instrument("verify", "verify-settings-after-reboot")
        require(adb("shell", "settings", "get", "secure", "enabled_notification_listeners").stdout.find(PACKAGE) < 0, "launcher works without notification listener approval")
    finally:
        (args.out / "assertions.json").write_text(json.dumps(checks, indent=2) + "\n")
        (args.out / "package.txt").write_text(adb("shell", "dumpsys", "package", PACKAGE).stdout)
        (args.out / "logcat.txt").write_text(adb("logcat", "-d", "-v", "time").stdout)
    print(json.dumps(checks, indent=2))


if __name__ == "__main__":
    main()
