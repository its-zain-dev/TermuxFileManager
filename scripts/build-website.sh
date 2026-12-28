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
cp docs/screenshots/v3-*.jpg "$OUT/assets/screenshots/"
cp "$ICON" "$OUT/assets/icon.png"
cp "$FEATURE" "$OUT/assets/featureGraphic.png"
cp fastlane/metadata/android/ar/images/featureGraphic.png "$OUT/assets/featureGraphic-ar.png"

# Switch project links and canonical Pages URLs together after the repository moves.
SITE_NAME=TermuxFileManager
if [[ "${GITHUB_REPOSITORY:-}" == "its-zain-dev/CodeSkiff" ]]; then
    SITE_NAME=CodeSkiff
    for file in index.html ar/index.html assets/script.js assets/github-data.json robots.txt sitemap.xml; do
        sed -i.bak -e 's|its-zain-dev/TermuxFileManager|its-zain-dev/CodeSkiff|g' \
            -e 's|its-zain-dev.github.io/TermuxFileManager|its-zain-dev.github.io/CodeSkiff|g' "$OUT/$file"
        rm -f "$OUT/$file.bak"
    done
fi

python3 scripts/build-press-kit.py "$OUT/CodeSkiff-press-kit.zip" "$SITE_NAME"

echo "Website assembled in $OUT/"
echo "Preview locally:  python3 -m http.server 8000 -d $OUT"
echo "Live site:        https://its-zain-dev.github.io/$SITE_NAME/"
