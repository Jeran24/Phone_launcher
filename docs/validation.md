# Verification and visual comparison

Verification takes place on the feature branch. APK compilation, automated device
flows and visual fidelity are separate checks. Final run links and measurements
are recorded below after the Android smoke flow completes.

## Build

JDK 17, checked Gradle 8.9 wrapper, Android Gradle Plugin 8.7.3, compile/target SDK
35, Build Tools 35.0.0, min SDK 26. The workflow runs ten JVM tests, Android lint
and debug APK assembly, then boots a real API35 x86_64 emulator for UI evidence.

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

## Android evidence and remaining coverage

Pending final smoke results. OEM-specific Bluetooth/hotspot/security panels,
physical-device thermals, extended battery consumption, hundreds of installed
apps, media-player compatibility, manual photo-picker variants, TalkBack, large
system fonts and API26 runtime still require device coverage before a production
release. Lint checks API26 compatibility; it is not an API26 runtime test.
