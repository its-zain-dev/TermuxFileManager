# CodeSkiff APK Download and Releases

**CodeSkiff** is an Android coding workspace with a built-in shell, an editor, project tools and optional local or remote AI agents. It was previously called Termux File Manager. The interface supports English and Arabic. Android 6.0+ (API 23+) is supported by the app, while current Termux versions require Android 7.0+ for their backend. No root is required.

## Download CodeSkiff for Android

**[Download signed Android APK releases from GitHub](https://github.com/its-zain-dev/TermuxFileManager/releases)**

Each successful Android release build on the main branch publishes a **permanently signed Release APK**, a `.sha256` checksum and release notes with the version number. Debug APKs aren't published as downloadable releases. Without permanent signing secrets the release job fails safely; it never publishes a temporary-signed APK.

### Permanent signing and Android app updates

- **All published APKs are permanently signed.** GitHub Actions requires all four `TFM_RELEASE_*` secrets to exist and verifies the APK signature before publication.
- **No temporary preview keys.** If Secrets are missing or incorrect, the build fails rather than publishing an APK that cannot be updated.
- **Android updates:** A newly signed APK updates existing installations only when they share the exact same signing key. In-app **Settings → App update** checks GitHub Releases, downloads the newer signed APK, verifies its SHA-256 checksum and signing certificate, and installs it over the previous version while keeping files and settings. Old unsigned builds can't be installed normally. Back up data before uninstalling an app signed with a different key.
- **Private provisioning:** The maintainer receives a **passphrase-encrypted** RSA-3072 signing bundle, created once off-device. Run `python3 tfm-release-secure/apply_and_push.py --repo ~/TermuxFileManager` to decrypt/import the same key to the ignored `.signing/` directory and upload the four secrets privately using `gh secret set -f -`. No Java installation is needed on Termux; Java is only installed on the GitHub Actions runner. Never commit or publicly share the encrypted bundle or the passphrase.
- **Backups:** Keep a secure, encrypted offline copy of the complete `.signing/` directory. GitHub Secrets cannot return a previously stored signing key.

## Install APK on Android

1. Open the [Releases page](https://github.com/its-zain-dev/TermuxFileManager/releases) and select a recent release, then expand **Assets**.
2. Download `CodeSkiff-v...-Android-signed.apk` and the adjacent `.sha256` file if you want to verify its checksum.
3. Grant installation-from-this-source permission when Android prompts, install the APK, and launch the app.
4. Install and open [Termux](https://termux.dev/) separately. In CodeSkiff, tap **Connect to Termux** and follow its setup instructions.
5. Optionally configure an AI provider or supported ChatGPT sign-in from app Settings. The optional local OpenCode agent is installed from the **OpenCode** tab and requires Android 10+ on an arm64 device.

To validate the checksum, place the APK and its `.sha256` file in one directory and run `sha256sum -c <the-apk-name>.sha256` in a terminal.

## Verify the publisher

Android may offer a [Play Protect scan](https://support.google.com/googleplay/answer/2812853) for an APK it has not seen before. Keep that protection on. A scan request is different from a harmful-app warning. If Android reports a threat or the signature does not match, stop the installation.

The GitHub release includes the APK checksum and the SHA-256 fingerprint of the signing certificate. The checksum changes with the file. The certificate identifies the publisher across releases. To check that a new APK uses the same signing identity as a previously trusted GitHub build, run the Android SDK Build Tools command on each and compare the signer certificate digests.

```sh
apksigner verify --verbose --print-certs CodeSkiff-v3.11.0-Android-signed.apk
```

An F-Droid build may have a different signer. Never uninstall to work around a signature mismatch.

Documentation and gallery edits alone leave the current APK in place. To publish a new app update, increase its version code in Gradle and keep the source tag and distribution metadata in sync.

## What is included

File manager, search, copying/moving/deleting files, favorites, code editor, Termux terminal integration, developer package tools, AI coding assistant with configurable model providers **and an optional local or remote OpenCode agent (assistant provider plus the full OpenCode web UI in a dedicated tab)**, in-app GitHub update detection with verified over-the-air self-updates, and light/dark/AMOLED themes.

**More:** [README](../README.md) · [Changelog](../CHANGELOG.md) · [Arabic guide](../دليل-الاستخدام-عربي.md) · [Android GitHub Actions](https://github.com/its-zain-dev/TermuxFileManager/actions/workflows/android.yml)

**بالعربي:** حتى تنزل CodeSkiff للأندرويد، افتح Releases وحمّل ملف APK الموقّع من Assets. كل إصدار يستخدم نفس المفتاح الدائم المخزّن بسرية على GitHub Actions، والتحديث فوق نسخة سابقة يحتاج نفس التوقيع.
