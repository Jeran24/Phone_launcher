# Historical v1.1 verification and visual comparison

The current v2.0.1 Pro results are in [the redesign acceptance record](redesign-v2.0.1.md).
This document preserves the earlier v1.1 evidence.

Verification is recorded against the feature branch. Compilation, automated
device flows, visual comparison and performance measurements are separate checks.

## Build

JDK 17, checked Gradle 8.9 wrapper, Android Gradle Plugin 8.7.3, compile/target SDK
35, Build Tools 35.0.0, min SDK 26. The workflow runs ten JVM tests, Android lint
and debug APK assembly, then boots API35 x86_64 and API26 x86 Android
emulators for UI evidence.

## Browser preview

Local URL `http://127.0.0.1:4173/`. Built-in IAB timed out before navigation;
Playwright Core with installed Google Chrome was used. No test dependencies were
added to the app. Viewports: 480x960, 720x1280, 1080x2400, 320x568, plus desktop
1365x1000. Screenshots disable capture-time CSS animations to inspect settled UI.

| Check | Result |
| --- | --- |
| Page title and meaningful first screen | Pass |
| Framework overlays | None; plain native HTML/CSS/JS preview |
| Relevant console/page errors | None in final local run |
| App search, recent cards and individual history removal | Pass |
| App context menu adds a Home shortcut | Pass |
| Photo upload, zero opacity and photo/shortcut persistence | Pass |
| Settings slider leaves scroll position unchanged | Pass |
| Theme/light changes keep the settings page | Pass |
| Preferences survive reload | Pass |
| Six gesture routes with synthetic pointer events | Pass |
| Horizontal overflow at four requested/small viewports | None |

Real pointer movement on this loaded development machine exceeded the gesture
maximum duration; deterministic pointer events were used to verify the browser
routing. The Android smoke driver uses real `adb input swipe` actions.

## Visual comparison ledger

Supplied `Image-to-consider` images are the reference. They remain excluded from
Git by the user's existing ignore rules. No reference screenshot is used as UI.

| Reference point | Implemented treatment / intentional difference |
| --- | --- |
| Approved cyan/white eagle | Exact extracted eagle asset; replaces old generic vector/wolf |
| Ocean blue, translucent glass, cyan rim | Theme gradient, layered native glass highlights, rounded panels |
| Home identity text and footer | Removed per guide; logo visibility configurable; credits only at settings bottom |
| Glass search, time/date and battery | Real native controls/device readings; no fabricated weather widget |
| App artwork and spacing | Real installed Android icons; responsive columns/sizes; prototype retains sample artwork |
| Control Center tiles, sliders and upward arrow | Native vectors, Android settings panels, real supported audio/window controls |
| Notifications | Permission explanation and real active cards; approved mock notifications are not fabricated |
| Recent stack/carousel | App identity carousel and depth; no fabricated task screenshot previews |
| Phone status ring and metrics | Battery/RAM/storage/system values only; unavailable capacity/cycles/runtime omitted |
| Welcome illustrations | Six native phone/arrow diagrams; both developers' names |
| Wallpaper | Built-in flowing blue gradient; user photo picker, opacity, tint and crop; scenic ocean photo is an example, not a locked background |
| System navigation | Launcher indicator is enlarged and unboxed; Android's transient system bars remain accessible |

The design direction is implemented, with the Android capability differences
above. This is not a claim of pixel-identical photographic reference reproduction.

## Build evidence

