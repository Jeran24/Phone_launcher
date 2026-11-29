# EaglePort OS v2.0.1_Pro engineering record

This update follows the local 59-page Redesign.pdf. It preserves the existing
native Java architecture, package `com.eagleport.launcher`, API26 minimum,
preference file and private wallpaper path. Version code is 20101; target/compile
SDK35 and Build Tools35 remain pinned. The user confirmed Phone_launcher as the
correct source repository; the PDF's phone4launcher name was outdated.

## Changes and root causes

- Home previously paged and scrolled. A measured LauncherGrid now constrains
  icon sizes to a single screen, with at most nine main-grid apps plus the dock.
  Existing extra shortcuts are archived in `home_apps_archive`, not discarded.
  Shortcut editing offers earlier/later/remove arrangement controls.
- Repeated header buttons and Home branding/search are removed. Library has
  only search, installed apps and navigation. Real installed artwork is kept in
  proportion inside rounded-square glass containers.
- Honeycomb uses half-column staggering and a sqrt(3)/2 row pitch. Layouts
  reserve the extra half-column and adjust icon dimensions to keep touch regions
  within the display. Library remains a recycled scrolling GridView.
- Page-specific gestures replace the old global right-to-Control shortcut.
  Home: right Notifications, left Phone Status, up Library, top-down Control.
  Right returns from Status, Settings, Notifications and Library; Control ignores
  horizontal navigation. Three bottom zones remain Back/Home/launcher recents.
  Source content follows movement; release/cancel commits or restores navigation.
- Categorized settings include offline keyword search, in-place controls and
  preserved Back context. Fresh page navigation resets scroll; active changes do
  not reset it. Library search clears after ten seconds and when leaving.
- Live icon previews use LauncherGrid and real installed app icons while the
  original slider retains its touch stream. Unrelated controls become transparent
  without layout jumps; they return when dragging stops. Color picking supports
  saturation/value, hue, HEX, presets, selected-color feedback, recent colors,
  Apply, Reset and cancellation restoring the previous accent.
- Six profiles: Automatic, Maximum Performance, Battery Saver, Balanced,
  Maximum Visual Quality and Custom. Compatibility checks cover Android API,
  low-RAM classification, memory, processor count, system power saving and
  supported thermal state. Memory-pressure reductions persist for two minutes,
  preserving the selected profile and unrelated settings.
- Optional offline InputMethodService keyboard supports English, numbers,
  symbols, shift/caps, space, deletion, Enter and the Android keyboard picker.
  It makes no network calls and does not log or store typed input.
- Status separates process PSS from device RAM, and shows actual display/API,
  manufacturer/model, battery and data-volume storage information.
- Four recents appearances and real launch-intent reopening replace the fixed
  carousel. Invalid history entries are filtered. These remain honest launcher
  history cards, not privileged system task screenshots or task killers.
- Control layout/visibility, media panel/artwork, notification grouping/privacy,
  cache/image bounds, blur/reflections/glow/icon effects and refresh controls are
  configurable. Media callback registrations end on navigation/pause.
- Glass shaders/paths are cached on bounds changes. Notification view references
  are released before rebuilding. App catalog enumeration is cached until package
  changes. Wallpaper decoding and I/O remain off the main thread.
- User-selected weather coordinates are optional; requests go to Open-Meteo only
  when its widget is enabled, with cached readings and bounded refresh intervals.
  No device-location permission is requested. JSON settings export/restore uses
  Android's document picker; photo files are deliberately not embedded.

## Actual update distribution and signing investigation

The official repository README links `Android-releases/EaglePortOs.apk` (93,102
bytes at inspection). GitHub Releases/latest returns404. The earlier checker
therefore queried the wrong distribution mechanism.

The published APK has package `com.eagleport.launcher`, versionName1.1,
versionCode11, minSdk26 and targetSdk35. Its certificate SHA256 is:
`48c9ae99588a5f3951cf8132ddb20e4af8d88dbb3bbf13d3abb7cbeaef86030c`.
An initial v2 CI build used certificate:
`a36d3c1b136e2ac19b2d253b2eef4209624e10c3cc2d0c50a935f3254eeb50f3`.
They are different Android Debug certificates. This explains why these artifacts
cannot replace that published installation in place. Version/package changes
alone cannot repair a certificate mismatch. The original compatible private key
is required; it was not supplied. No key was generated for production or committed.

The new checker discovers the actual official APK file, rate-limits automatic
checks, uses HTTPS, limits download size, validates the repository blob digest,
inspects package/version/minimum API/signers and grants the Android installer
read-only access to one verified cache file. Android performs final APK signature
verification and installation approval. A mismatch is reported rather than
suggesting uninstall. Background checks use Android JobScheduler and may be delayed
by Android. No production release has been published.

## Verification and acceptance matrix

