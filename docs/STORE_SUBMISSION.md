# Archived store submission — Termux File Manager

> This record describes the original signed APK listed below. The current app and Fastlane listing use **CodeSkiff**. Use matching metadata and a newly verified signed artifact for a CodeSkiff submission. Do not submit the earlier binary under the new name.

Last updated: 23 December 2026. Targets: **APKPure**, **Uptodown**, **APKMirror**, **F-Droid**,
and optionally **IzzyOnDroid**. Google Play is out of scope for this release (see section 8).

Status: metadata, graphics, privacy policy, and F-Droid metadata are ready. Store accounts, identity
verification, and review are the remaining manual steps.

> The store submission uses a **frozen artifact** (`v2.1.0-build.94`), not the moving `latest` link.
> GitHub may publish a newer build from a later documentation-only commit; upload the exact file and
> SHA-256 recorded in section 2.

## 1. Release identity

| Field | Value |
|---|---|
| App name | Termux File Manager |
| Package ID | `dev.itszain.termuxfilemanager` |
| Version | 2.1.0 (versionCode 12) |
| Source tag | `v2.1.0` |
| Frozen build | `v2.1.0-build.94` |
| Category | Tools / Productivity / Development |
| License | GPL-3.0-only |
| Price | Free; no ads; no in-app purchases |
| Content rating | Everyone / PEGI 3 (developer tool, no objectionable content) |
| Target audience | Developers and technical users; not directed to children |
| SDK levels | minSdk 23 (Android 6.0), targetSdk 32, compileSdk 35 |
| ABIs | arm64-v8a, armeabi-v7a, x86, x86_64 (universal APK) |
| Privacy policy | https://github.com/its-zain-dev/TermuxFileManager/blob/main/docs/PRIVACY.md |
| Source code | https://github.com/its-zain-dev/TermuxFileManager |
| Issues / support | https://github.com/its-zain-dev/TermuxFileManager/issues |

**Requirements:** Android 6.0+; Termux is installed separately. AI features are optional; the file
manager, editor, terminal, and local tools work fully offline.

## 2. Frozen artifact and signing

| Field | Value |
|---|---|
| Artifact URL | https://github.com/its-zain-dev/TermuxFileManager/releases/download/v2.1.0-build.94/Termux-File-Manager-v2.1.0-Android-signed.apk |
| File name | `Termux-File-Manager-v2.1.0-Android-signed.apk` |
| Size | 2,494,131 bytes (2.49 MB) |
| SHA-256 | `4e2dfd282550fb8859287bef472571fdcb133c0855fedc02c4ebac1040b2ee19` |
| Signing | Permanent release key, same identity as previous builds |
| Latest GitHub release | https://github.com/its-zain-dev/TermuxFileManager/releases/latest |

Verify before uploading:

```sh
sha256sum Termux-File-Manager-v2.1.0-Android-signed.apk
# expected: 4e2dfd282550fb8859287bef472571fdcb133c0855fedc02c4ebac1040b2ee19
```

F-Droid builds the app from source at tag `v2.1.0` and signs it with the F-Droid key. F-Droid and
GitHub builds have different signatures and cannot update one another in place.

## 3. Listing fields and hard limits

| Field | Limit | Actual value |
|---|---|---|
| Title (en-US) | 50 chars | `Termux File Manager` (19) |
| Title (ar) | 50 chars | `مدير ملفات Termux` (18) |
| Short description (en-US) | 80 chars, no trailing period | 68 chars |
| Short description (ar) | 80 chars, no trailing period | 67 chars |
| Full description (en-US) | 4000 chars | 2549 chars |
| Full description (ar) | 4000 chars | 2023 chars |
| What's new (en-US) | 500 chars | 211 chars |
| What's new (ar) | 500 chars | 195 chars |
| Icon | 512×512 PNG | `fastlane/.../images/icon.png` |
| Feature graphic | 1024×500 | `fastlane/.../images/featureGraphic.png` |
| Phone screenshots | 4–8 portrait, min 480×800 | 7 images, 800×1280 |
| Changelog file | `changelogs/12.txt`, ≤500 chars | present in en-US and ar |

