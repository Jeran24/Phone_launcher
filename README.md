# EaglePort OS v2.0.1_Pro — Ocean Glass

Native Java / Android Views launcher for Android 8.0 and newer (API 26 minimum; compile/target API 35).
Application ID: `com.eagleport.launcher`. No WebView; includes an optional offline Android input method.

## Build and download

GitHub Actions runs automatically for code pushes and pull requests, with
**Java 17, Gradle 8.9, Android SDK 35, Build Tools 35.0.0**. Documentation-only
changes skip CI. You can also open Android build and checks in Actions, select
Run workflow, choose `codex/v2.0.1-pro-redesign`, and select all APIs or one API.
Download the `EaglePort-v2.0.1-Pro-debug` artifact from a successful [Actions run](https://github.com/Jeran24/Phone_launcher/actions/runs/46293351194).
The artifact contains `app-debug.apk`. The emulator job uploads actual Android
screenshots, UI assertions, logcat, memory and frame statistics separately.

For a local build, install JDK 17 and Android SDK 35, set `ANDROID_HOME`, and run:

```sh
git clone https://github.com/Jeran24/phone_launcher.git
cd phone_launcher
git checkout codex/v2.0.1-pro-redesign
./gradlew --no-daemon testDebugUnitTest lintDebug assembleDebug
```

The checked-in wrapper pins Gradle **8.9** with a SHA-256 distribution check; the Android Gradle Plugin is **8.7.3**. APK output:
`app/build/outputs/apk/debug/app-debug.apk`. Android Studio can open this directory.
The repository does not require third-party runtime libraries.

## Install

1. Download and unzip the debug APK artifact. Open the APK using Android's package
   installer, granting installation approval to your chosen file manager if asked.
2. Or use an authorized USB connection: `adb install -r app-debug.apk`.
3. Complete or skip optional welcome steps. Choose **Default launcher** in
   Launcher Settings to select EaglePort through Android's Home app selector.
4. Keep your previous launcher installed. Android Settings → Apps → Default apps
   → Home app lets you switch back.

The debug APK is a development build. Production releases require your private,
stable signing key. CI debug signing keys are ephemeral and cannot guarantee
updates between different Actions runs. Do not uninstall an existing installation
to work around a signature mismatch if you need to retain its settings.

## Launcher gestures

| Gesture inside EaglePort | Action |
| --- | --- |
| Swipe left on Home | Phone Status |
| Swipe right on Home | Notifications |
| Swipe up in the main area on Home | App Library |
| Swipe up from the bottom-left zone | Previous launcher page |
| Swipe up from the bottom-center zone | Home |
| Swipe up from the bottom-right zone | Recent Apps |

Bottom zones sit above Android's reserved system navigation inset. The central
indicator has no surrounding rectangle. Android's bars can reappear with a system
edge swipe. These gestures apply to EaglePort, never unrelated applications.
Sliders, switches, text fields, keyboard, long presses and the recent-card carousel
retain their normal interactions. Accessible bottom-zone taps are also supported.
Back keeps real page history: Phone Status → Launcher Settings → Welcome Guide →
Back returns through the same pages.

## Redesign specification and current acceptance

See [v2.0.1 engineering and acceptance report](docs/redesign-v2.0.1.md) for the
30-task requirement matrix, verified versus untested behavior, original-asset
limitations, and the published APK signing mismatch. This report supersedes the
older v1.1 verification record. Source remains native Java; no architecture rewrite.

Home has one measured grid with at most nine apps and a separate dock. Home has
no branding/search/header buttons or scrolling. Swipe down from the top for
Control Center. Swipe right on Status, Settings or Notifications to return Back.
The optional EaglePort keyboard is enabled and selected through Android; users
can keep any existing input method. Its code logs/stores/transmits no typed input.

Profiles are Automatic Optimization, Maximum Performance, Battery Saver, Balanced,
Maximum Visual Quality and Custom. Safety reductions preserve chosen preferences.
Weather is optional and sends only user-selected coordinates to Open-Meteo.
Updates inspect the actual official repository APK rather than GitHub Releases.

## Features

- Real installed apps, asynchronous cached icons, searchable scrolling library,
  grid or staggered honeycomb arrangement, adaptive columns and adjustable sizes.
- Long press an app to add/remove Home or Dock shortcuts or open Android app info.
  Home supports nine shortcuts on one screen; the dock supports four.
  Optional Home widgets yield space to the app grid on compact or large-font displays.
- Five color themes, custom accent, light appearance, glass quality/reflections,
  gradients/shadows, opacity/rim intensity, photo wallpaper, fit/crop and tint.
- Settings switches, sliders and colors update in place; preferences and scroll
  position survive navigation and compatible signed updates. Catalog, clock and
  battery updates preserve active text input. Gesture detail and app-opening
  animations can be adjusted separately.
- Eight welcome steps and illustrated gesture lessons and both developers' names.
- Real battery/charging/temperature/health, RAM, storage, Android and device model.
- Supported Android connectivity/settings panels, media volume, launcher-window
  brightness and available media session transport controls.
- Optional local notification mirroring with Android approval, real active cards,
  notification opening, eligible dismissal and live updates. Disable mirroring in
  Launcher Settings or revoke Android's notification access. Notification content
  is never stored or uploaded by EaglePort.
- Recent Apps is launch history with app identity cards and individual removal.
  Clearing it does not close applications or manage Android system tasks.
- Six adaptive performance profiles. Hardware/memory signals,
  bounded icon caches, sampled wallpapers, reduced-motion support and optional
  wallpaper blur on Android 12+. Actual Home, Library, Control Center, Recents and navigation previews use the
  native page renderers. Custom feature switches apply in Custom Mode;
  animation, widget and background preferences also reduce preset effects.
- Watch-inspired lock face **preview**; Android Keyguard handles real security.
- Official update metadata from [Jeran24/Releases](https://github.com/Jeran24/Releases/tree/main/Android-releases),
  recovery and safe appearance reset. Downloads/installations use Android approval.

## Preview and verification

Open `index.html` with its `assets/` folder, or run `python3 -m http.server 4173`.
The browser preview uses sample app artwork from the existing prototype; the APK
uses installed Android icons. Browser system controls explain their APK behavior.
The browser's Battery API is used only where available. No fake notifications,
hardware statistics or live task screenshots are supplied.

See [work.txt](work.txt) for milestone evidence, limitations and remaining risks,
[validation](docs/validation.md) for test results and reference comparison, and
the [native screenshot gallery](docs/screenshots/v2/README.md).
Current build, Android matrix, screenshots and measured limitations are recorded in
[the v2 acceptance report](docs/redesign-v2.0.1.md).
Run device smoke checks only on a disposable emulator: `python3 scripts/android_smoke.py`.
The script deliberately refuses to clear data on a physical phone.

## Compatible updates and signing

Keep `com.eagleport.launcher`, the release signing certificate,
`eagleport_settings`, existing shortcut keys, and `wallpaper-v1.webp` stable.
The package version name is `2.0.1`; `Pro` is the edition label.
Version code is 20101; future updates must use a higher version code. Do not clear
storage or uninstall when upgrading. Preference schema changes are additive.

For a release, configure a local ignored `signing.properties` file with
`storeFile`, `storePassword`, `keyAlias`, and `keyPassword`, then run
`./gradlew assembleRelease`. Keep keys and passwords outside Git. The configured
release build uses those credentials when present; without them the release APK
is unsigned. Official publication and production signing are separate from CI
verification artifacts.
