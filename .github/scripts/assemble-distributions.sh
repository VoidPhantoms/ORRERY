#!/usr/bin/env bash
set -euo pipefail

if [[ $# -lt 2 || $# -gt 3 ]]; then
  echo "Usage: $0 <downloaded-artifacts-dir> <version> [output-dir]" >&2
  exit 2
fi

INPUT_DIR="$(cd "$1" && pwd)"
APP_VERSION="$2"
OUTPUT_DIR="$PWD"
if [[ $# -eq 3 ]]; then OUTPUT_DIR="$3"; fi
mkdir -p "$OUTPUT_DIR"
OUTPUT_DIR="$(cd "$OUTPUT_DIR" && pwd)"

if [[ ! "$APP_VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+([.-][0-9A-Za-z.-]+)?$ ]]; then
  echo "Invalid application version: $APP_VERSION" >&2
  exit 2
fi

BUNDLE_NAME="ORRERY-CI-Distributions-v$APP_VERSION"
BUNDLE_DIR="$OUTPUT_DIR/$BUNDLE_NAME"
ARCHIVE="$OUTPUT_DIR/$BUNDLE_NAME.zip"

rm -rf -- "$BUNDLE_DIR"
rm -f -- "$ARCHIVE"
mkdir -p \
  "$BUNDLE_DIR/Android" \
  "$BUNDLE_DIR/Desktop/Installers/Linux" \
  "$BUNDLE_DIR/Desktop/Installers/Windows" \
  "$BUNDLE_DIR/Desktop/Installers/macOS" \
  "$BUNDLE_DIR/Desktop/App-Bundles/Linux" \
  "$BUNDLE_DIR/Desktop/App-Bundles/Windows" \
  "$BUNDLE_DIR/Desktop/App-Bundles/macOS"

copy_artifact() {
  local artifact_name="$1"
  local destination="$2"
  local source="$INPUT_DIR/$artifact_name"

  if [[ ! -d "$source" ]]; then
    echo "Missing required CI artifact directory: $source" >&2
    exit 1
  fi
  if ! find "$source" -type f -print -quit | grep -q .; then
    echo "CI artifact is empty: $source" >&2
    exit 1
  fi
  cp -a "$source/." "$destination/"
}

require_file() {
  local pattern="$1"
  local directory="$2"
  if ! find "$directory" -maxdepth 2 -type f -name "$pattern" -print -quit | grep -q .; then
    echo "Expected $pattern inside $directory" >&2
    exit 1
  fi
}

require_bundle_entry() {
  local archive_path="$1"
  local expected_entry="$2"
  if [[ ! -f "$archive_path" ]]; then
    echo "Missing desktop app bundle archive: $archive_path" >&2
    exit 1
  fi
  local listing
  listing="$(mktemp)"
  if ! tar -tzf "$archive_path" > "$listing"; then
    rm -f "$listing"
    echo "Unable to inspect desktop app bundle: $archive_path" >&2
    exit 1
  fi
  if ! grep -Fx "$expected_entry" "$listing" >/dev/null; then
    rm -f "$listing"
    echo "Desktop app bundle $archive_path is missing $expected_entry" >&2
    exit 1
  fi
  rm -f "$listing"
}

copy_artifact "android-distributions" "$BUNDLE_DIR/Android"
copy_artifact "native-linux" "$BUNDLE_DIR/Desktop/Installers/Linux"
copy_artifact "native-windows" "$BUNDLE_DIR/Desktop/Installers/Windows"
copy_artifact "native-macos" "$BUNDLE_DIR/Desktop/Installers/macOS"
copy_artifact "desktop-app-bundle-linux" "$BUNDLE_DIR/Desktop/App-Bundles/Linux"
copy_artifact "desktop-app-bundle-windows" "$BUNDLE_DIR/Desktop/App-Bundles/Windows"
copy_artifact "desktop-app-bundle-macos" "$BUNDLE_DIR/Desktop/App-Bundles/macOS"

require_file '*.apk' "$BUNDLE_DIR/Android"
require_file '*.aab' "$BUNDLE_DIR/Android"
require_file '*.deb' "$BUNDLE_DIR/Desktop/Installers/Linux"
require_file '*.msi' "$BUNDLE_DIR/Desktop/Installers/Windows"
require_file '*.dmg' "$BUNDLE_DIR/Desktop/Installers/macOS"
require_file '*.tar.gz' "$BUNDLE_DIR/Desktop/App-Bundles/Linux"
require_file '*.tar.gz' "$BUNDLE_DIR/Desktop/App-Bundles/Windows"
require_file '*.tar.gz' "$BUNDLE_DIR/Desktop/App-Bundles/macOS"

LINUX_BUNDLE="$(find "$BUNDLE_DIR/Desktop/App-Bundles/Linux" -maxdepth 1 -type f -name '*.tar.gz' -print -quit)"
WINDOWS_BUNDLE="$(find "$BUNDLE_DIR/Desktop/App-Bundles/Windows" -maxdepth 1 -type f -name '*.tar.gz' -print -quit)"
MACOS_BUNDLE="$(find "$BUNDLE_DIR/Desktop/App-Bundles/macOS" -maxdepth 1 -type f -name '*.tar.gz' -print -quit)"
require_bundle_entry "$LINUX_BUNDLE" "ORRERY/bin/ORRERY"
require_bundle_entry "$WINDOWS_BUNDLE" "ORRERY/ORRERY.exe"
require_bundle_entry "$MACOS_BUNDLE" "ORRERY.app/Contents/MacOS/ORRERY"

cat > "$BUNDLE_DIR/DISTRIBUTION-README.txt" <<'README'
ORRERY — Complete CI distribution bundle

ANDROID
  Android/*.apk  Installable APK. CI-generated debug builds are for testing.
  Android/*.aab  Android App Bundle. Use a signed release AAB for Play publishing.
  Android/BUILD-INFO.txt explains whether release-signing credentials were available.

DESKTOP INSTALLERS
  Desktop/Installers/Linux/*.deb       Debian/Ubuntu package
  Desktop/Installers/Windows/*.msi    Windows installer
  Desktop/Installers/macOS/*.dmg      macOS disk image installer

DESKTOP APP BUNDLES
  Desktop/App-Bundles/Linux/*.tar.gz   Linux app image with bundled runtime
  Desktop/App-Bundles/Windows/*.tar.gz Windows app image with bundled runtime
  Desktop/App-Bundles/macOS/*.tar.gz  macOS .app bundle with bundled runtime

The desktop app bundles are tar.gz archives. Extract them before running. Their archive
structure preserves app-image directories, executable permissions and symlinks.
macOS packages are not notarized by this workflow.

SHA256SUMS contains hashes for the files shipped in this bundle. From this directory,
verify them with: sha256sum -c SHA256SUMS
README

(
  cd "$BUNDLE_DIR"
  find . -type f ! -name SHA256SUMS -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS
)

# Native binaries are already compressed; store them without spending CI time recompressing.
(
  cd "$OUTPUT_DIR"
  zip -q -r -0 "$ARCHIVE" "$BUNDLE_NAME"
)
unzip -t "$ARCHIVE" >/dev/null

echo "Created complete ORRERY distribution: $ARCHIVE"
echo "Files: $(find "$BUNDLE_DIR" -type f | wc -l | tr -d ' ')"
echo "Size: $(du -h "$ARCHIVE" | awk '{print $1}')"
