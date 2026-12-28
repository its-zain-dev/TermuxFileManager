<div align="center">

<a href="https://github.com/its-zain-dev/TermuxFileManager/releases/latest">
  <img src="docs/assets/hero.svg" alt="Termux File Manager: Android file manager, code editor, Termux terminal and AI agent animated overview" width="100%" />
</a>

<h1>Termux File Manager</h1>

<p><strong>Your files, code, terminal and AI agent. One native Android workspace.</strong></p>

<p>
  <a href="https://github.com/its-zain-dev/TermuxFileManager/releases/latest"><strong>Download Android APK</strong></a>
  &nbsp; | &nbsp;
  <a href="https://its-zain-dev.github.io/TermuxFileManager/"><strong>Website</strong></a>
  &nbsp; | &nbsp;
  <a href="#install-on-android">Installation</a>
  &nbsp; | &nbsp;
  <a href="#screenshots">Screenshots</a>
  &nbsp; | &nbsp;
  <a href="#how-it-works">How it works</a>
  &nbsp; | &nbsp;
  <a href="docs/REMOTE_AGENT.md">Remote Agent · دليل الإعداد</a>
  &nbsp; | &nbsp;
  <a href="docs/WORKSPACE.md">Workspace · دليل مساحة التطوير</a>
  &nbsp; | &nbsp;
  <a href="docs/RELEASES.md">Release guide</a>
  &nbsp; | &nbsp;
  <a href="دليل-الاستخدام-عربي.md">الدليل العربي</a>
</p>

<p>
  <img alt="Android 6.0 and higher" src="https://img.shields.io/badge/Android-6.0%2B-63dbc6?style=flat-square" />
  <img alt="Kotlin and Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-9d9cff?style=flat-square" />
  <img alt="English and Arabic" src="https://img.shields.io/badge/Language-English%20%7C%20Arabic-6484b1?style=flat-square" />
  <img alt="Release APK only" src="https://img.shields.io/badge/Build-Signed%20Release-63dbc6?style=flat-square" />
</p>

</div>

> **Termux File Manager (TFM)** is a native, open-source Android file manager and developer workspace built for Termux. Browse files across tabs, edit syntax-highlighted code, run ANSI-colored shell commands, inspect archives, manage developer tools, and collaborate with local or cloud AI coding assistants — all without root. **Version 2.1.0** fixes AI agent path errors by normalizing `/` and `~/` to the absolute Termux home path and always passing a valid non-empty `workdir` to `run_shell`, on top of the v2.0.0 slow-AI timeout fix, the v1.1.0 **remote OpenCode servers** and **in-app GitHub updates**, and the v1.0.0 UI overhaul: multi-tab browsing, full-text `grep` content search, image viewer, archive inspector/creator/extractor, checksums, disk usage analyzer, syntax-highlighted editor, ANSI terminal, local **Ollama / llama.cpp** support, encrypted OpenCode integration, and F-Droid reproducible-build hardening.

---

## Explore the workspace

<img src="docs/assets/workspace-preview.svg" alt="Illustrated overview of TFM file browser, code editor, Termux terminal and AI agent; this is a conceptual vector diagram rather than an app screenshot" width="100%" />

