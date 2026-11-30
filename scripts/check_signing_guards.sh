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
./gradlew --no-daemon signingReport > app/build/reports/signing-guards/signing-report.txt 2>&1
EAGLEPORT_TEST_DEBUG_KEYSTORE="$(python3 - <<'PYKEY'
import re
from pathlib import Path
report=Path('app/build/reports/signing-guards/signing-report.txt').read_text()
match=re.search(r'Config: debug\s+Store: ([^\n]+)',report)
assert match and Path(match[1].strip()).is_file(), 'AGP debug keystore not found in signing report'
print(match[1].strip())
PYKEY
)"
if EAGLEPORT_KEYSTORE="$EAGLEPORT_TEST_DEBUG_KEYSTORE" EAGLEPORT_STORE_PASSWORD=android EAGLEPORT_KEY_ALIAS=androiddebugkey EAGLEPORT_KEY_PASSWORD=android ./gradlew --no-daemon verifyReleaseSigning > app/build/reports/signing-guards/wrong-key.txt 2>&1; then
  echo 'Release signing unexpectedly accepted the CI debug identity' >&2
  exit 1
fi
python3 - <<'PY'
from pathlib import Path
assert 'does not match the pinned permanent identity' in Path('app/build/reports/signing-guards/wrong-key.txt').read_text()
PY
echo 'Missing and wrong signing credentials are both rejected'