Uptodown limits the short description to 70 characters. The English text is 68 characters and fits;
the Arabic text is 67 characters.

## 4. Ready-to-paste listing text

### English

**Short description (68 chars):**
```text
Termux file manager with code editor, terminal and optional AI
```

**Full description (plain text):**
```text
Termux File Manager (TFM) is a free, open-source Android workspace for Termux. Browse files in
tabs, edit syntax-highlighted code, run ANSI-colored shell commands, inspect archives and use an
optional AI coding assistant — no root required.

FILE MANAGER
• Multi-tab browsing for Termux home, $PREFIX and shared storage.
• Filename search and full-text grep search with regex and jump-to-line.
• Copy, cut, paste, rename, delete, multi-select and conflict resolution.
• Image viewer, archive inspector/extractor (ZIP and tar.gz, Zip-Slip protected), MD5/SHA-1/SHA-256
  checksums, disk-usage analyzer, symlinks and a visual rwx permission matrix.

CODE EDITOR AND TERMINAL
• Syntax highlighting for Kotlin, Java, Python, JS/TS, JSON, XML/HTML, Bash, C/C++/Rust/Go, YAML,
  CSS, SQL and Markdown.
• Find and replace, undo/redo, auto-indent, go-to-line, JSON formatter, Markdown preview and diff view.
• Terminal sessions with ANSI colors, command snippets, searchable history and interactive Termux shell.

DEVELOPER TOOLS
• Searchable tools hub: Termux packages, Git, pip, npm, Cargo, Go, RubyGems, Composer, local HTTP
  server, network diagnostics and SHA-256 verified downloads.

OPTIONAL AI ASSISTANT
• Works with local Ollama / llama.cpp servers on 127.0.0.1, local or remote OpenCode servers (HTTPS
  or a loopback tunnel), and user-configured HTTPS providers.
• 16 guarded tools with review-before-run approval.
• API keys and local service passwords are encrypted with Android Keystore AES-GCM.

UPDATES
• Settings → App update checks GitHub Releases automatically (at most every 12 hours) or on demand,
  verifies SHA-256 and signature, and installs the newer signed APK over the app while keeping data.

PRIVACY AND DESIGN
• No ads, trackers or proprietary SDKs. English and Arabic (RTL), five themes plus Material You,
  responsive phone and tablet layouts.

Install Termux separately, open it once, then choose "Connect to Termux" in TFM.
```

**What's new (from `fastlane/metadata/android/en-US/changelogs/12.txt`):**
```text
Version 2.1.0: AI agent file tools now normalize / and ~/ to the absolute Termux home path, and run_shell always receives a valid non-empty workdir so commands and file edits stop failing with permission errors.
```

### Arabic

**Short description (67 chars):**
```text
مدير ملفات Termux مع محرر أكواد وطرفية ومساعد ذكاء اصطناعي
```

