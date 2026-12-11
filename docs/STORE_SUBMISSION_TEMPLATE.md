# Android store submission template

Use this template for every app and every public release. Copy it to `docs/STORE_SUBMISSION.md` and
replace each `{placeholder}`. It combines the Google Play **App content** declarations, the
**F-Droid/Fastlane** metadata layout, and the listing fields used by **APKPure**, **Uptodown**, and
**APKMirror**.

> **Rules**
> - The listing must describe only features that exist in the uploaded build.
> - Do not claim a store listing is live until it has passed review.
> - Freeze one artifact per submission and record its exact SHA-256. Do not point reviewers at a
>   moving "latest" file if a newer build is produced in the meantime.
> - Keep all store text within the hard limits in section 3.

## 1. Release identity

| Field | Value |
|---|---|
| App name | `{app name}` |
| Package ID | `{applicationId}` |
| Version name | `{versionName}` |
| Version code | `{versionCode}` |
| Git tag / commit | `{tag or full commit hash}` |
| Category | `{Tools / Productivity / Development / ...}` |
| License (SPDX) | `{GPL-3.0-only / Apache-2.0 / ...}` |
| Price | `{Free / Paid / Free with optional donations}` |
| In-app purchases | `{Yes / No}` |
| Ads | `{Yes / No}` |
| Content rating | `{Everyone / PEGI 3 / ...}` |
| Target audience | `{general users / developers / ...}` |
| Min / target / compile SDK | `{23 / 35 / 35}` |
| Supported ABIs | `{universal / arm64-v8a, armeabi-v7a, ...}` |
| Privacy policy URL | `{public HTTPS URL}` |
| Source code URL | `{public repository}` |
| Support URL / email | `{issue tracker or contact}` |

## 2. Frozen artifact and signing

| Field | Value |
|---|---|
| Artifact URL | `{immutable release asset URL}` |
| File name | `{app-vX.Y.Z.apk}` |
| Size (bytes) | `{size}` |
| SHA-256 | `{64 hex characters}` |
| Signing key | `{same permanent key as previous release / new key}` |
| Verified with | `{apksigner verify / sha256sum / store upload check}` |

- [ ] Release build, not debug.
- [ ] Version code increased for every public release.
- [ ] Signature matches the previously published version (or this is the first release).
- [ ] APK installs and launches on a clean device.
- [ ] SHA-256 recomputed after download from the public URL.
- [ ] Artifact archived outside the build system for future reference.

## 3. Store listing fields and hard limits

| Field | Limit / requirement | Value |
|---|---|---|
| Title | 50 characters (Google Play: 30) | `{title}` (`{n}` chars) |
| Short description | 80 characters, no trailing period | `{short}` (`{n}` chars) |
| Full description | 4000 characters | `{full}` (`{n}` chars) |
| What's new / release notes | 500 characters | `{notes}` (`{n}` chars) |
| Icon | 512×512 PNG, 32-bit | `{path}` |
| Feature graphic | 1024×500 PNG/JPEG, no transparency | `{path}` |
| Phone screenshots | 4–8 portrait images, min 480×800, 1080×1920 recommended | `{n}` images |
| Tablet screenshots | Optional but recommended | `{n}` images |
| Promo video | Optional, public URL | `{URL or N/A}` |
| Changelog file | F-Droid: `changelogs/{versionCode}.txt`, ≤500 chars | `{path}` |

## 4. Ready-to-paste listing copy

### Title
```text
{title}
```

### Short description
```text
{short description, max 80 characters, no trailing period}
```

### Full description
```text
{full description, max 4000 characters}
```

### What's new
```text
{release notes, max 500 characters}
```

## 5. Graphics

- [ ] Icon is 512×512 PNG and matches the launcher icon.
- [ ] Feature graphic is 1024×500 and contains no transparency.
- [ ] 4–8 current screenshots show real in-app UI, not mockups.
- [ ] Screenshots match the uploaded build and the current UI language.
- [ ] No API keys, tokens, account names, personal chats, notifications, private paths, or personal
      files are visible.
- [ ] Phone screenshots are portrait; tablet screenshots are included if the app supports tablets.
- [ ] Store graphics do not promise features that are missing from the build.

## 6. Privacy and policy declarations

- Privacy policy URL: public, HTTPS, no login, no geoblocking, non-editable HTML page. It must cover
  what the app processes, why, retention, deletion, sharing, security, children, and contact.
- In-app privacy link: Google Play requires a link inside the app; include one in Settings/About.
- Account deletion: required if the app creates accounts. `{N/A if no accounts}`.
- Data safety: answer for the app **and every SDK** it includes.
- Ads declaration: `{Yes / No}`.
- Target audience and content rating: `{selection and rationale}`.
- Sensitive permissions: justify each one and provide a review path.
- News, health, financial, gambling, or user-generated-content declarations: `{N/A or details}`.

### 6.1 Data safety questionnaire

