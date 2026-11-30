#!/usr/bin/env python3
"""Capture real Package Manager output on a disposable emulator, never a phone."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import time

PACKAGE = "com.eagleport.launcher"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    prefix = [os.environ.get("ADB", "adb")]
    if os.environ.get("ANDROID_SERIAL"):
        prefix += ["-s", os.environ["ANDROID_SERIAL"]]

    def adb(*words, timeout=120):
        return subprocess.run(prefix + list(words), capture_output=True, text=True, timeout=timeout)

    serial = adb("get-serialno").stdout.strip()
    qemu = adb("shell", "getprop", "ro.kernel.qemu").stdout.strip()
    if not serial.startswith("emulator-") or qemu != "1":
        raise SystemExit("Refusing to uninstall or install on a physical device")
    record = {"file": args.apk.name, "bytes": args.apk.stat().st_size,
              "sha256": hashlib.sha256(args.apk.read_bytes()).hexdigest(), "serial": serial,
              "sdk": adb("shell", "getprop", "ro.build.version.sdk").stdout.strip(),
              "abis": adb("shell", "getprop", "ro.product.cpu.abilist").stdout.strip(),
              "meminfo": adb("shell", "cat", "/proc/meminfo").stdout.splitlines()[0]}
    (args.out / "devices.txt").write_text(adb("devices", "-l").stdout)
    adb("uninstall", PACKAGE)
    present = adb("shell", "pm", "path", PACKAGE).stdout.strip()
    if present:
        raise SystemExit("Clean-install precondition failed: package still present")
    adb("logcat", "-c")
    installed = adb("install", "--no-streaming", str(args.apk.resolve()))
    record["install"] = {"exit_code": installed.returncode, "stdout": installed.stdout, "stderr": installed.stderr}
    (args.out / "install.txt").write_text(installed.stdout + installed.stderr)
    try:
        if installed.returncode != 0 or "Success" not in installed.stdout:
            raise RuntimeError("Package Manager rejected the APK; see install.txt")
        launched = adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity")
        record["startup"] = {"exit_code": launched.returncode, "stdout": launched.stdout, "stderr": launched.stderr}
        if launched.returncode != 0 or "Error" in launched.stdout + launched.stderr:
            raise RuntimeError("Activity startup failed")
        time.sleep(3)
        activities = adb("shell", "dumpsys", "activity", "activities").stdout
        (args.out / "activities.txt").write_text(activities)
        if not any(PACKAGE in s for s in activities.splitlines() if "ResumedActivity" in s or "topResumedActivity" in s):
            raise RuntimeError("Launcher did not remain the resumed activity")
        record["result"] = "pass"
    finally:
        (args.out / "package.txt").write_text(adb("shell", "dumpsys", "package", PACKAGE).stdout)
        (args.out / "logcat.txt").write_text(adb("logcat", "-d", "-v", "time").stdout)
        (args.out / "result.json").write_text(json.dumps(record, indent=2) + "\n")
    print(json.dumps(record, indent=2))


if __name__ == "__main__":
    main()
