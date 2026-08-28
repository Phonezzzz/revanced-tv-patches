#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root"

export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-17-openjdk-amd64}"
export ANDROID_HOME="${ANDROID_HOME:-/home/ki/Android/Sdk}"
export PATH="$JAVA_HOME/bin:$PATH"

./gradlew build

echo
echo "Patch bundle: $repo_root/patches/build/libs/patches-1.0.4.rvp"
