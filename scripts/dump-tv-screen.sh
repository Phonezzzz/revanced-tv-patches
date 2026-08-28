#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root"

adb="${ADB:-/home/ki/Android/Sdk/platform-tools/adb}"
label="${1:-screen}"
out="${DEBUG_OUT_DIR:-$repo_root/debug}"
ts="$(date +%Y%m%dT%H%M%S)"
prefix="${label}_${ts}"

mkdir -p "$out"

"$adb" shell uiautomator dump /sdcard/tv_ui.xml >/dev/null
"$adb" pull /sdcard/tv_ui.xml "$out/${prefix}_ui.xml" >/dev/null
"$adb" exec-out screencap -p > "$out/${prefix}.png"
"$adb" shell dumpsys window > "$out/${prefix}_window.txt"
"$adb" shell dumpsys media_session > "$out/${prefix}_media_session.txt"
"$adb" shell dumpsys notification --noredact > "$out/${prefix}_notification.txt"
"$adb" shell dumpsys activity top > "$out/${prefix}_activity_top.txt"
"$adb" logcat -d -t 600 > "$out/${prefix}_logcat.txt"

python3 - "$out/${prefix}_ui.xml" > "$out/${prefix}_summary.txt" <<'PY'
import sys
import xml.etree.ElementTree as ET

path = sys.argv[1]
root = ET.parse(path).getroot()

def attr(node, key):
    return node.attrib.get(key, '')

def show_node(node, indent=0):
    text = attr(node, 'text').strip()
    cd = attr(node, 'content-desc').strip()
    rid = attr(node, 'resource-id')
    cls = attr(node, 'class')
    bounds = attr(node, 'bounds')
    flags = []
    for name in ('clickable', 'focusable', 'enabled', 'focused', 'selected', 'scrollable', 'long-clickable'):
        if attr(node, name) == 'true':
            flags.append(name)
    label = text or cd
    print(f"{'  '*indent}{cls} rid={rid} label={label!r} flags={','.join(flags)} bounds={bounds}")

print('=== INTERESTING NODES ===')
for node in root.iter('node'):
    a = node.attrib
    text = a.get('text', '').strip()
    cd = a.get('content-desc', '').strip()
    interesting = (
        text or cd or
        a.get('clickable') == 'true' or
        a.get('focusable') == 'true' or
        a.get('focused') == 'true' or
        a.get('selected') == 'true'
    )
    if interesting:
        show_node(node)
PY

python3 - "$out/${prefix}_activity_top.txt" "$out/${prefix}_notification.txt" \
    "$out/${prefix}_window.txt" > "$out/${prefix}_metrics.txt" <<'PY'
import re
import sys

activity_path, notification_path, window_path = sys.argv[1:4]

print('=== PLAYER METRICS ===')
for pattern in ('player_view', 'SurfaceView', 'watch_player', 'youtube_controls_overlay'):
    with open(activity_path, errors='replace') as fh:
        for line in fh:
            if pattern in line:
                m = re.search(r'\b(\d+),(\d+)-(\d+),(\d+)', line)
                if m:
                    print(f"{pattern}: [{m.group(1)},{m.group(2)}][{m.group(3)},{m.group(4)}]")
                    break

print('=== DISPLAY ===')
with open(window_path, errors='replace') as fh:
    for line in fh:
        if 'DisplayFrames' in line or 'mCurrentRotation' in line:
            print(line.strip())

print('=== MEDIA NOTIFICATION ===')
inside = False
with open(notification_path, errors='replace') as fh:
    for line in fh:
        if 'pkg=app.revanced.android.youtube' in line:
            inside = True
        if inside:
            if re.search(r'category=transport|MediaStyle|PlaybackNotificationsGroup|mImportance=', line):
                print(line.strip())
            if line.strip().startswith('NotificationRecord') and 'app.revanced.android.youtube' not in line:
                break
PY

echo "Saved screen dump with prefix: $prefix"
echo "Output directory: $out"
