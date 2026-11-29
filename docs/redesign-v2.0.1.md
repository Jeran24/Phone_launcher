# EaglePort OS v2.0.1_Pro engineering record

This update follows the local 59-page Redesign.pdf. It preserves the existing
native Java architecture, package `com.eagleport.launcher`, API26 minimum,
preference file and private wallpaper path. Version code is 20101; target/compile
SDK35 and Build Tools35 remain pinned. The user confirmed Phone_launcher as the
correct source repository; the PDF's phone4launcher name was outdated.

## Current acceptance status

Native build,11 unit tests and Android lint (zero errors,27 warnings) passed.
Full flows passed on APIs26/28/29/30/31/33/34/35 in the manual follow-up. API36
software-keyboard verification remains pending. This is a development update,
not full acceptance of every PDF requirement: the task matrix below records
remaining partial, untested and platform-limited work. A true1GB physical-device
test and a compatible production signing identity remain unavailable.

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

## Verified build and run46251807190 results

Runtime source `1d6b1bf382fb6ff45fca502e1fe94cfa42a4b59a`,
[Actions run46251807190](https://github.com/Jeran24/Phone_launcher/actions/runs/46251807190).
Build passed, all11 JVM tests passed, Android lint has zero errors and27 warnings.
The nine-version matrix completed as follows:

| Android / API | Requested AVD RAM MiB | Result |
| --- | ---: | --- |
| 8 /26 | 1024 | Pass; emulator raised RAM to1536MiB, not a true1GiB test |
| 9 /28 | 2048 | Pass |
| 10 /29 | 2048 | Pass |
| 11 /30 | 2048 | Pass |
| 12 /31 | 2048 | Pass |
| 13 /33 | 2048 | Pass |
| 14 /34 | 2048 | Test stopped at Library/keyboard page sequencing |
| 15 /35 | 2048 | Pass |
| 16 /36 | 2048 | Test stopped at Library/keyboard page sequencing |

API26 and35 each recorded17 passing assertions, including profile workload
measurement, actual keyboard typing, app launches, recents, timeout search
clearing, settings scroll, signed same-build reinstall and default Home.
The corrected test at `6f02819` keeps Library active during IME setup and refuses
to tap keyboard coordinates unless the IME has resized the app. It changes only
the smoke driver; application source remains identical to the verified build.

The user changed CI to manual-only in `c52759d`; this is preserved. Manual
dispatch with the connected token returned HTTP403, "Resource not accessible by
personal access token". The user is starting the final verification manually.
No automatic push/PR triggers were restored.

APK: `EaglePort-v2.0.1_Pro-debug.apk`,126,914 bytes, version2.0.1_Pro, code20101,
package `com.eagleport.launcher`, minSdk26, targetSdk35. SHA256:
`170d9f36ab416018816deec356effa9480ad7806bec5678e30cbaf815b058a14`.
This is debug-signed development output; it is not a production release.

[Actual native screenshots](screenshots/v2/README.md) and
[raw measurements/assertions](evidence/v2/summary.json) are included. The user
confirmed the separate ocean background is not in Image-to-consider; the existing
lightweight background and custom wallpaper picker are retained.

## Reset-counter profile workloads

The same scripted navigation workload is used for each selected profile on API26
and35. These are emulator snapshots, not peak memory or physical-device FPS.
A low frame count is expected when optional animation is disabled. Janky-frame
percentages have different denominators; they cannot be read as directly
comparable phone frame rates. System memory/thermal safety reductions can limit
effective quality while preserving the chosen profile.

| API | Selected profile | Process PSS MiB | Frames | Janky frames | Cold am-start TotalTime ms |
| --- | --- | ---: | ---: | --- | ---: |
| 26 | performance | 22.8 | 23 | 19 (82.61%) | 69770 |
| 26 | battery | 22.9 | 21 | 17 (80.95%) | 1071 |
| 26 | balanced | 27.9 | 243 | 243 (100.00%) | 1258 |
| 26 | quality | 39.0 | 247 | 246 (99.60%) | 1323 |
| 26 | custom | 28.8 | 248 | 248 (100.00%) | 1279 |
| 26 | auto | 23.4 | 21 | 16 (76.19%) | 1003 |
| 35 | performance | 51.5 | 33 | 20 (60.61%) | 1757 |
| 35 | battery | 51.0 | 33 | 18 (54.55%) | 1611 |
| 35 | balanced | 54.4 | 281 | 148 (52.67%) | 1736 |
| 35 | quality | 53.4 | 133 | 133 (100.00%) | 1944 |
| 35 | custom | 54.2 | 279 | 146 (52.33%) | 1806 |
| 35 | auto | 51.4 | 32 | 19 (59.38%) | 1923 |

The first API26 cold start took69,770ms; this outlier is retained rather than
removed to improve results. Later API26 starts took1003–1323ms. Automatic update
and weather requests now run separately from app discovery, but stock emulator
boot services and system contention still affect timing. A repeated foreground
am-start that reports0ms is a no-op, not a valid warm-start benchmark.

Maximum Performance used22.8MiB versus39.0MiB for Maximum Visual Quality in
the API26 workload, and rendered23 versus247 frames. API35 used51.5 versus53.4MiB
and rendered33 versus133 frames. This supports reduced optional rendering work,
not universal performance or battery guarantees. Substantial frame deadline
misses remain. Physical1GB phones, sustained battery/thermal behavior, peak RAM,
large-font/nine-app combinations and large catalogs still need controlled tests.

## Review and workspace

Source branch: `codex/v2.0.1-pro-redesign`. Meaningful commits separate layout,
gestures/settings, keyboard/color/previews, update validation, rendering work,
test fixes, CI controls and measured evidence. The latest `main` ancestry was
merged without overwriting its manual-only workflow setting.
[Review the comparison](https://github.com/Jeran24/Phone_launcher/compare/main...codex/v2.0.1-pro-redesign?expand=1).
No production release or new PR has been published. The shared main checkout
was left intact; the implementation/evidence worktree is `phone_launcher_v2_review`.

Manual CI now offers all API levels or a single API, and queues new manual runs
instead of cancelling an active verification. The API36 fixture explicitly asks
Android to show software input alongside emulator hardware input, waits for the
input view, and captures InputMethodManager state. Normal application behavior
still respects the user's Android keyboard selection/preferences.

## Manual verification follow-up

[Manual run46253143701](https://github.com/Jeran24/Phone_launcher/actions/runs/46253143701),
source `adc07f3`, passed build/unit/lint and the complete API26/28/29/30/31/33/34/35
flows. Application source is unchanged from `1d6b1bf`; subsequent commits change
tests, CI and documentation only. API36 reached the keyboard setup but software
input was not visible despite a focused field. The fixture now requests software
input alongside emulator hardware input and waits for the input view. The focused
API36 verification is pending the user-started manual run. This is not recorded
as a passed Android16 result.

The provided debug APK remains the exact checked build from run46251807190; its
checksum above is verified. [Signing/package inspection records](evidence/v2/distribution)
are retained. No private keystore is included. The latest manual run provides
additional compatibility coverage for identical application code.
