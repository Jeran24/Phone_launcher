# EaglePort OS v1.1: Ocean Glass launcher and Android verification

The previous launcher used obsolete gestures, reset settings scroll after edits,
and lacked complete notifications, onboarding and Control Center behavior.
This implements the supplied v1.1 guide in native Java, with real installed apps,
page history, persistent customization, Phone Status, app identity recents,
supported Android controls, optional local notifications, welcome lessons,
performance profiles, recovery and official update discovery.

Adds a Gradle 8.9 wrapper with distribution verification, Java 17 / SDK 35 CI,
ten JVM regression tests, lint, API26/API35 emulator smoke jobs and screenshot /
performance artifacts. The HTML preview follows the final gesture specification
and uses ordinary text inputs, clearly identified sample apps and empty
notification states. The application ID and preference/shortcut storage remain
compatible.

Verified source `b48fcb3` passed [Actions run 46179584996](https://github.com/Jeran24/Phone_launcher/actions/runs/46179584996): ten unit tests, Android lint (zero errors, 15 advisories), APK assembly, 30 API26 UI assertions and 37 API35 UI assertions. Actual screenshots and raw memory/frame measurements are included. Emulator frame deadline misses remain substantial; physical-device performance is not established.

Validation evidence and manual-device limitations are in `docs/validation.md`
and `work.txt`. Production signing keys and private configuration are excluded.

PR creation is blocked by the installed integration and existing token's PR
write permissions (both returned HTTP403); source pushes succeeded.
[Open the prepared branch comparison](https://github.com/Jeran24/Phone_launcher/compare/main...codex/eagleport-v1.1-final-ui?expand=1).