**Full description:**
```text
مدير ملفات Termux (TFM) تطبيق أندرويد مجاني ومفتوح المصدر للعمل مع Termux. تصفّح الملفات
بعلامات تبويب متعددة، وحرّر الأكواد مع تلوين نحوي، ونفّذ أوامر الطرفية بالألوان، وافحص الأرشيفات،
واستخدم مساعد ذكاء اصطناعي اختياريًا — دون صلاحيات روت.

إدارة الملفات
• تصفح متعدد التبويبات لملفات Termux والتخزين المشترك.
• بحث بالاسم وبالمحتوى الكامل (grep) مع التعابير النمطية والانتقال إلى السطر.
• نسخ، قص، لصق، إعادة تسمية، حذف، تحديد متعدد ومعالجة التعارضات.
• عارض صور، فحص وإنشاء واستخراج الأرشيفات (ZIP وtar.gz مع حماية Zip-Slip)، وبصمات
  MD5/SHA-1/SHA-256، ومحلل مساحة القرص، ومصفوفة صلاحيات rwx مرئية.

محرر الأكواد والطرفية
• تلوين نحوي للعديد من اللغات، بحث واستبدال، تراجع/إعادة، إزاحة تلقائية، منسّق JSON ومعاينة Markdown.
• جلسات طرفية بألوان ANSI، ومقاطع أوامر، وسجل بحث، وفتح طرفية Termux التفاعلية.

أدوات المطور
• مركز أدوات يشمل حزم Termux وGit وpip وnpm وCargo وGo وخادم HTTP محلي وتشخيص الشبكة.

مساعد الذكاء الاصطناعي الاختياري
• دعم خوادم Ollama / llama.cpp المحلية وخوادم OpenCode المحلية أو البعيدة (عبر HTTPS أو نفق
  localhost) ومزودي HTTPS الذين يعينهم المستخدم.
• 16 أداة محمية تتطلب الموافقة قبل التنفيذ.
• تشفير المفاتيح وكلمات المرور عبر Android Keystore AES-GCM.

التحديثات
• يتحقق من إصدارات GitHub تلقائيًا (كل 12 ساعة كحد أقصى) أو يدويًا من الإعدادات، ويتحقق من
  SHA-256 والتوقيع، ويثبّت APK الأحدث الموقّع فوق التطبيق مع الحفاظ على البيانات.

الخصوصية والتصميم
• بدون إعلانات أو متتبعات أو حزم SDK تجارية. واجهة عربية وإنجليزية (RTL)، خمس سمات
  بالإضافة إلى Material You، وتصميم للهواتف والأجهزة اللوحية.

ثبّت Termux بشكل منفصل، وافتحه مرة واحدة، ثم اختر "الاتصال بـ Termux" داخل التطبيق.
```

**What's new (from `fastlane/metadata/android/ar/changelogs/12.txt`):**
```text
الإصدار 2.1.0: أدوات ملفات المساعد الذكي تحوّل المسارين / و~/ تلقائيًا إلى مسار Termux الرئيسي المطلق، ويحصل run_shell دائمًا على مجلد عمل صالح غير فارغ، لمنع أخطاء الصلاحيات في الملفات والأوامر.
```

## 5. Graphics

| Asset | Requirement | Status |
|---|---|---|
| Icon | 512×512 PNG | `fastlane/metadata/android/en-US/images/icon.png` |
| Feature graphic | 1024×500 PNG | `fastlane/metadata/android/en-US/images/featureGraphic.png` |
| Screenshots | 4–8 portrait, min 480×800 | 7 current v1.0.0 captures in `phoneScreenshots/1.jpg`–`7.jpg` |
| Privacy policy URL | Public, HTTPS, no login | GitHub `docs/PRIVACY.md` |
| License URL | GPL-3.0 text | https://www.gnu.org/licenses/gpl-3.0.html |
| Contact email | Store-account email | Must be supplied by the developer |

The seven screenshots cover the editor, files/disk usage, terminal, tools hub, AI agent, assistant
chat, and review-before-run approval. An OpenCode capture would complete the set.

Before uploading, confirm the screenshots contain no API keys, tokens, account names, personal
chats, notifications, or private document paths. The current set was reviewed and contains none of
those; the disk-usage view shows generic developer folders plus the developer's own `Socialbrute`
project folder, which can be replaced with a neutral capture if desired.

## 6. Privacy, data safety and declarations

### Privacy policy

- Public URL: https://github.com/its-zain-dev/TermuxFileManager/blob/main/docs/PRIVACY.md
- Covers: local processing, optional network features, third-party AI providers, permissions,
  retention and deletion, security, analytics, children, international transfers, changes, contact.
- In-app notice: **Settings → About → Privacy** opens a summary dialog. A clickable full-policy link
  is recommended before any Google Play submission; it is not required by the target stores.

### Data safety summary

| Question | Answer |
|---|---|
| Data collected by the developer | **None** — no accounts, analytics, ads, crash reporting, or telemetry |
| Data shared by the developer | **None** |
| User-initiated transfers | Prompt, conversation context, and explicitly attached images/tool results sent directly to the AI provider the user configured |
| Data encrypted in transit | Yes for remote hosts (HTTPS); cleartext only for `127.0.0.1` / `localhost` |
| Local data deletion | Clear chat/terminal history, remove API keys, sign out, or uninstall |
| Server-side deletion | N/A — the developer operates no server |
| Third-party SDKs | None (no Firebase, Google Play Services, Crashlytics, ad, or analytics SDKs) |