*The vector panels above explain the workspace. Actual screenshots taken in the app are in the [screenshot gallery](#screenshots) below.*

<table>
  <tr>
    <td width="50%" valign="top">
      <img src="docs/assets/icon-folder.svg" alt="Files" width="30" />
      <h3>Files and folders</h3>
      Multi-tab list or grid browsing, breadcrumbs, Git branch detection, live storage meter, filename search and full-text content search (<code>grep</code>) with regex and jump-to-line. Includes category filters, extension sorting, persistent copy/cut/paste clipboard, image viewer, archive inspector/creator/extractor, MD5/SHA-1/SHA-256 checksums, disk-usage analyzer, symlinks and visual <code>rwx</code> permission matrix.
    </td>
    <td width="50%" valign="top">
      <img src="docs/assets/icon-code.svg" alt="Editor" width="30" />
      <h3>Code editor</h3>
      Syntax-highlighted UTF-8 editor for Kotlin, Java, Python, JS/TS, JSON, XML/HTML, Bash, C/C++/Rust/Go, YAML, CSS, SQL and Markdown. Features smart undo/redo, find &amp; replace, coding symbol accessory bar, auto-indent, go-to-line, JSON formatter, live Markdown preview, diff viewer, atomic fingerprint-guarded saves and paginated read-only viewing for large files.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <img src="docs/assets/icon-terminal.svg" alt="Terminal" width="30" />
      <h3>Termux terminal integration</h3>
      Named sessions, ANSI color rendering, customizable command snippets, searchable command history, review-before-run safety, interactive Termux shell launch, session log export and one-tap "Ask AI" debugging for failing commands.
    </td>
    <td valign="top">
      <img src="docs/assets/icon-spark.svg" alt="AI agent" width="30" />
      <h3>AI coding agent &amp; local LLMs</h3>
      Multi-conversation assistant with full Markdown rendering (tables, lists, syntax-highlighted code), guarded tools (including <code>grep_files</code>, surgical <code>edit_file</code> diffs and <code>git_log</code>), slash-skill autocomplete, foreground approval notifications, local loopback <strong>Ollama / llama.cpp</strong> support, ChatGPT OAuth and configurable HTTPS providers.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <img src="docs/assets/icon-tools.svg" alt="Developer tools" width="30" />
      <h3>Developer tools hub</h3>
      Searchable toolkit for Termux packages, Git workflows, Python/pip, npm, Cargo, Go, RubyGems, Composer, LuaRocks, local HTTP preview server, network diagnostics, SHA-256 verified HTTPS downloads, archives and live per-tool assistant toggles.
    </td>
    <td valign="top">
      <img src="docs/assets/icon-globe.svg" alt="Localization" width="30" />
      <h3>Designed for Android and F-Droid-ready</h3>
      Kotlin, Jetpack Compose and Material 3 with responsive phone/tablet layouts, English/Arabic RTL, 5 curated themes plus Android 12+ Material You dynamic colors, adaptive monochrome icon, zero trackers and F-Droid reproducible-build hardening (<code>DependencyInfoBlock</code> &amp; <code>vcsInfo</code> disabled).
    </td>
  </tr>
  <tr>
    <td colspan="2" valign="top">
      <img src="docs/assets/icon-terminal.svg" alt="OpenCode" width="30" />
      <h3>Local and remote OpenCode agent</h3>
      The official OpenCode agent can run inside Termux or on another machine. A dedicated <strong>OpenCode</strong> tab embeds the official web UI in the app with its native sessions, tools and model catalog, while the AI assistant can talk to the same service through its HTTP/SSE API. Remote servers are configured by URL and optional password (stored encrypted); HTTPS is required, with plain HTTP limited to loopback/SSH tunnels. Local installation from the signed Bionic apt package is optional, verified first, and requires Android 10+ on an arm64 device.
    </td>
  </tr>
</table>

## Screenshots

These **are real in-app captures from Termux File Manager v1.0.0**, taken on 11 December 2026. They show the code editor, file browser with disk-usage analysis, terminal, tools hub and the AI assistant with its review-before-run approval flow. An OpenCode capture can be added following [the screenshot guide](docs/SCREENSHOTS.md).

<table>
  <tr>
    <td width="50%" align="center" valign="top">
      <img src="docs/screenshots/editor-python-2026-12-11.jpg" alt="Termux File Manager v1.0.0 code editor showing Python syntax highlighting and the symbol toolbar" width="320" />
      <br />
      <strong>Code editor</strong><br />
      <sub>Syntax highlighting, run, search and formatting tools</sub>
    </td>
    <td width="50%" align="center" valign="top">
      <img src="docs/screenshots/files-disk-usage-2026-12-11.jpg" alt="Termux File Manager v1.0.0 file browser with the disk-usage analyzer open" width="320" />
      <br />
      <strong>Files and disk usage</strong><br />
      <sub>Browse Termux storage and see what takes space</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top" colspan="2">
      <img src="docs/screenshots/terminal-sessions-2026-12-11.jpg" alt="Termux File Manager v1.0.0 terminal with command snippets, an error card and a completed Python run" width="320" />
      <br />
      <strong>Terminal</strong><br />
      <sub>Snippets, command history and review-before-run actions</sub>
    </td>
  </tr>
</table>

<table>
  <tr>
    <td width="50%" align="center" valign="top">
      <img src="docs/screenshots/tools-hub-2026-12-11.jpg" alt="Termux File Manager v1.0.0 Tools hub with workspace toolkit, search and assistant tool toggles" width="320" />
      <br />
      <strong>Tools hub</strong><br />
      <sub>Workspace toolkit with 16 guarded assistant tools</sub>
    </td>
    <td width="50%" align="center" valign="top">
      <img src="docs/screenshots/assistant-agent-2026-12-11.jpg" alt="Termux File Manager v1.0.0 AI assistant inspecting the Termux environment with tool results" width="320" />
      <br />
      <strong>AI agent in Termux</strong><br />
      <sub>Tool calls, results and an environment summary</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center" valign="top">
      <img src="docs/screenshots/assistant-chat-2026-12-11.jpg" alt="Termux File Manager v1.0.0 AI assistant conversation with Google Gemini and a Termux session" width="320" />
      <br />
      <strong>Assistant conversation</strong><br />
      <sub>Google Gemini provider with a live Termux session</sub>
    </td>
    <td width="50%" align="center" valign="top">
      <img src="docs/screenshots/assistant-approval-2026-12-11.jpg" alt="Termux File Manager v1.0.0 review-before-run card for a termux-battery-status command" width="320" />
      <br />
      <strong>Review before run</strong><br />
      <sub>Every Termux command waits for explicit approval</sub>
    </td>
  </tr>
</table>

The illustrations elsewhere on this page are diagrams, not screenshots.

---

## <img src="docs/assets/icon-download.svg" alt="" width="26" /> Download Termux File Manager

**Official signed APK:** [GitHub Releases — latest Android download](https://github.com/its-zain-dev/TermuxFileManager/releases/latest)

> Store listings for APKPure, Uptodown and F-Droid are in preparation. Until they are live, GitHub
> Releases is the only official download. The exact artifact, checksum and store checklist are in the
> [store submission kit](docs/STORE_SUBMISSION.md).

The published release includes the signed Android APK, its `.sha256` checksum, the build number and change notes. Use the **APK in the Assets section**, not the automatically generated GitHub *Source code (zip/tar.gz)* archives; source archives are not installable Android applications.

| Requirement | Details |
| :--- | :--- |
| App | Android 6.0+ (API 23+) |
| Termux backend | Current Termux releases need Android 7.0+ |
| Root access | Not required |
| CPU architecture | Use the signed APK attached to the release; check release notes for build specifics |
| Storage | Managed through Termux and Android permissions |
| AI models | Optional; account, API key, provider availability and usage limits vary |
| Local OpenCode (optional) | Android 10+ (API 29+) on an arm64 (aarch64) device; installed from the in-app OpenCode tab |
| Remote OpenCode (optional) | Any device running TFM; OpenCode runs on another machine and is reached over HTTPS (or a loopback SSH tunnel) |
| Updates | Must be signed with the **same permanent key** as your installed version; Settings → App update checks GitHub Releases, verifies SHA-256 and signature, and installs over the previous app |

### Install on Android

<img src="docs/assets/install-flow.svg" alt="Animated four-stage installation diagram: get signed APK, install, connect Termux, use files and AI tools" width="100%" />

1. Open the [latest signed release](https://github.com/its-zain-dev/TermuxFileManager/releases/latest) on your phone or tablet. Expand **Assets** if the list is collapsed.
2. Download the file named like `Termux-File-Manager-v2.1.0-Android-signed.apk`. The name changes when a new version is published. Optionally download the matching `.apk.sha256` file.
3. Open the downloaded APK with Android's package installer. If Android blocks installation, allow **Install unknown apps** for the browser or file manager you are using. Revoke this permission afterward if desired.
4. Open Termux File Manager. If Termux is not installed, install it separately from an official source via [termux.dev](https://termux.dev/) and open Termux once.
5. In TFM, choose **Connect to Termux** and grant the Android permission to **Run commands in Termux environment**. Copy and run the setup command shown by TFM inside Termux; it configures external app access and required tools.
6. Restart Termux if the setup prompts you, return to TFM and select **Check connection**. File, terminal and developer operations can now use Termux with its own user permissions.
7. For Android shared storage, run `termux-setup-storage` in Termux and approve the system permission. Configure an AI provider from Settings if you want assistant features, or install the optional local OpenCode agent from the **OpenCode** tab.

**Important:** TFM cannot browse another Android app's private files or bypass Termux/Android sandbox rules. The app does not ship a full Termux Linux environment or an embedded interactive terminal emulator.

### Verify your APK download

In a terminal with `sha256sum`, keep the APK and its matching checksum file in the same folder and run:

```sh
sha256sum -c Termux-File-Manager-v2.1.0-Android-signed.apk.sha256
```

Replace `v2.1.0` with your downloaded version. A valid match prints `OK`. A checksum detects a damaged or modified download; installation trust also depends on downloading from the official repository and verifying the Android signing identity.

### Updating an existing installation

**In-app updates:** Open **Settings → App update** and tap **Check now** (TFM also checks GitHub Releases automatically at most once every 12 hours when it starts). When a newer signed release is available, review its notes and choose **Download & install**. The APK is downloaded with progress, verified against the release SHA-256 and the installed app's signing certificate, then handed to Android's package installer so it installs over the previous version while keeping your files, chats, providers and settings. If Android asks, allow **Install unknown apps** for Termux File Manager and return to the update prompt. You can skip a specific version or open the GitHub release instead.

Install a newer signed APK manually over your existing app **only when both use the same signing certificate**. The current release pipeline requires a permanent RSA-3072 signing identity in private GitHub Actions Secrets. Older unsigned APKs are not normally installable. Builds signed with a different key (including F-Droid builds) cannot update each other; back up application data before uninstalling a differently signed version. See [release and signing notes](docs/RELEASES.md).

---

## How it works

<img src="docs/assets/architecture.svg" alt="Animated architecture diagram showing Android Compose UI, action review, Termux RUN_COMMAND bridge, results, file bridge and AI providers" width="100%" />

TFM is an **Android front end** connected to a separate **Termux execution environment**. File operations and shell commands run with Termux's accessible permissions. The Android app sends requests through the supported Termux command integration and records results for use in the workspace. The filesystem bridge uses a versioned JSON protocol, rather than relying on an embedded privileged shell.

**Safety boundary:** Read-only agent tools may run directly. Shell execution and file-changing actions are reviewable and require approval by default unless you explicitly enable automatic execution. Canceled or interrupted actions are not silently replayed after a restart; a command already dispatched to Termux may still finish on its own.

### The AI agent loop

<img src="docs/assets/agent-flow.svg" alt="Animated AI agent workflow: user prompt, model planning, tool request, approval, Termux execution, result returned to model" width="100%" />

The assistant can inspect projects, list and read files, search code, propose guarded updates, look up information on the web and ask to execute reviewed commands. **Native ChatGPT Responses function calls** are paired by `call_id` and stored with their results; other configured providers retain a compatible text-action protocol. The current model identifier shown in app information is the configured request model ID, not a verification of a provider's internal model weights.

- **Teams and steering.** Open **Assistant → Agents** to start teammates from a list of assignments. You can also ask the leader to delegate from the conversation. Workers have private, initially empty folders and can message each other directly. The leader transfers inputs and outputs using `team_file`. Workers cannot use shell, custom scripts or MCP. Open a teammate’s chat to talk to it or send a steering note while it works. In **Settings → AI → Team and integrations**, set Team parallelism to 0 to remove the app’s team-size limit.
- **Planning, reviews and undo.** Enter a task and open Assistant options to draft an editable plan or choose a time budget. Longer budgets add independent review rounds and can incur additional model charges. Open Changes → Conversation to undo a local leader file edit if the contents have not changed since.
- **Remote Agent.** Configure a verified SSH target under AI settings to run a separate assistant and its workers on a Linux server. The server needs Python and a streaming Chat Completions model with tools. Optional browsing uses Playwright on the server or WebView in local mode. See the [setup guide](docs/REMOTE_AGENT.md).
- **Reusable tools.** Open **Tools → Custom assistant tools** to create, edit, or import a JSON definition. Definitions use `name`, `description`, `script`, and an optional `parameters` array. The script receives the listed parameters as positional arguments. Imported tools start disabled, and the assistant can request approval to install a new tool.
- **GitHub and MCP.** Enable Git and GitHub tools after running `pkg install git gh` and `gh auth login` in Termux. For MCP, enable it and add Streamable HTTP servers as a JSON array, such as `[{"name":"local","url":"http://127.0.0.1:8000/mcp"}]`. Use the token controls for servers that require authentication.
- **Search and recovery.** Use **Assistant → History → Search conversations** or ask the assistant to search past chats. Configure an OpenAI-compatible embeddings endpoint and model to add semantic search and detect similar failures and overlapping assignments. The assistant sends itself new directions when tool results repeat so it can try a different approach.
- **Budgets and configuration.** Set the thinking effort and token budgets in AI usage limits. The app accepts values such as 50,000, with the selected provider deciding supported limits. A daily request limit of 0 disables the app’s per-provider quota. Non-secret preferences are saved in `config.json` and mirrored to `~/.TFM-setting/config.json` when Termux is connected. Use **Sync workspace** to apply edits from the Termux copy.

<details>
<summary><strong>Supported AI services and authentication</strong></summary>

TFM supports configurable provider integrations for **OpenAI/ChatGPT, Google Gemini, Anthropic, OpenRouter, Groq, Mistral, Cohere, DeepSeek, xAI and Together AI**, plus **OpenCode** running locally inside Termux or on a remote server. You can select an editable model identifier and HTTPS endpoint with your own supported API credentials.

Where available in the app, **Continue with ChatGPT** uses a browser-based account sign-in/consent flow with PKCE. Authentication tokens are stored with Android Keystore-backed protection. ChatGPT plan access, availability, model catalogs, supported OAuth capabilities and usage limits depend on the signed-in account and service policies. ChatGPT subscription benefits are not interchangeable with separately billed API credits.

Provider requests transmit the conversation and any explicitly attached files/images to the selected remote endpoint. Review that provider's privacy and billing terms before connecting.

</details>

<details>
<summary><strong>Local OpenCode integration</strong></summary>

TFM can use **OpenCode** in Termux as both an AI provider in the assistant and a dedicated full-UI tab. OpenCode requires the signed **bd-loser/opencode-bionic** apt package because the upstream glibc builds do not run natively in Termux; the in-app setup checks for a dpkg-owned installation before installing or replacing anything, and it requires **Android 10 or newer on an arm64 device**.

The assistant talks to the local OpenCode HTTP/SSE API, so OpenCode keeps its own sessions, streaming, tools, permissions and model selection. The **OpenCode** tab embeds the official web UI and pairs with `opencode service` through a one-time sign-in link. Cleartext traffic is permitted only for loopback (`127.0.0.1` and `localhost`). With automatic execution enabled, tool permission prompts are approved once; otherwise they are rejected in the assistant and can be approved in the full OpenCode tab.

**Remote OpenCode server:** toggle **Remote server** in Settings → AI provider → OpenCode (or choose **Configure remote server** from the OpenCode tab) and enter the server URL and optional password. On the server start OpenCode with `opencode serve --hostname 0.0.0.0 --port 4096` (optionally set `OPENCODE_SERVER_PASSWORD` to require HTTP Basic authentication with username `opencode`). Serve it over HTTPS with a reverse proxy or Tailscale, or use an SSH tunnel to `localhost` for plain HTTP. TFM probes `GET /api/model/default` before switching, lists models from `GET /api/model`, omits the local Termux directory when creating remote sessions, and signs in the embedded WebView automatically. The password is stored encrypted with Android Keystore; disabling remote mode wipes it.

</details>

<details>
<summary><strong>Persistence and update compatibility</strong></summary>

TFM persists messages, named work sessions and command history in its app data. The Room database migration imports legacy v0.3 chat/session data transactionally. Preferences are kept in DataStore with compatibility for older settings, while existing AI keys remain protected by their historical Android Keystore identity. File operations are stored with completion or failure details so leaving the screen does not erase their history.

Existing Termux workspace files, including `~/.TFM-setting/Memory.md`, `instructions.md`, `config.json` and the older `system-propmet.md` spelling, retain their established names. Back up critical files and settings before major updates or uninstallations.

</details>

---

## Troubleshooting

| Problem | What to check |
| :--- | :--- |
| **APK won't install** | Confirm you downloaded `.apk` from **Assets**, allowed your file manager to install unknown apps, and have a supported Android version. |
| **"App not installed" during update** | The existing install may use a different signing certificate. Back up first; do not assume deleting the app preserves data. |
| **Termux not connected** | Open Termux once, grant TFM's command permission, run the setup command shown in TFM and restart Termux. |
| **Shared folders not accessible** | Run `termux-setup-storage` in Termux and approve Android storage permission. Android private app folders remain restricted. |
| **AI authentication or rate limit error** | Check selected provider, endpoint, API key or sign-in state, model availability, account quotas and provider error output. |
| **OpenCode fails to start or pair** | Confirm the device is Android 10+ on arm64 and Termux is connected. Use **Restart** in the OpenCode tab, then **Reconnect** to create a new one-time sign-in link. Installation may take several minutes. |
| **Remote OpenCode server is unreachable** | Confirm the URL uses HTTPS (plain HTTP is only allowed for `127.0.0.1`/`localhost` tunnels), the password matches `OPENCODE_SERVER_PASSWORD`, `opencode serve` is running, and the server is reachable from this device. Reconfigure or disable remote mode from the OpenCode tab. |
| **In-app update won't install** | Confirm the download came from this repository's GitHub Releases, allow **Install unknown apps** for Termux File Manager when prompted, and check that the existing app was installed from a GitHub release signed with the same key. F-Droid builds use a different signature and cannot be updated by the GitHub APK. |
| **Terminal command still running** | Review the session's command status. Stopping the assistant does not guarantee cancellation of an already dispatched Termux process. |
| **Release isn't available** | Look at [GitHub Actions](https://github.com/its-zain-dev/TermuxFileManager/actions/workflows/android.yml); publication requires a successful signed release build. |

## Build from source

Requirements: **JDK 17**, Android SDK Platform **35**, Python 3 and the Gradle wrapper provided in this repository. The application uses Kotlin/Compose with minimum SDK 23 and target SDK 32 (retained for Termux command compatibility).

```sh
git clone https://github.com/its-zain-dev/TermuxFileManager.git
cd TermuxFileManager
python3 -m unittest discover -s tests -v
./gradlew --no-daemon testReleaseUnitTest lintRelease assembleRelease
```

A plain Gradle Release build is **unsigned** unless the four supported signing environment variables are configured. Maintainers can use `python3 scripts/release.py --build` to create/reuse their private local signing identity. For automated publishing, the dedicated workflow requires a **previously provisioned permanent key** in GitHub Actions Secrets and verifies the signed APK before attaching it to a release. **Never commit `.signing/`, keystores or passwords.**

For test devices or emulators:

```sh
./gradlew --no-daemon connectedDebugAndroidTest
```

The project uses the Gradle 8.9 wrapper, Room, DataStore, OkHttp, and a Termux JSON file bridge. The codebase is organized into `core`, `data`, `features`, `ui` and `assets/file_bridge.py`. Android test artifacts are for validation; downloadable releases contain **Release APKs only**.

## Documentation and project links

| Resource | Link |
| :--- | :--- |
| Project website (features, screenshots, install guide) | [its-zain-dev.github.io/TermuxFileManager](https://its-zain-dev.github.io/TermuxFileManager/) |
| Latest signed APK and release notes | [GitHub Releases](https://github.com/its-zain-dev/TermuxFileManager/releases/latest) |
| All builds and previous releases | [Release history](https://github.com/its-zain-dev/TermuxFileManager/releases) |
| Installation and signing information | [Release guide](docs/RELEASES.md) |
| Feature history | [Changelog](CHANGELOG.md) |
| Arabic instructions | [دليل الاستخدام](دليل-الاستخدام-عربي.md) |
| Validation results | [Validation notes](docs/VALIDATION.md) |
| Capture new application screenshots | [Screenshot guide](docs/SCREENSHOTS.md) |
| Continuous integration | [GitHub Actions](https://github.com/its-zain-dev/TermuxFileManager/actions/workflows/android.yml) |

<div align="center">
  <a href="https://github.com/its-zain-dev/TermuxFileManager/releases/latest"><strong>Download Termux File Manager for Android</strong></a>
  <br />
  <sub>Native Android tooling for Termux · Open source · English and Arabic</sub>
</div>

## License and F-Droid preparation

Termux File Manager's original project code and artwork are licensed under **[GNU GPL v3 (GPL-3.0-only)](LICENSE)** unless otherwise noted. See [COPYRIGHT](COPYRIGHT) for third-party notices, [privacy information](docs/PRIVACY.md), the [F-Droid preparation checklist](docs/FDROID_SUBMISSION.md), and the [store submission kit](docs/STORE_SUBMISSION.md). Release builds from GitHub and F-Droid may use different signing keys and cannot update one another in-place.
