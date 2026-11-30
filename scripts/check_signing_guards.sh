#!/usr/bin/env bash
set -eu
mkdir -p app/build/reports/signing-guards
if env -u EAGLEPORT_KEYSTORE -u EAGLEPORT_STORE_PASSWORD -u EAGLEPORT_KEY_ALIAS -u EAGLEPORT_KEY_PASSWORD ./gradlew --no-daemon verifyReleaseSigning > app/build/reports/signing-guards/missing-key.txt 2>&1; then
  echo 'Release signing unexpectedly accepted missing credentials' >&2
  exit 1
fi
python3 - <<'PY'
from pathlib import Path
assert 'Release signing credentials are missing' in Path('app/build/reports/signing-guards/missing-key.txt').read_text()
PY
if EAGLEPORT_KEYSTORE="$HOME/.android/debug.keystore" EAGLEPORT_STORE_PASSWORD=android EAGLEPORT_KEY_ALIAS=androiddebugkey EAGLEPORT_KEY_PASSWORD=android ./gradlew --no-daemon verifyReleaseSigning > app/build/reports/signing-guards/wrong-key.txt 2>&1; then
  echo 'Release signing unexpectedly accepted the CI debug identity' >&2
  exit 1
fi
python3 - <<'PY'
from pathlib import Path
assert 'does not match the pinned permanent identity' in Path('app/build/reports/signing-guards/wrong-key.txt').read_text()
PY
echo 'Missing and wrong signing credentials are both rejected'