The full policy is the source of truth. Keep these answers consistent with it and with the actual
build before submitting.

### Permissions

| Permission | Type | Why it is needed | User control |
|---|---|---|---|
| `INTERNET` | Normal | Optional AI providers, web research, skill imports, downloads | Optional features; core works offline |
| `com.termux.permission.RUN_COMMAND` | Signature/app-defined | Core Termux file and command integration | Explicit grant during setup |
| `FOREGROUND_SERVICE` | Normal | Long-running workspace tasks | Notification; can be disabled |
| `FOREGROUND_SERVICE_DATA_SYNC` | Normal | Data-sync foreground tasks | Notification |
| `FOREGROUND_SERVICE_MEDIA_PROJECTION` | Normal | User-initiated screen capture for message attachments | Android MediaProjection consent each time |
| `POST_NOTIFICATIONS` | Runtime (Android 13+) | Foreground-task and screen-capture notifications | Can be denied; app remains usable |
| `REQUEST_INSTALL_PACKAGES` | Special (Android 8+) | Install a downloaded, SHA-256- and signature-verified GitHub update over the app | User must allow "Install unknown apps" in system settings |

No location, contacts, SMS, call-log, camera, microphone, or broad shared-storage permissions are
requested. Shared storage is accessed through Termux after the user runs `termux-setup-storage`.

### Ads, audience, rating

| Item | Answer |
|---|---|
| Contains ads | No |
| In-app purchases | No |
| Accounts | No |
| User-generated public content | No |
| Target audience | Developers and technical users; not directed to children under 13 |
| Content rating | Everyone / PEGI 3 |

## 7. Review access and notes

- **No login is required.** Reviewers can use the file manager, editor, and terminal after the
  Termux setup; no demo account exists or is needed.
- **Termux dependency:** install Termux from https://termux.dev/ or F-Droid, open it once, then in
  TFM choose **Connect to Termux** and grant the **Run commands in Termux environment** permission.
  Run the setup command shown by TFM inside Termux. This is required for file and terminal features;
  the app does not ship an embedded Linux environment.
- **AI is optional:** local Ollama/llama.cpp and cloud providers are configured by the user. The app
  is fully usable without any API key or network connection.
- **Screen capture:** Android shows a MediaProjection consent dialog only when the user chooses to
  attach a screenshot. It is not background capture.
- **Updates:** The optional in-app updater checks GitHub Releases, verifies the downloaded APK's
  SHA-256, package, version code and signing certificate, then opens Android's installer for
  confirmation. It requires the user to allow "Install unknown apps" on Android 8+.
- **Target SDK:** `targetSdk 32` is intentional for Termux `RUN_COMMAND` compatibility. The target
  stores accept it; Google Play's current target-API policy does not (see section 8).
- **Package:** `dev.itszain.termuxfilemanager`. Verify the uploaded APK matches this package before
  submitting.

## 8. Store-specific steps

### APKPure (free)

1. Sign in / register at https://developer.apkpure.com and verify the email.
2. **Manage Apps → Add Application**; enter the package name and app name.
3. Fill app details: App, Tools, icon, content rating, privacy policy URL, short and full
   descriptions, screenshots, and the 1024×500 banner.
4. **Manage Versions → Select Files**; upload the frozen APK from section 2, wait for verification,
   then upload.
5. Submit for review (usually up to 3 business days). Support: developer@apkpure.com.

### Uptodown (free)

1. Create an account at https://www.uptodown.dev/sign-up and confirm the email. The public entry
   page is https://en.uptodown.com/developers-console.
2. Create the organization profile (public name, contact email, 200×200 icon).
3. **Apps → Add new app**, upload the frozen APK; the package name is read automatically.
4. Fill the listing: category, short description (≤70 chars), full description (≥50 words), icon,
   screenshots, 1024×500 featured image, PEGI 3, author name.
