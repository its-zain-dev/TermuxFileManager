# F-Droid phone screenshots

The [English Fastlane listing](../fastlane/metadata/android/en-US/images/phoneScreenshots/) contains seven 1080 × 2160 screenshots from a clean CodeSkiff 3.11.0 emulator. The assistant conversation uses fictional data. The website and press kit keep their logo-only artwork.

To refresh the listing, run **Android gallery** in GitHub Actions on an isolated emulator. Review the `android-gallery` images for private information, unexpected dialogs and notifications before adding them to Fastlane. Keep unreviewed captures outside the repository.

Number the JPEGs from `1.jpg` to `7.jpg` in this order — Assistant, Terminal, Tools, Command palette, Project studio, Mission control and Appearance. Run `python3 scripts/check_store_metadata.py` to check the images.
