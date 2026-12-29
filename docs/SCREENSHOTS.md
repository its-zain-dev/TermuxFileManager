# CodeSkiff 3.11.0 Android screenshots

The README, website and English store listing share seven Android captures. They come from a clean Android 10 (API 29) emulator at 1080 × 2160. The conversation is a local fixture, with no user accounts or model requests.

| Store file | Screen | Source |
| --- | --- | --- |
| 1.jpg | Assistant | [v3-assistant.jpg](screenshots/v3-assistant.jpg) |
| 2.jpg | Terminal | [v3-terminal.jpg](screenshots/v3-terminal.jpg) |
| 3.jpg | Tools | [v3-tools.jpg](screenshots/v3-tools.jpg) |
| 4.jpg | Command palette | [v3-palette.jpg](screenshots/v3-palette.jpg) |
| 5.jpg | Project studio | [v3-studio.jpg](screenshots/v3-studio.jpg) |
| 6.jpg | Mission control | [v3-mission.jpg](screenshots/v3-mission.jpg) |
| 7.jpg | Appearance | [v3-appearance.jpg](screenshots/v3-appearance.jpg) |

## Refresh the gallery

1. Run **Actions → Android gallery → Run workflow** on a reviewed branch. The job builds the debug and instrumented test APKs, checks tablet input focus and navigates the app with Compose. It uploads only the seven JPEG files.
2. Download the `android-gallery` artifact. Inspect every screen for unexpected dialogs, blank panels, clipped text or private information. Use the example data in `StoreScreenshots.kt` on a disposable emulator.
3. Unpack into `gallery/` at the repository root. Each file uses the name in the table without the `v3-` prefix.
4. Run the following commands from the repository root and include the resulting images in a pull request.

```bash
n=0
for name in assistant terminal tools palette studio mission appearance; do
    n=$((n+1))
    cp "gallery/$name.jpg" "docs/screenshots/v3-$name.jpg"
    cp "gallery/$name.jpg" "fastlane/metadata/android/en-US/images/phoneScreenshots/$n.jpg"
done
python3 scripts/check_store_metadata.py
bash scripts/build-website.sh _site
```

The public site uses the same captures on desktop and mobile. Check both the English page and `ar/` before release.
