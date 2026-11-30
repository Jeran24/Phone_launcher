#!/usr/bin/env python3
"""Manually sign reviewed CI payloads with the existing permanent owner key."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile

from verify_apk import payload


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("payloads", type=Path)
    parser.add_argument("--build-run", required=True)
    parser.add_argument("--build-source", required=True)
    args = parser.parse_args()
    names = ["EAGLEPORT_KEYSTORE", "EAGLEPORT_STORE_PASSWORD", "EAGLEPORT_KEY_ALIAS", "EAGLEPORT_KEY_PASSWORD"]
    if not all(os.environ.get(name) for name in names):
        raise SystemExit("Permanent signing credentials are required; this script never creates a key")
    sdk = Path(os.environ["ANDROID_HOME"]) / "build-tools/36.0.0"
    source = subprocess.check_output(["git", "-c", "safe.directory=" + str(Path.cwd()), "rev-parse", "HEAD"], text=True).strip()
    if source != args.build_source:
        raise SystemExit("Current source must match the reviewed CI payload revision")
    app = next(args.payloads.rglob("app-unsigned-unsigned.apk"))
    test = next(args.payloads.rglob("*androidTest.apk"))
    pinned = Path("config/release-certificate.sha256").read_text().strip()
    output = Path("qa/apks")
    output.mkdir(exist_ok=True)
    metadata = {"build_run": args.build_run, "build_source": args.build_source,
                "certificate_sha256": pinned, "version_name": "2.0.2", "version_code": 20201}
    record = Path("qa/release-candidate.json")
    previous = json.loads(record.read_text()) if record.exists() else {}
    for role, original in [("release", app), ("instrumentation", test),
                           ("compatible_fixture", Path("qa/apks/EaglePort-2.0.1-debug-3cb5858a.apk"))]:
        # Test-only changes must never replace an already reviewed release binary.
        if role == "release" and "release" in previous and (
            previous["version_code"], previous["version_name"]
        ) == (metadata["version_code"], metadata["version_name"]):
            entry = previous["release"]
            existing = Path(entry["file"])
            verified = subprocess.check_output(
                [sdk / "apksigner", "verify", "--verbose", "--print-certs", existing], text=True
            )
            if (hashlib.sha256(existing.read_bytes()).hexdigest() != entry["sha256"]
                    or "Signer #1 certificate SHA-256 digest: " + pinned not in verified):
                raise SystemExit("Existing release does not match its checksum and certificate")
            if payload(existing) != payload(original):
                raise SystemExit("The application changed. Increase its version before signing a new release.")
            metadata[role] = entry
            continue
        with tempfile.TemporaryDirectory(prefix="eagleport-sign-") as directory:
            aligned, signed = Path(directory) / "aligned.apk", Path(directory) / "signed.apk"
            subprocess.run([sdk / "zipalign", "-f", "-P", "16", "4", original, aligned], check=True)
            command = [str(sdk / "apksigner"), "sign", "--ks", os.environ["EAGLEPORT_KEYSTORE"],
                       "--ks-key-alias", os.environ["EAGLEPORT_KEY_ALIAS"],
                       "--ks-pass", "env:EAGLEPORT_STORE_PASSWORD", "--key-pass", "env:EAGLEPORT_KEY_PASSWORD",
                       "--v1-signing-enabled", "false", "--v2-signing-enabled", "true",
                       "--v3-signing-enabled", "true", "--v4-signing-enabled", "false", "--out", str(signed), str(aligned)]
            subprocess.run(command, check=True, capture_output=True)
            report = subprocess.check_output([sdk / "apksigner", "verify", "--verbose", "--print-certs", signed], text=True)
            if "Signer #1 certificate SHA-256 digest: " + pinned not in report:
                raise SystemExit("The key does not match the pinned release certificate")
            contents = signed.read_bytes()
            digest = hashlib.sha256(contents).hexdigest()
            path = output / (role + "-" + digest[:16] + ".apk")
            if path.exists() and path.read_bytes() != contents:
                raise SystemExit("Refusing to replace different bytes under an existing filename")
            path.write_bytes(contents)
            metadata[role] = {"file": str(path), "sha256": digest, "bytes": len(contents)}
    Path("qa/release-candidate.json").write_text(json.dumps(metadata, indent=2) + "\n")
    print(json.dumps(metadata, indent=2))


if __name__ == "__main__":
    main()