Initial runtime evidence: Actions46245396220, sourcee4e2f64. Build, lint and unit
checks passed. API35 passed real app launch, six profiles, search timeout, optional
keyboard rendering, settings scroll, restart, same-build signed reinstall, default
Home, four display configurations and fatal-log checks. Other APIs exposed a test
assumption that Settings must remain visible after clearing a filter; the restored
full list can place that app below the viewport. The corrected test checks the
restored list and empty search field. A subsequent API29 run also showed that
slow UI hierarchy capture could outlast the required search timer; the fixed-size
emulator driver now taps the first filtered cell promptly and then verifies the
actual resumed Android Settings activity. Keyboard keys are similarly located
once and then tapped directly, rather than delaying between every character.

Latest verification and measured profile comparisons are appended after CI.
The current matrix provisions API26/28/29/30/31/33/34/35/36; API26 requests1024MiB
emulator RAM and other jobs request2048MiB. Requested AVD RAM is not a claim of
physical-phone equivalence; actual device dumps are retained. Each profile's
frame counters are reset before equivalent scripted workloads on API26/API35.
No guaranteed RAM, FPS or battery improvement is claimed.

Browser preview: Browser plugin/skill absent, so Playwright Core and installed
Chrome were used without adding dependencies to the app. Four viewport checks
(320x568,480x960,720x1280,1365x1000) passed Home header removal, filtering, fresh
entry clearing and zero page errors. Native-only IME, installer and device
features are not simulated as working browser integrations.

| PDF task | Status and scope |
| --- | --- |
| 001 references | All eight original images inspected. No separate wallpaper/color-picker/defect attachment found. |
| 002 compatibility | Central capability layer implemented; per-API results below. Physical manufacturers untested. |
| 003 Home | Single-screen nine-app cap, adaptive bounds and arrangement implemented; exhaustive nine-app/large-font combinations need broader coverage. |
| 004 Library | Minimal UI, filtering, timer and exit reset implemented; initial API35 flow tested. |
| 005 previews | Real icon/slider previews implemented and scroll restoration tested; full Recent/Navigation preview variants remain partial. |
| 006 honeycomb | True stagger/pitch implemented; extended reorder/large-catalog stress remains untested. |
| 007 Control | Real supported shortcuts/audio/window brightness/media; OEM/player coverage remains manual. |
| 008 gestures | Page policy, following movement, cancellation and guards implemented. Destination is rendered on completion; live two-page compositing remains partial. |
| 009 system navigation | Launcher-local controls and Android settings integration; unrestricted device-wide replacement unsupported for ordinary launchers. |
| 010 recents | Four identity-card styles, reopen/remove/clear; privileged screenshots unavailable. |
| 011 notifications | Existing real listener plus grouping/privacy; broad notification variants still require device checks. |
| 012 settings | Categories and offline keyword search implemented; keyword-to-control navigation is substring based. |
| 013 color | Interactive HSV/HEX/presets/recent colors implemented; native tap/drag coverage pending. |
| 014 keyboard | Optional IME implemented; initial rendering tested, key interaction coverage expanded in final test. No predictive dictionary. |
| 015 status | Real device/battery/process/display values; unavailable readings are not invented. |
| 016 profiles | Six persisted modes and temporary pressure reductions implemented; hardware response requires physical profiling. |
| 017 advanced controls | Rendering/cache/image/animation/refresh controls implemented. Individual shadow/gradient tiers and all live comparisons remain partial. |
| 018 optimization | Bounded caches, sampled images, event-driven work and cached drawing resources; long-duration battery/leak profiling remains manual. |
| 019 wallpaper | Safe custom photo engine preserved. Exact default ocean asset blocked: folder contains complete phone mockups, no standalone wallpaper. |
| 020 headers | Unwanted global header buttons removed. |
| 021 onboarding | Preserved first-launch state; tutorial updated for new navigation. |
| 022 state | Fresh entry versus Back/active edits separated; additive schema3 migration. |
| 023 updates | Actual repository discovery and package/signing gates implemented. Production in-place upgrade blocked by missing compatible signing key. |
| 024 default Home | Existing Android Home integration preserved; initial API35 flow tested. |
| 025 matrix | Android8–16 representative CI matrix configured; actual results below. OEM/physical coverage not claimed. |
| 026 profiling | Reset-counter comparisons configured; long battery/thermal and large-catalog stress remain unmeasured. |
| 027 acceptance | Automated covered flows plus explicit gaps in this matrix; not all acceptance scenarios fully verified. |
| 028 workflow | Existing source extended, meaningful reviewable commits; no rewrite. |
| 029 rules | No root, private keys, fake hardware/task previews, forced keyboard or install bypass. |
| 030 delivery | Source, debug APK, CI/evidence and this report; production release withheld. |

The specification is broader than a cosmetic patch. Partial/untested rows above
are not represented as fully completed. Production certification requires the
missing original assets/signing identity and further physical-device coverage.
