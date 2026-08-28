# Android TV compatibility patches

This patch set adapts the standard mobile YouTube ReVanced client for Android TV /
Google TV. It is a normal ReVanced patches project: the output is a `.rvp` patch
bundle that is applied with the ReVanced CLI on top of an original YouTube APK
(`com.google.android.youtube`), in the same way as any other ReVanced patch.

The patches are deliberately modular:

1. `Android TV launcher integration` (`app.revanced.patches.tv.launcher`)
2. `Android TV D-pad navigation` (`app.revanced.patches.tv.dpad`)

## Verified input

- YouTube `20.40.45`
- universal, `nodpi`, single APK (not a split bundle)

The compatibility constraint is explicit in each patch via `compatibleWith(...)`.
Additional YouTube versions can be added to that list as they are tested; the
patches themselves do not hard-code YouTube internals beyond the stable launcher
activity name and the stable `Activity.dispatchKeyEvent(KeyEvent)` lifecycle
signature.

## Reverse-engineered facts

These were taken from `inputs/20.40.45_revanced_patched.apk` and are the basis for
the patch design.

### Launcher structure

- Application package after the official ReVanced patches: `app.revanced.android.youtube`
  (original package: `com.google.android.youtube`).
- Main activity: `com.google.android.apps.youtube.app.watchwhile.MainActivity`.
- The stock launcher alias is
  `com.google.android.youtube.app.honeycomb.Shell$HomeActivity` and carries
  `MAIN` + `LAUNCHER` (plus a few `open.search` / `open.subscriptions` /
  `open.shorts` intent filters and the app-shortcuts metadata).

Android TV's leanback launcher does not show `LAUNCHER`-only apps. The launcher
patch therefore adds a dedicated `LEANBACK_LAUNCHER` alias without touching the
mobile alias.

### Key dispatch

`MainActivity.dispatchKeyEvent(android.view.KeyEvent): boolean` is a normal,
non-obfuscated Activity lifecycle method. Its first real instruction obtains a
`pei` helper and then calls YouTube's own key handler, which is what turns remote
D-pad input into page scrolling on TV. The D-pad patch injects its call before that
first instruction and returns early when it consumed the event.

## Patch 1: launcher integration

Source: `patches/src/main/kotlin/app/revanced/patches/tv/launcher/TvLauncherPatch.kt`

It performs three manifest changes and adds one resource:

- declares `android.software.leanback` as `required=false`;
- declares `android.hardware.touchscreen` as `required=false`;
- adds an activity alias
  `com.google.android.youtube.app.honeycomb.Shell$TvLauncherActivity` that targets
  `MainActivity`, is exported, and has:
  - `android:icon="@mipmap/ic_launcher"`,
  - `android:label="@string/application_name"`,
  - `android:banner="@drawable/revanced_tv_banner"`,
  - an intent filter with `MAIN` + `LEANBACK_LAUNCHER`;
- bundles a 320x180 banner at `res/drawable-nodpi/revanced_tv_banner.png`.

The alias uses an absolute component name (not a `.relative` name), so it remains
stable when the official `Change package name` patch renames the application package.

## Patch 2: D-pad navigation and visible focus

Source: `patches/src/main/kotlin/app/revanced/patches/tv/dpad/DpadFocusPatch.kt`

Runtime logic (merged into the app as a ReVanced extension):

- `extensions/extension/src/main/java/app/revanced/extension/tv/TvKeyHandler.java`
- `extensions/extension/src/main/java/app/revanced/extension/tv/FocusIndicatorOverlay.java`

The bytecode patch matches `MainActivity.dispatchKeyEvent(KeyEvent)` by its
semantic contract (defining class, method name, return type, parameter list) and
injects:

```smali
invoke-static {p0, p1}, Lapp/revanced/extension/tv/TvKeyHandler;->handleKeyEvent(Landroid/app/Activity;Landroid/view/KeyEvent;)Z
move-result v6
if-eqz v6, :tv_key_handler_not_consumed
return v6
:tv_key_handler_not_consumed
```

`TvKeyHandler.handleKeyEvent` then:

- consumes every `DPAD_UP/DOWN/LEFT/RIGHT` and `DPAD_CENTER/ENTER/NUMPAD_ENTER`
  event so YouTube never turns it into page scrolling;
- on directional `ACTION_DOWN`, builds a set of confirmed actionable views from
  the current window (clickable/long-clickable controls plus native player
  controls), then selects the next target with a bounded geometric search; raw
  focusable containers such as `RecyclerView`, `PivotBar` and Litho mount hosts
  are not treated as targets;
- on `CENTER/ENTER`, activates the focused view via `performClick()` with a
  native accessibility action and a synthetic-tap fallback; when the full-screen
  player controls are hidden, `CENTER/ENTER` toggles the native YouTube controls
  instead of synthesizing a tap on an empty container;
- returns `false` for every other key, so BACK, volume and media keys keep their
  original behaviour;
- draws a translucent, non-interactive highlight around the focused view
  (`FocusIndicatorOverlay`) without consuming touches or key events.

Mouse and touch behaviour is untouched: the extension never consumes touch events
and the overlay is `focusable=false`, `clickable=false` and invisible to
accessibility services.

## Runtime diagnostics

`scripts/dump-tv-screen.sh` captures the current TV screen state for debugging:

