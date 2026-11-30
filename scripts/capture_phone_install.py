#!/usr/bin/env python3
"""Owner-run physical phone diagnostics. Never uninstall, clear data or change security."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("apk", type=Path)
parser.add_argument("--serial", required=True)
parser.add_argument("--out", required=True, type=Path)
parser.add_argument("--sha256", required=True)
parser.add_argument("--install", action="store_true", help="Explicitly attempt ordinary ADB installation")
parser.add_argument("--update", action="store_true", help="Use -r to preserve an existing compatible installation")
args = parser.parse_args()
digest = hashlib.sha256(args.apk.read_bytes()).hexdigest()
if digest != args.sha256.lower():
    raise SystemExit("Downloaded APK checksum differs; installation was not attempted")
args.out.mkdir(parents=True, exist_ok=True)

def adb(*words):
    return subprocess.run(["adb", "-s", args.serial, *map(str, words)], capture_output=True, text=True, timeout=180)

if adb("get-state").stdout.strip() != "device":
    raise SystemExit("Phone is not connected and authorized for ADB")
record = {"file": args.apk.name, "sha256": digest, "install_attempted": False}
for prop in ["ro.build.version.sdk", "ro.build.version.release", "ro.product.manufacturer", "ro.product.model", "ro.product.cpu.abilist", "ro.config.low_ram", "ro.build.fingerprint"]:
    record[prop] = adb("shell", "getprop", prop).stdout.strip()
for name, command in {
    "storage": ["shell", "df", "-h", "/data"],
    "package-before": ["shell", "dumpsys", "package", "com.eagleport.launcher"],
    "users": ["shell", "pm", "list", "users"],
    "user-restrictions": ["shell", "dumpsys", "user"],
    "device-policy": ["shell", "dumpsys", "device_policy"],
}.items():
    result = adb(*command)
    (args.out / (name + ".txt")).write_text(result.stdout + result.stderr)
def installer_messages():
    result = adb("logcat", "-d", "-v", "time")
    tokens = ("com.eagleport.launcher", "packagemanager", "packageinstaller", "install_failed", "install_parse_failed")
    return "".join(line + "\n" for line in result.stdout.splitlines() if any(token in line.lower() for token in tokens))

(args.out / "installation-messages-before.txt").write_text(installer_messages())
if args.install:
    present = adb("shell", "pm", "path", "com.eagleport.launcher").stdout.strip()
    if present and not args.update:
        raise SystemExit("Package already exists. Nothing removed. Use --update only for a compatible signed update.")
    result = adb("install", "--no-streaming", *(["-r"] if args.update else []), str(args.apk.resolve()))
    record["install_attempted"] = True
    record["install"] = {"exit_code": result.returncode, "stdout": result.stdout, "stderr": result.stderr}
    (args.out / "install.txt").write_text(result.stdout + result.stderr)
    (args.out / "installation-messages.txt").write_text(installer_messages())
(args.out / "result.json").write_text(json.dumps(record, indent=2) + "\n")
print("Saved local diagnostics to", args.out)
if args.install:
    raise SystemExit(record["install"]["exit_code"])
