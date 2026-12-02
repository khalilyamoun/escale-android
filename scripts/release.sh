#!/usr/bin/env bash
# Release Escale in one command: bump the version, test, build, tag, push and publish a GitHub release.
# F-Droid builds every new v* tag on its own (UpdateCheckMode: Tags), so nothing else is needed after the
# app is listed there.
#
#   scripts/release.sh 1.0.1      # next version; write fastlane/.../changelogs/<next code>.txt first
#   scripts/release.sh 1.0.0      # the version already in app/build.gradle.kts: release it as it is
set -euo pipefail

version=${1:?usage: scripts/release.sh <version>}
cd "$(dirname "$0")/.."
gradle_file=app/build.gradle.kts
current_code=$(sed -n 's/^ *versionCode = \([0-9]*\)$/\1/p' "$gradle_file")
current_name=$(sed -n 's/^ *versionName = "\(.*\)"$/\1/p' "$gradle_file")
if [ "$version" = "$current_name" ]; then code=$current_code; else code=$((current_code + 1)); fi
changelog=fastlane/metadata/android/en-US/changelogs/$code.txt

[ -s "$changelog" ] || { echo "Write $changelog first (plain text, under 500 characters)." >&2; exit 1; }
if git rev-parse -q --verify "refs/tags/v$version" >/dev/null; then echo "Tag v$version already exists." >&2; exit 1; fi
if [ -n "$(git status --porcelain -- . ":(exclude)$changelog" ":(exclude)docs/releases/$version.md")" ]; then
    echo "Commit or stash other changes first." >&2; exit 1
fi

sed -i "s/^\( *versionCode = \)[0-9]*$/\1$code/; s/^\( *versionName = \)\".*\"$/\1\"$version\"/" "$gradle_file"

# Signing values stay outside the repository.
properties=${ESCALE_KEYSTORE_PROPERTIES:-$HOME/.config/badboud-android/keystore.properties}
# shellcheck source=/dev/null
if [ -f "$properties" ]; then set -a; . "$properties"; set +a; fi
toolchain=$HOME/.local/share/android-toolchain
[ -d "$toolchain/jdk" ] && export JAVA_HOME=${JAVA_HOME:-$toolchain/jdk}
[ -d "$toolchain/sdk" ] && export ANDROID_HOME=${ANDROID_HOME:-$toolchain/sdk}

# Low priority keeps the home server responsive; the daemons are stopped afterwards to free memory.
status=0
nice -n 15 ionice -c3 ./gradlew --console=plain testDebugUnitTest lintRelease assembleRelease || status=$?
./gradlew --stop >/dev/null 2>&1 || true
if [ "$status" -ne 0 ]; then git checkout -- "$gradle_file"; exit "$status"; fi

apk=app/build/outputs/apk/release/app-release.apk
out=build/release/escale-$version.apk
mkdir -p build/release
cp "$apk" "$out"

git add "$gradle_file" "$changelog"
[ -f "docs/releases/$version.md" ] && git add "docs/releases/$version.md"
git diff --cached --quiet || git commit -q -m "release: Escale $version"
git tag -a "v$version" -m "Escale $version"
git push -q origin HEAD "v$version"
# The store changelog is limited to 500 characters. A longer docs/releases/<version>.md becomes the GitHub notes.
notes=docs/releases/$version.md
[ -s "$notes" ] || notes=$changelog
gh release create "v$version" "$out" --title "Escale $version" --notes-file "$notes"
echo "Released Escale $version (versionCode $code): $out"
