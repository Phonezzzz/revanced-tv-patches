#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root"

export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-17-openjdk-amd64}"
export ANDROID_HOME="${ANDROID_HOME:-/home/ki/Android/Sdk}"
export PATH="$JAVA_HOME/bin:$PATH"

cli="${REVANCED_CLI:-$repo_root/../references/revanced-cli/build/libs/revanced-cli-6.0.0-all.jar}"
official_rvp="${REVANCED_PATCHES_RVP:-$repo_root/../references/revanced-patches/patches/build/libs/patches-6.1.0.rvp}"
input_apk="${INPUT_APK:-$repo_root/inputs/YouTube_20.40.45_original.apk}"
output_apk="${OUTPUT_APK:-$repo_root/outputs/youtube-revanced-tv.apk}"

for dependency in "$cli" "$official_rvp"; do
    if [[ ! -f "$dependency" ]]; then
        echo "Missing build dependency: $dependency" >&2
        echo "Build ../references/revanced-cli and ../references/revanced-patches first." >&2
        exit 1
    fi
done

echo "Building the TV patch bundle..."
./gradlew build

shopt -s nullglob
tv_rvp_candidates=(
    patches/build/libs/patches-*.rvp
)
shopt -u nullglob

tv_rvp=""
for candidate in "${tv_rvp_candidates[@]}"; do
    case "$candidate" in
        *-sources.rvp|*-javadoc.rvp) continue ;;
    esac
    tv_rvp="$candidate"
    break
done

if [[ -z "$tv_rvp" ]]; then
    echo "TV patch bundle was not produced under patches/build/libs/." >&2
    exit 1
fi

if [[ ! -f "$input_apk" ]]; then
    echo "Original YouTube APK not found: $input_apk" >&2
    echo "Download YouTube 20.40.45 (nodpi) (Android 9.0+) from APKMirror and place it there." >&2
    exit 1
fi

mkdir -p outputs build/cli-tmp

echo "Patching $input_apk with official ReVanced patches and TV patches in one pass..."
java -jar "$cli" patch \
    -p "$official_rvp" -b \
    -p "$tv_rvp" -b \
    -d "Announcements" \
    -o "$output_apk" \
    -t "$repo_root/build/cli-tmp" \
    "$input_apk"

echo "Verifying signature..."
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --verbose "$output_apk"

echo
echo "Final patched APK: $output_apk"