| Question | Answer |
|---|---|
| Does the app collect or share data with the developer? | `{Yes / No}` |
| Data types collected | `{none / list}` |
| Data types shared | `{none / list}` |
| Purposes | `{app functionality / analytics / advertising / ...}` |
| Encrypted in transit? | `{Yes / No / N/A}` |
| Users can request deletion? | `{Yes / No / N/A}` |
| Deletion method / URL | `{in-app path or URL}` |
| Data processed only on device? | `{Yes / No}` |
| Third-party SDKs and their data practices | `{list or none}` |

### 6.2 Permissions

| Permission | Type | Why the app needs it | User control |
|---|---|---|---|
| `{permission}` | `{normal / dangerous / special}` | `{justification}` | `{settings / runtime prompt / N/A}` |

### 6.3 Ads, audience, and rating

| Item | Answer |
|---|---|
| Contains ads? | `{Yes / No}` |
| Target age group | `{selection}` |
| Content rating | `{rating}` |
| User-generated content? | `{Yes / No}` |
| In-app purchases? | `{Yes / No}` |

## 7. Review access and notes

- Reviewer account or demo mode: `{credentials / N/A}`.
- Step-by-step path to the main feature: `{steps}`.
- External dependency that must be installed first: `{Termux / none}`.
- Permissions that show a system dialog: `{list and when they appear}`.
- Known limitations reviewers should not treat as bugs: `{list}`.
- Contact for review questions: `{email / URL}`.

## 8. Store-specific checklist

### APKPure
- [ ] Developer account created and email verified.
- [ ] Package name and app name added.
- [ ] Category, content rating, privacy URL, descriptions, icon, screenshots, banner filled.
- [ ] Signed APK uploaded and verified.
- [ ] Review submitted; status recorded.

### Uptodown
- [ ] Developer account created and email verified.
- [ ] Organization profile completed (name, contact email, icon).
- [ ] App created and APK uploaded; package name detected correctly.
- [ ] Category, descriptions, icon, screenshots, 1024×500 image, PEGI rating, author filled.
- [ ] License and source-code URL provided.
- [ ] Review submitted; status recorded.

### APKMirror
- [ ] Upload form completed with public name, contact email, and release notes.
- [ ] APK uploaded.
- [ ] Expectation set: curated store; new apps without a track record are often rejected.

### F-Droid / IzzyOnDroid
- [ ] Public source repository and FOSS license.
- [ ] FOSS-only dependencies (or a free flavor).
- [ ] Upstream Fastlane metadata: title, short/full description, icon, feature graphic, screenshots,
      and `changelogs/{versionCode}.txt`.
- [ ] Release tag exists and matches the build metadata `commit`.
- [ ] `fdroiddata` recipe or RFP prepared.
- [ ] Build tested from source in a clean environment.

### Google Play
- [ ] Target API level meets the current policy (new apps/updates).
- [ ] App bundle (`.aab`) prepared if required.
- [ ] App content declarations completed (privacy, ads, access, audience, permissions, rating,
      data safety).
- [ ] Pre-launch report clean.
- [ ] Closed testing requirement met for new personal accounts, if applicable.

## 9. Pre-submission QA

- [ ] Cold start succeeds on a clean install.
- [ ] Core flows work end-to-end: `{list}`.
- [ ] Offline mode works and shows clear errors.
- [ ] Denying each permission does not crash the app.
- [ ] Rotation, dark mode, large text, and RTL layouts are usable.
- [ ] Upgrade from the previous public version preserves data and settings.
- [ ] No debug menus, test endpoints, placeholder text, or logging of secrets.
- [ ] Store listing text, screenshots, and the uploaded build agree.

## 10. Submission log

| Date | Store | Version / versionCode | Artifact SHA-256 | Status | Review notes / rejection reason |
|---|---|---|---|---|---|
| `{date}` | `{store}` | `{version}` | `{sha}` | `{submitted / in review / live / rejected}` | `{notes}` |

## 11. Automated validation

Run the repository's metadata checker before submitting:

```bash
python3 scripts/check_store_metadata.py
```

It validates title/short/full-description limits, the changelog for the current version code, icon
and feature-graphic dimensions, screenshot count and orientation, the privacy policy, and the F-Droid
metadata. CI should run the same command on every pull request.

## Sources

- Google Play — Prepare your app for review:
  https://support.google.com/googleplay/android-developer/answer/9859455
- Google Play — Helpful tips to get your app published:
  https://support.google.com/googleplay/android-developer/answer/15191715
- F-Droid — Submitting to F-Droid quick start:
  https://f-droid.org/docs/Submitting_to_F-Droid_Quick_Start_Guide/
- F-Droid — Descriptions, graphics, and screenshots:
  https://f-droid.org/docs/All_About_Descriptions_Graphics_and_Screenshots/
- APKPure — Submit APK:
  https://apkpure.com/submit-apk
- Uptodown — Developers console:
  https://en.uptodown.com/developers-console
- APKMirror — APK upload:
  https://www.apkmirror.com/apk-upload/