5. Under **License and distribution** select **GPL 3.0** and provide the source-code URL. Submit for
   review. Uptodown manually checks that the app has original value and a complete listing.
   Publishing guide: https://support.uptodown.com/hc/en-us/articles/4424141383181

### APKMirror (no account, curated)

1. Open https://www.apkmirror.com/apk-upload/.
2. Enter the public name, contact email, and "What's new" text, then upload the frozen APK.
3. Every upload is manually reviewed. APKMirror states that new apps without a proven track record
   and apps that are not unique are usually rejected. Submit after the app has more downloads and a
   store presence; submitting now does not hurt.

### F-Droid / IzzyOnDroid

1. F-Droid metadata is in `fdroid/dev.itszain.termuxfilemanager.yml`; the source tag is `v2.1.0` and
   the version code is 12.
2. File a Request for Packaging at https://gitlab.com/fdroid/rfp/-/issues/new or open a `fdroiddata`
   merge request with the recipe.
3. Keep `fastlane/metadata/android/` authoritative for text and graphics.
4. IzzyOnDroid can publish GitHub releases directly; apply at https://apt.izzysoft.de/fdroid/.

### Google Play (out of scope)

Google Play currently requires new apps and updates to target a much newer API level, and the app
intentionally targets API 32 for Termux `RUN_COMMAND` compatibility. It is therefore **not eligible**
for Google Play in this release. If the app is ported to a newer target API and a Play-compatible
Termux flow, the missing pieces would be an `.aab`, the target-API upgrade, and the Play App content
declarations (data safety, ads, access, audience, rating, and permissions).

## 9. Pre-submission checklist

- [x] Unique package ID and version code.
- [x] Signed release APK with recorded size and SHA-256.
- [x] Title, short description, full description, and What's new within hard limits.
- [x] English and Arabic metadata, including changelogs for versionCode 12.
- [x] 512×512 icon and 1024×500 feature graphic.
- [x] Seven current screenshots, reviewed for personal data.
- [x] Public privacy policy covering retention, deletion, permissions, children, and contact.
- [x] No ads, trackers, analytics, or proprietary SDKs.
- [x] Permissions minimized and justified (including MediaProjection).
- [x] F-Droid recipe and source tag.
- [x] Automated metadata validator and CI integration.
- [ ] APKPure developer account and email verification (developer action).
- [ ] Uptodown developer account and email verification (developer action).
- [ ] Store review and publication (pending).
- [ ] APKMirror track record (submit after more downloads).
- [ ] Google Play eligibility (blocked by targetSdk 32; out of scope).

## 10. Submission log

| Date | Store | Version / code | Artifact SHA-256 | Status | Notes |
|---|---|---|---|---|---|
| — | APKPure | 2.1.0 / 12 | `00000000…00000` | Pending account | — |
| — | Uptodown | 2.1.0 / 12 | `00000000…00000` | Pending account | — |
| — | APKMirror | 2.1.0 / 12 | `00000000…00000` | Not submitted | Low acceptance chance until track record |
| — | F-Droid | 2.1.0 / 12 | source tag `v2.1.0` | Ready to file RFP/MR | — |

Update this table after every submission and record rejection reasons verbatim.

## 11. Automated validation

Run before every submission and on every pull request:

```bash
python3 scripts/check_store_metadata.py
```

The checker validates:

- Title ≤50, short description ≤80 (no trailing period), full description ≤4000.
- `changelogs/{versionCode}.txt` exists and is ≤500 characters.
- Icon is 512×512 and feature graphic is 1024×500.
- 4–8 sequential phone screenshots, portrait, at least 480×800.
- The privacy policy exists and mentions retention, deletion, children, and contact.
- The frozen artifact manifest matches the app's package, version name, and version code.
- The F-Droid recipe exists with the matching version code and a commit reference.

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
  https://www.uptodown.dev/
- APKMirror — APK upload:
  https://www.apkmirror.com/apk-upload/
