#!/usr/bin/env python3
"""Copy the verified immutable signed candidate into the final release filenames."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--out", type=Path, required=True)
args = parser.parse_args()
metadata = json.loads(Path("qa/release-candidate.json").read_text())
assert metadata["certificate_sha256"] == Path("config/release-certificate.sha256").read_text().strip()
assert metadata["version_name"] == "2.0.2" and metadata["version_code"] == 20201
source = Path(metadata["release"]["file"])
digest = hashlib.sha256(source.read_bytes()).hexdigest()
assert digest == metadata["release"]["sha256"]
args.out.mkdir(parents=True, exist_ok=True)
target = args.out / "EaglePort-OS-v2.0.2-release.apk"
if target.exists() and hashlib.sha256(target.read_bytes()).hexdigest() != digest:
    raise SystemExit("Different bytes already occupy this release filename; bump the release version")
shutil.copy2(source, target)
target.with_suffix(".apk.sha256").write_text(digest + "  " + target.name + "\n")
(args.out / "release-identity.json").write_text(json.dumps(metadata, indent=2) + "\n")
print("Packaged", target.name, digest)