- screenshot;
- UIAutomator/accessibility hierarchy;
- current focused/clickable/focusable nodes with bounds;
- current window/activity;
- display size, density and insets;
- `dumpsys media_session`;
- recent logcat.

Run it while YouTube is on the relevant screen:

```bash
./scripts/dump-tv-screen.sh home
```

Output is written under `debug/` and is gitignored.

## Build

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME=/home/ki/Android/Sdk

./gradlew build
```

The patch bundle is produced at:

```text
patches/build/libs/patches-1.0.4.rvp
```

The extension is built automatically and synced into the bundle as
`extensions/extension.rve`.

## End-to-end build

The project is aligned with the current ReVanced tooling generation:

- `revanced-patcher = 22.0.0` (`gradle/libs.versions.toml`)
- ReVanced CLI `6.0.0` (`../references/revanced-cli/build/libs/revanced-cli-6.0.0-all.jar`)
- official ReVanced patches `6.1.0`
  (`../references/revanced-patches/patches/build/libs/patches-6.1.0.rvp`)

The reproducible entry point builds the TV patch bundle and applies the official
YouTube patches together with the TV patches in one CLI invocation:

```bash
./scripts/build-tv-apk.sh
```

Required input:

```text
inputs/YouTube_20.40.45_original.apk
```

This is the **original, unmodified** universal/nodpi YouTube `20.40.45` APK
(`com.google.android.youtube`, versionCode `1557278144`). It is not committed.
Download it from APKMirror (the `nodpi` variant, not the bundle) and place it
under `inputs/`. The script can also be pointed at another path with `INPUT_APK`.

The script runs `./gradlew build`, then applies both RVPs in a single `patch`
call:

```bash
java -jar revanced-cli-6.0.0-all.jar patch \
  -p revanced-patches-6.1.0.rvp -b \
  -p patches-1.0.4.rvp -b \
  -o outputs/youtube-revanced-tv.apk \
  -t build/cli-tmp \
  inputs/YouTube_20.40.45_original.apk
```

The output is:

```text
outputs/youtube-revanced-tv.apk
```

The CLI applies the official patches and the TV patches together; the APK is not
patched twice. GmsCore support and package renaming to
`app.revanced.android.youtube` are produced by the official default patch set.

## Apply (manual)

Apply the bundle together with the official ReVanced YouTube patches:

```bash
java -jar revanced-cli-6.0.0-all.jar patch \
  -p patches/build/libs/patches-1.0.4.rvp -b \
  -p revanced-patches-6.1.0.rvp -b \
  -d "Announcements" \
  -o outputs/youtube-revanced-tv.apk \
  inputs/YouTube_20.40.45_original.apk
```

## Verification performed

- `./gradlew build` passes, including the binary-compatibility API check.
- `./gradlew :patches:test` passes:
  - `TvLauncherPatchTest` verifies the manifest transformation and idempotency.
  - `PatchApplicationIntegrationTest` applies the D-pad bytecode patch to the
    supplied APK through the patcher library. Full resource recompilation is
    exercised by the production CLI pipeline.
- The end-to-end CLI run succeeds on the original YouTube `20.40.45` APK and
  produces a signed final APK.
- `aapt dump badging` confirms package `app.revanced.android.youtube`, version
  `20.40.45`, `minSdk 28`.
- `aapt dump xmltree` confirms the `LEANBACK_LAUNCHER` alias, the
  `revanced_tv_banner` drawable reference and both `uses-feature` declarations.
- `baksmali` confirms the injected `TvKeyHandler` call at the top of
  `MainActivity.dispatchKeyEvent` and that `TvKeyHandler` and
  `FocusIndicatorOverlay` extension classes are merged.
- `aapt dump resources` confirms the official ReVanced patch resources are
  present, and the manifest contains GmsCore support metadata
  (`app.revanced.MICROG_PACKAGE_NAME`, spoofed package name/signature).
- `apksigner verify` confirms the final APK is signed (APK Signature Scheme v3).
- A runtime `dumpsys notification` check showed YouTube already publishes a
  `MediaStyle`/`CATEGORY_TRANSPORT` notification with Play/Pause/Stop actions.
  `MediaSessionChannelAdjuster` attempts to raise that existing notification
  channel from `IMPORTANCE_LOW` to `IMPORTANCE_DEFAULT` so Android TV system UI
  can surface the media control card. Runtime check shows the channel is tied to
  a foreground service and cannot be deleted/recreated by the app
  (`SecurityException: Not allowed to delete channel 7 with a foreground service`),
  so this remains an open adaptation point rather than a verified fix.

What has **not** been verified: real device behaviour. D-pad feel, focus ordering,
playback regression and launcher appearance must be tested on an actual Android TV /
Google TV device before claiming them as working.

## Player scaling audit

Measured on the target TV in full-screen playback:

- physical display: `3840x2160`;
- Android override size: `1920x1080`;
- density: `320`;
- `watch_player`, `player_view`, and `SurfaceView` bounds: `[0,0][1920,1080]`.

The View/layout hierarchy does not show an oversized player container. The
reported visual oversize is therefore not caused by an obvious layout bound
overflow; it remains to be measured against the rendered video frame (e.g.
screenshot letterbox/crop analysis) before changing any layout or resources.
