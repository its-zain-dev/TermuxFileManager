#!/usr/bin/env bash
# Assemble the static website into a deployable directory.
# Used by .github/workflows/pages.yml and for local preview. The source of
# truth stays in website/ + docs/screenshots/ + fastlane metadata, so this
# script copies them together without duplicating binary assets in git.
#
# Usage: bash scripts/build-website.sh [output-dir]   (default: _site)
set -euo pipefail

cd "$(dirname "$0")/.."
OUT="${1:-_site}"
ICON="fastlane/metadata/android/en-US/images/icon.png"
FEATURE="fastlane/metadata/android/en-US/images/featureGraphic.png"

rm -rf "$OUT"
mkdir -p "$OUT/assets/screenshots"

cp -R website/. "$OUT/"
rm -f "$OUT/README.md" # repo-facing doc, not part of the published site
cp docs/screenshots/*.jpg "$OUT/assets/screenshots/"
cp "$ICON" "$OUT/assets/icon.png"
cp "$FEATURE" "$OUT/assets/featureGraphic.png"

echo "Website assembled in $OUT/"
echo "Preview locally:  python3 -m http.server 8000 -d $OUT"
echo "Live site:        https://its-zain-dev.github.io/TermuxFileManager/"