Source commit `b48fcb3840f3a2debcfe8454f11716b98ade9ecb`,
[Actions run 46179584996](https://github.com/Jeran24/Phone_launcher/actions/runs/46179584996).
Build passed: ten JVM tests, zero failures/errors/skips; debug APK compiled.
Android lint passed with **zero errors and 15 warnings**.

| Lint advisory | Count |
| --- | ---: |
| Platform ExifInterface | 1 |
| SDK35 is older than latest target | 1 |
| Data extraction rules | 1 |
| Drawing allocations | 6 |
| Unused original eagle resource | 1 |
| Programmatic view constructors | 2 |
| Text localization | 3 |

SDK35 is the requested target. Platform EXIF keeps the native-only architecture;
broader photo-format testing remains manual. Drawing allocations are in static
instructional illustrations/battery artwork. Preallocation, localization and
further accessibility coverage remain useful follow-up work.

APK SHA-256:
`ea9731c38f6e750eceaf713cff94b5860b6801bce010a5223b033935680cc0cd`.
This is a development/debug APK. Production releases require the owner's stable
private signing key. Same-build signed reinstallation is tested; different CI
runs can use different debug certificates.

## Android device verification

Both emulator jobs passed against the same compiled APK.

| Job | Result | Recorded assertions |
| --- | --- | ---: |
| Android 8.0 / API26 / x86 | Pass | 30 |
| Android 15 / API35 / x86_64 | Pass | 37 |

Both jobs exercised first-install welcome steps, all six real swipe routes, Back
history, real installed-app launch and saved history, library filtering with the
Android keyboard, nonempty recent cards, icon-size persistence, settings scroll
preservation, process restart, signed same-build reinstall, default Home
assignment, reopened tutorial, lock preview and Recovery. Neither logged a fatal
Android runtime exception. The API35 job additionally exercised Android consent
for notification access, real live notification dismissal, the Android photo
picker, saved wallpaper/zero opacity, theme/light changes, all four profiles and
optional widget-free Lite Mode.

The API26 compositor returned physical-sized screenshots with compatibility
letterboxing after logical display overrides. UIAutomator also returned empty
bottom-zone bounds. The driver falls back to logical display input coordinates;
resulting-page assertions confirm the actual gestures worked. The legacy IME
guard requires a focused text field and a reduced visible-frame height.

[Actual screenshot gallery](screenshots/README.md),
[assertions and measurement summary](evidence/summary.json).
All original runtime captures and logs are also available in the Actions
artifacts. Screenshot review confirmed the final rounded wallpaper preview,
readable light appearance, real notification/app content, and keyboard insets.
At enlarged icon sizes, Home scrolls to expose remaining rows; a partially visible
row at the scroll boundary is not a fixed truncated grid. Initial Home captures
show the default icon size. Measurement captures retain the larger size selected
during the settings test.

## Performance measurements

API26/API35 emulators, Pixel 2 AVD profile, Balanced Mode. Raw `dumpsys meminfo`
and `dumpsys gfxinfo` files are retained in [evidence](evidence/summary.json).
Repository text copies remove trailing whitespace only; the original byte-for-byte
dumps remain in Actions artifacts. Frame counters are cumulative through scripted page changes, keyboard use,
settings scrolling and resolution changes; they were not reset per resolution.
These are **not steady-state FPS benchmarks**.

| API | Logical resolution | Process PSS (MiB) | Frames accumulated | Janky frames accumulated |
| --- | --- | ---: | ---: | --- |
| 26 | 480x960 | 30.0 | 313 | 313 (100.00%) |
| 26 | 720x1280 | 36.6 | 327 | 327 (100.00%) |
| 26 | 1080x2400 | 54.2 | 336 | 336 (100.00%) |
| 35 | 480x960 | 53.3 | 308 | 202 (65.58%) |
| 35 | 720x1280 | 105.4 | 326 | 219 (67.18%) |
| 35 | 1080x2400 | 126.9 | 335 | 228 (68.06%) |

Both emulators recorded substantial frame deadline misses, especially the API26
renderer. Physical-device smoothness is **not established**. These percentages
cannot be converted into a claimed phone frame rate or compared as identical
workloads across OS versions. Follow-up profiling should reset frame counters,
use controlled idle/scroll/transition workloads and compare Lite/Balanced/Rich
on physical low-memory and mainstream devices. No RAM/FPS or battery-lifetime
guarantee is made. Lite reduces effects/cache/wallpaper resolution; its measured
performance benefit has not been established by a controlled comparison.

## Coverage limits

- No physical-phone certification or steady-state FPS, RAM or battery guarantee.
- OEM Bluetooth/hotspot/security settings, media-player compatibility and diverse
  notification PendingIntents still need physical-device checks.
- Hundreds of installed apps, prolonged use/thermal behavior, TalkBack, large
  system fonts and additional photo/EXIF formats need broader coverage.
- Native photo/theme/profile customization and real notification dismissal are
  automated on API35. The API26 matrix covers the core launcher flow, not every
  optional customization or OEM picker variant.
- Network update installation and migration from an older production-signed APK
  cannot be established without the owner's published compatible release/key.
- Real Android permissions and capabilities apply: brightness is window-only,
  connectivity uses supported settings panels, recents are launch history, and
  the lock face is a preview backed by Android security settings.

The official latest-release endpoint returned HTTP404 during verification.
The checker handles this as no published release metadata, keeps the official
release link available and never attempts an unapproved installation.

## GitHub delivery

Source push succeeded. PR creation returned `403 Resource not accessible by
integration` through the connector and `403 Resource not accessible by personal
access token` through the existing Git credential. The repository has no known
fork-parent collaborator/fix target. [Prepared same-repository comparison](https://github.com/Jeran24/Phone_launcher/compare/main...codex/eagleport-v1.1-final-ui?expand=1).
No production signing material was committed or release published.
