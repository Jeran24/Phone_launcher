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
    environment = {key: adb("shell", "getprop", key).stdout.strip() for key in [
        "ro.build.version.sdk", "ro.build.version.sdk_full", "ro.build.version.release",
        "ro.build.fingerprint", "ro.product.cpu.abilist", "ro.config.low_ram"]}
    environment["page_size"] = adb("shell", "getconf", "PAGESIZE").stdout.strip()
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
        instrument("verify", "verify-update-and-release-ui")
        selected = adb("shell", "cmd", "package", "set-home-activity", PACKAGE + "/.MainActivity")
        (args.out / "default-home-selection.txt").write_text(selected.stdout + selected.stderr)
        home("default-home-intent")
        pressure = adb("shell", "am", "send-trim-memory", PACKAGE, "RUNNING_CRITICAL")
        (args.out / "memory-pressure.txt").write_text(pressure.stdout + pressure.stderr)
        require(pressure.returncode == 0, "Android memory-pressure callback delivered")
        home("home-survives-memory-pressure")
        startup = adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity")
        (args.out / "startup.txt").write_text(startup.stdout + startup.stderr)
        (args.out / "release-home.png").write_bytes(adb("exec-out", "screencap", "-p", binary=True).stdout)
        for command, name in [("meminfo", "memory"), ("cpuinfo", "cpu"), ("gfxinfo", "frames")]:
            (args.out / (name + ".txt")).write_text(adb("shell", "dumpsys", command, PACKAGE).stdout)
        adb("shell", "am", "force-stop", PACKAGE)
        launched = adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity")
        require(launched.returncode == 0 and "Error" not in launched.stdout, "release restarts successfully")
        # Older Android versions defer writing preferred Home selection.
        # Let that normal system write settle before a forced ADB reboot.
        time.sleep(12)
        old_boot = adb("shell", "cat", "/proc/sys/kernel/random/boot_id").stdout.strip()
        adb("reboot")
        adb("wait-for-disconnect", timeout=60)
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
        instrument("verify", "verify-settings-after-reboot")
        require(adb("shell", "settings", "get", "secure", "enabled_notification_listeners").stdout.find(PACKAGE) < 0, "launcher works without notification listener approval")
    finally:
        (args.out / "assertions.json").write_text(json.dumps(checks, indent=2) + "\n")
        (args.out / "package.txt").write_text(adb("shell", "dumpsys", "package", PACKAGE).stdout)
        (args.out / "logcat.txt").write_text(adb("logcat", "-d", "-v", "time").stdout)
    print(json.dumps(checks, indent=2))


if __name__ == "__main__":
    main()
