# ReVanced YouTube Android TV compatibility project

## Goal

Build a maintainable ReVanced patch set that adapts the standard Android
YouTube ReVanced client for practical use on Android TV / Google TV.

Do NOT create a one-off manually modified APK.

The result must be a reproducible ReVanced patch project that can be rebuilt
against supported YouTube APK versions.

## Verified current state

The standard mobile YouTube APK can already:

- be patched successfully with official ReVanced patches;
- install on the target Android TV;
- launch successfully;
- authenticate through microG;
- use the Google account normally;
- play YouTube video normally;
- work correctly with mouse/pointer input.

The current TV-specific defects are primarily interaction and launcher
compatibility.

## First implementation scope

### 1. Android TV launcher integration

The patched YouTube application must appear normally in the Android TV /
Google TV application launcher.

Investigate and implement the correct AndroidManifest/resource changes,
including where appropriate:

- LEANBACK_LAUNCHER;
- TV launcher activity/category;
- banner;
- icon/resources;
- television feature declarations.

Do not blindly copy manifest fragments. Verify the actual launcher activity
and package structure of the supported YouTube version.

### 2. D-pad navigation

Currently the TV remote D-pad mostly scrolls the mobile page rather than
moving selection/focus between controls.

Implement a TV compatibility layer for:

- DPAD_UP;
- DPAD_DOWN;
- DPAD_LEFT;
- DPAD_RIGHT;
- DPAD_CENTER;
- ENTER.

Requirements:

- directional keys move logical focus between interactive UI elements;
- CENTER/ENTER activates the focused element;
- existing BACK behaviour remains intact;
- mouse/touch behaviour must not be broken;
- video playback must not regress;
- the solution must work throughout the main YouTube navigation flow rather
  than only on a single hard-coded screen.

### 3. Visible focus

Mobile YouTube may not expose an adequate TV focus indicator.

Implement a clearly visible but non-invasive focus state where required.

Do not redesign the entire UI during the first stage.

## Engineering requirements

- Use the current ReVanced patches API and official project conventions.
- Inspect the current official ReVanced patches repository before
  implementing equivalent mechanisms.
- Prefer semantic fingerprints and stable hooks over hard-coded method names.
- Assume YouTube internals are obfuscated.
- Avoid version-specific constants unless unavoidable.
- Keep patches modular.
- Keep launcher compatibility separate from D-pad/focus compatibility.
- Do not modify official ReVanced source repositories under ../references.
- Do not copy or commit YouTube APK files.
- Do not commit generated/decompiled YouTube contents.
- Do not commit credentials or signing material.
- Do not remove or replace official patches.
- Preserve compatibility with the normal ReVanced patch pipeline.

## References

The setup script places current upstream repositories at:

../references/revanced-patches
../references/revanced-cli
../references/revanced-patcher

Use those as read-only references.

## Test input

Place the original YouTube APK in:

inputs/

Initial known-working target:

YouTube 20.40.45
universal
nodpi
single APK, not split/bundle.

Do not assume this version must remain permanent; design the patch so its
compatibility constraints are explicit.

## Required workflow

1. Inspect this repository and upstream references.
2. Verify the current ReVanced patch API.
3. Inspect the supplied YouTube APK using JADX/apktool/aapt as necessary.
4. Document relevant activities, manifest entries and input/focus behaviour.
5. Implement launcher support first.
6. Build and verify the patch bundle.
7. Implement D-pad/focus support.
8. Add tests wherever the ReVanced patch framework permits meaningful tests.
9. Produce a reproducible command-line build/apply workflow.
10. Document exactly how to generate the final patched APK for installation
    on Android TV.

Do not claim a TV behaviour is verified unless it has actually been tested
on the target device.
