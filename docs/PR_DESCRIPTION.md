# Complete the v2.0.1 Pro launcher redesign

Home previously paged and scrolled, and customization previews did not cover
complete native page layouts. This update fits up to nine real apps and the dock
on one Home screen, uses both actual pages during gestures, preserves settings
context, and previews Home, Library, Control Center, Recent Apps and navigation
with the native renderers. Catalog and system broadcasts preserve focused
controls, and stale page callbacks cannot replace active content.

It adds categorized settings, six capability-aware performance profiles, bounded
rendering controls, a scrollable HSV color picker, an optional offline keyboard,
real status/notification/media integration, settings backups and discovery of
the APK in the official distribution repository. Package and preference storage
remain stable. The package version is 2.0.1, code 20101; Pro is the edition label.

Validation: Java 17 / SDK 35 build and APK assembly pass, all 12 JVM tests pass,
and Android lint reports zero errors and 28 advisories. The nine-version native
matrix, actual screenshots, large-font/nine-app checks and measured profile
workloads are recorded in [the acceptance report](redesign-v2.0.1.md).

Production in-place updates require the unavailable original signing key. The
standalone ocean wallpaper is missing, and a physical 1 GB phone has not been
verified. CI artifacts are development builds. Full physical/OEM and sustained
battery/thermal coverage are outside the recorded emulator results.

[Compare the source branch](https://github.com/Jeran24/Phone_launcher/compare/main...codex/v2.0.1-pro-redesign?expand=1).
