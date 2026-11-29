# EaglePort OS v2.0.1 Pro engineering and acceptance record

This update follows the local 59-page Redesign.pdf and the eight reference images.
The existing native Java / Android Views application is retained. Package
`com.eagleport.launcher`, `eagleport_settings`, shortcut keys and
`wallpaper-v1.webp` stay stable. Version code is 20101. The user-selected package
version name is `2.0.1`; Pro is the edition label. Minimum API is 26; compile and
target API are 35. No WebView or additional runtime library is required.

## Delivered behavior

- Home contains one measured grid of up to nine real apps and a separate four-app
  dock. Optional clock, battery and weather widgets yield space on compact or
  large-font screens. Labels and icons fit measured cells. Extra shortcuts from
  older configurations are archived rather than discarded. Home has no header,
  logo, search, paging or scrolling. Shortcut editing supports arrangement.
- Library contains search and installed apps in a recycled grid. Package changes
  refresh the adapter in place and retain the focused search field. Search clears
  after ten seconds of inactivity and when leaving. Rounded-square icon
  containers preserve app artwork. Honeycomb uses half-column staggering and
  the sqrt(3)/2 row pitch.
- Home gestures open Status to the left, Notifications to the right, Library
  upwards, and Control Center downwards from the top. Right returns from Status,
  Settings, Notifications and Library. Bottom zones provide Back/Home/launcher
  history. Navigation guards preserve sliders, text input, long presses and
  carousels. Bottom controls reserve Android's system and mandatory gesture insets,
  including space beyond a visible navigation bar. Both real pages follow the finger during supported transitions;
  cancellation and interrupted multitouch restore the source page. Complete pages
  are assembled before attachment, stale window callbacks cannot alter a new page,
  and animation callbacks remain tied to their source page.
- Settings have categories, offline keyword search, retained Back context and
  scroll position, and in-place edits. Home, Library, Control Center and Recent
  Apps previews use the actual native page renderers; the navigation preview
  uses the real navigation controls. Slider previews retain their touch stream.
- Color selection includes saturation/value, hue, HEX, presets, recent colors,
  live feedback, Apply/Cancel/Reset and scrolling on smaller displays.
- The optional offline keyboard supports English, numbers/symbols, shift/caps,
  space, Unicode-aware deletion, Enter and the Android input-method picker.
  Height, key text size, vibration, optional sound, theme and accent are
  adjustable. System navigation and IME caption areas are reserved below the keys;
  Android retains control of fitting the window, and deferred layout updates
  apply any remaining navigation padding after the layout pass.
  Clock and battery broadcasts preserve active input focus. It uses no predictive
  dictionary, network requests or input logs.
- Status displays actual device RAM, launcher PSS, battery, charging, storage,
  display and API information. Control Center uses supported Android settings
  panels, media volume, launcher-window brightness and available media sessions.
  Notification mirroring uses Android's approved local listener, grouping and
  privacy settings. Media listeners stop on navigation/pause.
- Four Recent Apps appearances reopen real launch history and allow individual
  removal/clearing. Cards show app identity; ordinary launchers cannot capture
  arbitrary task screenshots or kill other apps.
- Six profiles preserve chosen settings while memory pressure, power saving and
  supported thermal state can reduce the effective profile. Memory-pressure
  reductions have a two-minute recovery delay. Bounded icon caches, sampled
  wallpapers, event-driven refresh and cached drawing resources reduce work.
- Rendering limits control glass quality, gradients, shadows, reflections, border
  glow, supported blur, icon effects, global animations, separate app-opening and
  gesture transition detail, wallpaper resolution, history
  size and optional work. Flat rendering avoids layered shaders. Wallpaper
  shaders, paths and photo bounds are prepared when dimensions change.
- Optional weather uses user-entered coordinates and cached Open-Meteo readings;
  no location permission is requested. Settings export/restore uses Android's
  document picker, validates types and sizes, and migrates old profile/shortcut
  settings. Photo files are not embedded in JSON backups.

## Build and Android checks

