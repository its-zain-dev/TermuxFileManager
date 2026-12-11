# Store submission kit — APKPure, Uptodown, APKMirror

Last updated: 2026-12-11. This file is ready-to-paste metadata for third-party Android stores.

> **Important:** creating a store developer account, verifying its email and accepting the store's
> developer agreement are actions only the developer (account owner) can perform. The rest of the
> listing data below is complete and can be pasted directly.

## App identity

| Field | Value |
|---|---|
| App name | Termux File Manager |
| Package | `dev.itszain.termuxfilemanager` |
| Version | 1.0.0 (versionCode 9) |
| APK | https://github.com/its-zain-dev/TermuxFileManager/releases/latest |
| APK size | 2,384,047 bytes (2.38 MB) |
| SHA-256 | `0676e2c7cda68b06a25d164e94a5584dbf4c531cec6edac258a2e5abf4bf7511` |
| License | GPL-3.0-only |
| Source code | https://github.com/its-zain-dev/TermuxFileManager |
| Privacy policy | https://github.com/its-zain-dev/TermuxFileManager/blob/main/docs/PRIVACY.md |
| Issues / support | https://github.com/its-zain-dev/TermuxFileManager/issues |
| Category | Tools / Productivity |
| Content rating | Everyone (3+) — developer tool, no ads, no trackers |
| Price | Free, no in-app purchases |

**Requirements:** Android 6.0+; Termux is installed separately. AI features are optional; the
file manager, editor and terminal work fully offline.

## Ready-to-paste listing text

### English

**Short description (62 chars):**
```
Termux file manager with code editor, terminal and optional AI
```

**Full description (plain text):**
```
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
• Works with local Ollama / llama.cpp servers on 127.0.0.1 and user-configured HTTPS providers.
• Optional Termux OpenCode integration; 16 guarded tools with review-before-run approval.
• API keys and local service passwords are encrypted with Android Keystore AES-GCM.

PRIVACY AND DESIGN
• No ads, trackers or proprietary SDKs. English and Arabic (RTL), five themes plus Material You,
  responsive phone and tablet layouts.

Install Termux separately, open it once, then choose "Connect to Termux" in TFM.
```

### Arabic

**Short description:**
```
مدير ملفات Termux مع محرر أكواد وطرفية ومساعد ذكاء اصطناعي
```

**Full description:**
```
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
• دعم خوادم Ollama / llama.cpp المحلية ومزودي HTTPS الذين يعينهم المستخدم.
• تكامل اختياري مع OpenCode، و16 أداة محمية تتطلب الموافقة قبل التنفيذ.
• تشفير المفاتيح وكلمات المرور عبر Android Keystore AES-GCM.

الخصوصية والتصميم
• بدون إعلانات أو متتبعات أو حزم SDK تجارية. واجهة عربية وإنجليزية (RTL)، خمس سمات
  بالإضافة إلى Material You، وتصميم للهواتف والأجهزة اللوحية.

ثبّت Termux بشكل منفصل، وافتحه مرة واحدة، ثم اختر "الاتصال بـ Termux" داخل التطبيق.
```

## Asset checklist

| Asset | Requirement | Status |
|---|---|---|
| Icon | 512×512 PNG | Ready: `fastlane/metadata/android/en-US/images/icon.png` |
| Feature graphic | 1024×500 PNG | Ready: `fastlane/metadata/android/en-US/images/featureGraphic.png` |
| Screenshots | 4–8 portrait images, at least 480×800 (1080×1920 recommended) | **4 current v1.0.0 captures added** (Tools + AI assistant). Files/Editor/Terminal/OpenCode captures would strengthen the listing |
| Privacy policy URL | Public page | Ready (GitHub link above) |
| License URL | GPL-3.0 text | https://www.gnu.org/licenses/gpl-3.0.html |
| Contact email | Store-account email | Must be supplied by the developer |

Recommended screenshot set: Files home, code editor, terminal output, tools hub, AI assistant,
OpenCode tab. Remove private paths, API keys and account names before uploading.

## Platform steps

### APKPure (free)
1. Sign in / register at https://developer.apkpure.com (email or social login, verify email).
2. **Manage Apps → Add Application**; enter the package name and app name.
3. Fill app details: type App, category Tools, icon, content rating, privacy policy URL, short and
   full descriptions, screenshots and the 1024×500 banner.
4. **Manage Versions → Select Files**, upload the signed APK, wait for verification, then Upload.
5. Review usually takes up to 3 business days. Support: developer@apkpure.com

### Uptodown (free)
1. Register at https://en.uptodown.com/developers-console and confirm the email.
2. Create the organization profile (public name, contact email, 200×200 icon).
3. **Apps → Add new app**, upload the APK; the package name is read automatically.
4. Fill the listing: category, short description (≤70 chars), full description (≥50 words), icon,
   screenshots, 1024×500 featured image, PEGI 3, author name.
5. Under **License and distribution** select **GPL 3.0** and provide the source-code URL. Submit for
   review. Uptodown manually checks that the app has original value and a complete listing.

### APKMirror (no account, curated)
1. Open https://www.apkmirror.com/apk-upload/
2. Enter the public name, contact email and the "What's new" text, then upload the APK.
3. Every upload is manually reviewed. APKMirror's FAQ states that new apps without a proven track
   record and apps that are not unique are usually rejected, so expect a rejection until the app has
   more downloads and a store presence. Submitting does not hurt.

## Before submitting

- The included screenshots are current v1.0.0 captures. Adding Files, Editor, Terminal and OpenCode
  screens will make the listing stronger; stores may reject listings with too few or mismatched images.
- Be ready to explain the `MediaProjection` permission: screen capture is user-initiated and used
  only to attach a screenshot to an AI chat message (documented in `docs/PRIVACY.md`).
- `targetSdk` is intentionally 32 for Termux RUN_COMMAND compatibility. This is accepted by these
  three stores but is **not** eligible for Google Play's current target-API policy.
- Confirm the APK SHA-256 above after downloading from GitHub Releases.

## Recommended order

1. F-Droid (open-source audience, best fit) — submit a Request for Packaging at
   https://gitlab.com/fdroid/rfp/-/issues (GitLab account required).
2. IzzyOnDroid (F-Droid-compatible repo for GitHub releases).
3. APKPure, then Uptodown (free developer consoles).
4. APKMirror once the app has a track record.

After approval, add the store links to the README download section and to the GitHub repository
description so users can find the official listings.
