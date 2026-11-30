#!/usr/bin/env python3
"""Audit a standalone APK with official Android tools and independent ZIP/DEX checks."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import xml.etree.ElementTree as ET
import zipfile
import zlib

ANDROID = "{http://schemas.android.com/apk/res/android}"
PACKAGE = "com.eagleport.launcher"


def run(command):
    result = subprocess.run(list(map(str, command)), capture_output=True, text=True, timeout=120)
    if result.returncode:
        raise RuntimeError(f"{Path(str(command[0])).name} failed: {result.stdout}{result.stderr}")
    return result.stdout + result.stderr


def payload(apk):
    with zipfile.ZipFile(apk) as archive:
        return {n: hashlib.sha256(archive.read(n)).hexdigest() for n in archive.namelist()
                if n != "META-INF/version-control-info.textproto" and not n.endswith("/")
                and not re.fullmatch(r"META-INF/(?:MANIFEST\.MF|[^/]+\.(?:SF|RSA|DSA|EC))", n, re.I)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--baseline", action="store_true")
    parser.add_argument("--debug", action="store_true")
    parser.add_argument("--compare-unsigned", type=Path)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    sdk = Path(os.environ["ANDROID_HOME"])
    tools = sdk / "build-tools/36.0.0"
    signature = run([tools / "apksigner", "verify", "--verbose", "--print-certs", args.apk])
    (args.out / "signature.txt").write_text(signature)
    certs = re.findall(r"Signer #\d+ certificate SHA-256 digest: ([0-9a-f]+)", signature)
    assert len(certs) == 1 and "Verified using v2 scheme (APK Signature Scheme v2): true" in signature
    if not args.baseline and not args.debug:
        assert certs[0] == Path("config/release-certificate.sha256").read_text().strip(), "Wrong release certificate"
        assert "Android Debug" not in signature
    alignment = run([tools / "zipalign", "-c", "-P", "16", "-v", "4", args.apk])
    (args.out / "alignment.txt").write_text(alignment)
    manifest = run([sdk / "cmdline-tools/latest/bin/apkanalyzer", "manifest", "print", args.apk])
    # Some launcher scripts print environment notices before the XML declaration.
    manifest = manifest[manifest.index("<?xml"):] if "<?xml" in manifest else manifest[manifest.index("<manifest"):]
    (args.out / "manifest.xml").write_text(manifest)
    root = ET.fromstring(manifest)
    assert root.get("package") == PACKAGE and root.get("split") is None
    assert not root.findall("uses-split")
    uses_sdk = root.find("uses-sdk")
    assert int(uses_sdk.get(ANDROID + "minSdkVersion")) == 26
    application = root.find("application")
    assert application is not None and application.get(ANDROID + "testOnly", "false") != "true"
    assert application.get(ANDROID + "isSplitRequired", "false") != "true"
    version = int(root.get(ANDROID + "versionCode"))
    debuggable = application.get(ANDROID + "debuggable", "false") == "true"
    if not args.baseline:
        assert version == 20201 and root.get(ANDROID + "versionName") == "2.0.2"
        assert int(uses_sdk.get(ANDROID + "targetSdkVersion")) == 36
        assert debuggable == args.debug, "Wrong build variant"
        permissions = {n.get(ANDROID + "name") for n in root.findall("uses-permission")}
        assert permissions == {"android.permission." + n for n in ["INTERNET", "ACCESS_NETWORK_STATE", "MODIFY_AUDIO_SETTINGS"]}, permissions
        assert not application.findall("provider") and not application.findall("receiver")
        services = {n.get(ANDROID + "name"): n for n in application.findall("service")}
        assert set(services) == {PACKAGE + ".NotificationBridge", PACKAGE + ".UpdateJob"}
        assert services[PACKAGE + ".NotificationBridge"].get(ANDROID + "permission") == "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"
        assert services[PACKAGE + ".UpdateJob"].get(ANDROID + "permission") == "android.permission.BIND_JOB_SERVICE"
        assert services[PACKAGE + ".UpdateJob"].get(ANDROID + "exported") == "false"
    main = next(n for n in application.findall("activity") if n.get(ANDROID + "name") == PACKAGE + ".MainActivity")
    assert main.get(ANDROID + "exported") == "true"
    filters = [{n.get(ANDROID + "name") for n in f} for f in main.findall("intent-filter")]
    assert any({"android.intent.action.MAIN", "android.intent.category.HOME", "android.intent.category.DEFAULT"} <= f for f in filters)
    assert any({"android.intent.action.MAIN", "android.intent.category.LAUNCHER"} <= f for f in filters)
    for f in root.findall("uses-feature"):
        if not args.baseline:
            assert f.get(ANDROID + "required") == "false", "Unnecessary required hardware"
    classes = set()
    dex_files = []
    with zipfile.ZipFile(args.apk) as archive:
        names = archive.namelist()
        assert len(names) == len(set(names)), "Duplicate ZIP entries"
        assert archive.testzip() is None
        assert "AndroidManifest.xml" in names and "resources.arsc" in names
        assert archive.getinfo("resources.arsc").compress_type == zipfile.ZIP_STORED
        assert not [n for n in names if n.startswith("lib/")], "Unexpected native architecture dependency"
        for name in names:
            if not name.endswith(".dex"):
                continue
            data = archive.read(name)
            assert data[:4] == b"dex\n"
            def u(offset):
                return struct.unpack_from("<I", data, offset)[0]
            assert u(32) == len(data) and u(40) == 0x12345678
            assert u(8) == zlib.adler32(data[12:]) & 0xffffffff
            assert data[12:32] == hashlib.sha1(data[32:]).digest()
            assert data[4:7] in [b"035", b"037", b"038"], "DEX exceeds minimum SDK compatibility"
            def string(index):
                position = u(u(60) + 4 * index)
                while data[position] & 128:
                    position += 1
                position += 1
                return data[position:data.index(b"\0", position)].decode("utf-8", errors="replace")
            for index in range(u(96)):
                type_index = u(u(100) + index * 32)
                classes.add(string(u(u(68) + type_index * 4)))
            dex_files.append({"name": name, "bytes": len(data), "version": data[4:7].decode()})
    assert dex_files
    for tag in ["activity", "service", "receiver", "provider"]:
        for node in application.findall(tag):
            name = node.get(ANDROID + "name")
            assert "L" + name.replace(".", "/") + ";" in classes, "Missing component class: " + name
    run([tools / "aapt2", "dump", "resources", args.apk])
    if args.compare_unsigned:
        signed, unsigned = payload(args.apk), payload(args.compare_unsigned)
        assert signed == unsigned, "Signed candidate payload differs from this source build"
    result = {"file": args.apk.name, "sha256": hashlib.sha256(args.apk.read_bytes()).hexdigest(),
              "bytes": args.apk.stat().st_size, "package": PACKAGE, "version_code": version,
              "version_name": root.get(ANDROID + "versionName"), "min_sdk": 26,
              "target_sdk": int(uses_sdk.get(ANDROID + "targetSdkVersion")), "debuggable": debuggable,
              "test_only": False, "standalone": True, "certificate_sha256": certs[0],
              "dex": dex_files, "result": "pass", "source_payload_matches": bool(args.compare_unsigned)}
    (args.out / "result.json").write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