[Android build and checks](https://github.com/Jeran24/Phone_launcher/actions/runs/46293351194), source `feba7ed76a9d2d3c84c99ee093bc8aafe4136aee`.
APK assembly and all 12 JVM tests passed. Android lint reports zero errors
and 28 advisories. The advisory record includes drawing allocations,
accessibility, text/localization, resource and platform configuration findings.
All nine emulator jobs passed in this run.

| Android / API | Requested AVD RAM MiB | Result |
| --- | ---: | --- |
| 8 / 26 | 1024 | Pass, 19 UI assertions |
| 9 / 28 | 2048 | Pass, 18 UI assertions |
| 10 / 29 | 2048 | Pass, 18 UI assertions |
| 11 / 30 | 2048 | Pass, 18 UI assertions |
| 12 / 31 | 2048 | Pass, 18 UI assertions |
| 13 / 33 | 2048 | Pass, 18 UI assertions |
| 14 / 34 | 2048 | Pass, 18 UI assertions |
| 15 / 35 | 2048 | Pass, 27 UI assertions |
| 16 / 36 | 2048 | Pass, 18 UI assertions |

Covered flows include real app launch/history, page and bottom navigation, six
persisted profiles, Library search timeout, native keyboard typing, measured bottom-row bounds, input focus
during a battery update, settings slider position, restart, same-build signed
reinstall, default Home selection, four display configurations and fatal launcher
error checks. API 26 and 35 also record equal profile workloads. API 35 additionally
checks all four native page previews, color drag/cancel/preset/apply/recent/reset,
rendering selectors and nine Home apps at 100%, 160% and 200% font scale on a
320x568 display. No Home scrolling or dock overlap was observed in these checks.

The driver dismisses Android 16's full-screen tutorial through its actual SystemUI
button and bounds ADB waits. The native keyboard reserves system navigation and
IME caption space; its keys remain above the system controls.

CI runs automatically for code pushes and pull requests. Documentation-only
changes skip it. Manual dispatch can select all nine API levels or one. Different revisions run independently; repeat runs for the same branch and
revision queue without cancelling active verification. The test driver refuses to change a physical phone.

The smoke driver uses actual app-cell bounds, selects EaglePort as the emulator's
Home app, and checks Android Home intents. Fatal launcher errors fail the test;
separate operating-system failures are retained in logs. Earlier runs exposed
SystemUI crashes, virtual-device disconnections and coordinate assumptions.
CI now lets Android select a compatible software graphics backend and disables
Vulkan for its GLES tests, following [Android's emulator guidance](https://developer.android.com/studio/run/emulator-acceleration).

Browser preview checks used Playwright Core and installed Chrome because the
Browser plugin/skill was unavailable. At 320x568, 480x960, 720x1280 and 1365x1000,
nine sample apps, 20px labels and 140% scale fit without dock overlap. Honeycomb
pitch, filtering and fresh-entry clearing passed with zero page errors. These
checks do not simulate native IME, installer, notification or hardware features.

## Measured memory and rendering

| API | Selected profile | PSS MiB | Frames | Janky frames | Reported am-start TotalTime ms |
| --- | --- | ---: | ---: | --- | ---: |
| 26 | performance | 23.7 | 21 | 10 (47.62%) | 606 |
| 26 | battery | 24.3 | 21 | 11 (52.38%) | 585 |
| 26 | balanced | 30.7 | 151 | 141 (93.38%) | 963 |
| 26 | quality | 30.9 | 147 | 136 (92.52%) | 794 |
| 26 | custom | 31.0 | 154 | 146 (94.81%) | 731 |
| 26 | auto | 24.0 | 21 | 11 (52.38%) | 987 |
| 35 | performance | 49.2 | 32 | 29 (90.62%) | 0 |
| 35 | battery | 49.3 | 31 | 31 (100.00%) | 0 |
| 35 | balanced | 53.8 | 123 | 121 (98.37%) | 0 |
| 35 | quality | 55.5 | 115 | 111 (96.52%) | 0 |
| 35 | custom | 55.6 | 110 | 107 (97.27%) | 0 |
| 35 | auto | 49.1 | 32 | 32 (100.00%) | 0 |

Frame, memory, startup and CPU records accompany the summary JSON. Text dumps
have trailing whitespace removed; original artifacts remain in the linked run. CPU dumps
use Android's own averaging window and are not normalized CPU benchmarks.
Substantial frame deadline misses remain in the software-rendered emulator;
these numbers do not certify physical-phone smoothness.

These are snapshots of equivalent scripted emulator navigation workloads, with
frame counters reset per profile. They are not peak memory, phone FPS or battery
benchmarks. Disabled animation changes frame-count denominators. A foreground
`am start` returning zero milliseconds is a no-op. Android can restart its default
Home app immediately after force-stop; such zero values measure neither cold nor
warm startup. Commands labeled COLD/WARM in the raw records are attempted
workloads, not proof of process lifecycle state.
No outliers are discarded to improve the result. Physical battery, thermal,
large-catalog and long-duration leak testing remain unmeasured.

## Update distribution and signing

The official distribution is the repository file
[`Android-releases/EaglePortOs.apk`](https://github.com/Jeran24/Releases/tree/main/Android-releases),
not GitHub Releases/latest, which returned 404. The inspected published APK is
93,102 bytes, version 1.1/code 11, package `com.eagleport.launcher`, minimum API 26,
target API 35. Its signing-certificate SHA-256 is
`48c9ae99588a5f3951cf8132ddb20e4af8d88dbb3bbf13d3abb7cbeaef86030c`.

The checker discovers that file, rate-limits automatic requests, requires HTTPS,
limits download size, validates the Git blob digest, inspects package/minimum
API/version/signers, and gives Android's installer read-only access to one
verified file. Android verifies the APK signature and asks for installation
approval. JobScheduler checks respect connectivity and battery constraints.

CI debug keys differ from the published certificate and can change between runs.
The compatible original private signing key was not supplied. Production
in-place upgrade therefore remains blocked; changing the version cannot repair a
signer mismatch. No key, password or production release was published. Same-build
signed reinstalls test preference retention, not migration from an incompatible
published APK. Configure the ignored `signing.properties` locally when the owner
has the compatible key.

## PDF requirement coverage

Implemented means source behavior exists; it does not imply every device and
manual scenario has been certified. Native runtime coverage is identified above.

| PDF task | Implementation and remaining coverage |
| --- | --- |
| 001 references | All eight images inspected. No standalone ocean wallpaper or separate defect/color-picker attachment supplied. |
| 002 compatibility | Central API/RAM/CPU/power/thermal capability checks; representative API matrix. Physical manufacturers remain untested. |
| 003 Home | Nine-app measured layout, dock and widget prioritization; compact/large-font checks included. |
| 004 Library | Minimal recycled grid, filtering, inactivity and exit reset. |
| 005 previews | Real native Home/Library/Control/Recents and navigation previews; in-place slider context. |
| 006 honeycomb | Half-column staggering and geometric row pitch; very large catalogs require stress testing. |
| 007 Control | Supported shortcuts, audio, window brightness and media. OEM/player variants require manual checks. |
| 008 gestures | Page policy, two-page compositing, cancellation and input guards. Device gesture conflicts need physical coverage. |
| 009 navigation | Launcher-local controls and Android settings integration. Device-wide privileged replacement is unavailable. |
| 010 recents | Four identity-card styles and actual launch history, reopen/remove/clear. Privileged screenshots unavailable. |
| 011 notifications | Real local listener plus grouping/privacy; broader message variants require device checks. |
| 012 settings | Categories, offline keyword search and targeted controls; no online search dependency. |
| 013 color | HSV/HEX/presets/recent colors, apply/cancel/reset and scrollable dialog. |
| 014 keyboard | Optional native IME with adjustable appearance/feedback; no predictive dictionary. |
| 015 status | Actual device/battery/process/display values; unavailable readings stay unavailable. |
| 016 profiles | Six profiles, bounded resources and temporary safety reductions; physical response needs profiling. |
| 017 advanced controls | Glass/gradient/shadow/blur/effects/cache/image/global animation, gesture detail, app opening, recents, refresh and history controls. Additional visual-tier combinations need manual coverage. |
| 018 optimization | Bounded caches, sampled images, cached shaders/paths and listener cleanup; sustained profiling remains manual. |
| 019 wallpaper | Custom photo engine retained. Exact ocean default is blocked by the missing standalone asset. |
| 020 headers | Unwanted Home and Library headers removed. |
| 021 onboarding | First-launch persistence and navigation tutorial retained and updated. |
| 022 state | Fresh entry, Back and active edits separated; additive settings migration. |
| 023 updates | Actual repository distribution and identity gates; compatible production upgrade blocked by missing signing key. |
| 024 default Home | Android Home selection and Home intents exercised in emulator. |
| 025 matrix | Representative Android 8–16 CI; no physical/OEM certification claim. |
| 026 profiling | Equal reset-counter workloads; sustained battery/thermal and catalog stress remain unmeasured. |
| 027 acceptance | Automated flows and gaps stated here; full PDF acceptance remains broader than automated coverage. |
| 028 workflow | Existing architecture extended; new commits use plain English sentences. Earlier history is preserved. |
| 029 rules | No root, fake hardware, fake task screenshots, forced keyboard or installer bypass. |
| 030 delivery | Pushed source, development APK, actual screenshots and verification records. No production publication. |

## Delivery and workspace

Development APK: `EaglePort-v2.0.1_Pro-debug.apk`, 137,174
bytes, package version 2.0.1, code 20101, minimum API 26, target API 35.
SHA-256: `3cb5858a61fcacbf232325342f3fd5c8e09b13b4a9ddbf5dd688d886db2cf8b3`.
It is also available as the `EaglePort-v2.0.1-Pro-debug` artifact in the linked run.
This is a debug-signed development build.

Source branch: [`codex/v2.0.1-pro-redesign`](https://github.com/Jeran24/Phone_launcher/tree/codex/v2.0.1-pro-redesign).
[Review the comparison](https://github.com/Jeran24/Phone_launcher/compare/main...codex/v2.0.1-pro-redesign?expand=1).
[Actual screenshots](screenshots/v2/README.md) and
[raw measurements/assertions](evidence/v2/summary.json) accompany this record.
The shared main checkout was preserved; the review worktree is
`phone_launcher_v2_review`. The latest main ancestry was merged without a force
push. User-provided PDFs/reference images and private configuration remain local.

The user confirmed that Image-to-consider does not contain the standalone ocean
wallpaper. The lightweight vector background and custom picker remain. A true
1 GB phone test is still required: the API 26 emulator requests 1024 MiB but raises
its allocation to 1536 MiB. A passing emulator run cannot certify a physical
1 GB device. The missing signing identity and asset remain material delivery
limits, separately from completed source work.
