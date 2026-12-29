<div align="center">

<a href="https://github.com/its-zain-dev/TermuxFileManager/releases/latest">
  <img src="docs/assets/hero.svg" alt="CodeSkiff, an open-source Android coding workspace for local projects and remote agents" width="100%" />
</a>

<h1>CodeSkiff</h1>

<p><strong>Code on Android. Lead an AI team. Review the diff.</strong></p>

<p>
  <a href="https://github.com/its-zain-dev/TermuxFileManager/releases/latest"><strong>Download Android APK</strong></a>
  &nbsp; | &nbsp;
  <a href="https://its-zain-dev.github.io/TermuxFileManager/"><strong>Website</strong></a>
  &nbsp; | &nbsp;
  <a href="https://its-zain-dev.github.io/TermuxFileManager/ar/">الموقع بالعربية</a>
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

**CodeSkiff** is an open-source development workspace for Android. Edit code next to a terminal or live preview, run tests and review changes from your phone. Use it on your own, connect an AI model or direct a team of agents on your server.

> Previously **Termux File Manager**. The Android package, signing identity and settings folders stay the same. Install the signed APK over your existing GitHub installation. Keep the app installed to preserve your data.

<p dir="rtl" lang="ar">اكتب الكود وشغّل الاختبارات وراجع تغييرات فريقك على أندرويد. تقدر تشتغل على جهازك أو تربطه بخادمك عبر SSH. <a href="https://its-zain-dev.github.io/TermuxFileManager/ar/">تعرّف على CodeSkiff بالعربية</a>.</p>

## Try a task

Suppose a guest login crashes. Open the project and ask the assistant to *find the cause, propose a fix and test the guest path*. Open **Mission control** to see the team's activity and steer the investigation. Then open **Project studio → Git** to compare the diff with the original code.

| What you want to do | Where to start |
| --- | --- |
| Work across files | Pin tabs, split the screen and jump to files from the command palette with **Ctrl + Shift + P**. |
| Inspect a project | Index a folder, find symbols, search file contents and take a snapshot before changing code. |
| Write and test code | Use syntax highlighting, the foldable outline and optional suggestions. Preview HTML or Markdown and run tests in a terminal. |
| Direct a team | Choose a mode such as Plan or Swarm. Queue tasks, check usage and review tool requests. Workers can message teammates and use separate folders. |
| Leave a job running | Configure [Remote Agent](docs/REMOTE_AGENT.md) to run tools and model requests on your SSH server, then reconnect to check the results. |
| Choose your tools | Use a cloud provider, a local model endpoint or OpenCode. Connect MCP tools, import extensions or save terminal workflows. |

The [built-in Bash terminal](docs/BUILTIN_TERMINAL.md) works in app-private storage. Project files, package tools and the SSH bridge use a separate Termux installation. AI is optional. The [workspace guide](docs/WORKSPACE.md) covers setup, limits and what each feature sends to a provider.

## Screenshots

CodeSkiff 3.11.0 on Android. Tap a screen for the full image. The assistant example uses fictional data on a clean emulator.

<table>
  <tr>
    <td width="33%" align="center" valign="top">
      <a href="docs/screenshots/v3-assistant.jpg"><img src="docs/screenshots/v3-assistant.jpg" alt="CodeSkiff assistant showing a sample Kotlin fix for a guest login" width="268" /></a><br />
      <strong>Assistant</strong>
    </td>
    <td width="33%" align="center" valign="top">
      <a href="docs/screenshots/v3-studio.jpg"><img src="docs/screenshots/v3-studio.jpg" alt="Project tools for searching code, snapshots and Git" width="268" /></a><br />
      <strong>Project studio</strong>
    </td>
    <td width="33%" align="center" valign="top">
      <a href="docs/screenshots/v3-mission.jpg"><img src="docs/screenshots/v3-mission.jpg" alt="Activity and tasks in Mission control" width="268" /></a><br />
      <strong>Mission control</strong>
    </td>
  </tr>
  <tr>
    <td width="33%" align="center" valign="top">
      <a href="docs/screenshots/v3-terminal.jpg"><img src="docs/screenshots/v3-terminal.jpg" alt="Android terminal with controls for commands and sessions" width="268" /></a><br />
      <strong>Terminal</strong>
    </td>
    <td width="33%" align="center" valign="top">
      <a href="docs/screenshots/v3-tools.jpg"><img src="docs/screenshots/v3-tools.jpg" alt="Tools available in the workspace" width="268" /></a><br />
      <strong>Tools</strong>
    </td>
    <td width="33%" align="center" valign="top">
      <a href="docs/screenshots/v3-palette.jpg"><img src="docs/screenshots/v3-palette.jpg" alt="Command palette for opening files and splitting panes" width="268" /></a><br />
      <strong>Command palette</strong>
    </td>
  </tr>
</table>

[Appearance settings](docs/screenshots/v3-appearance.jpg) · [How we capture these screens](docs/SCREENSHOTS.md)

## <img src="docs/assets/icon-download.svg" alt="" width="26" /> Download CodeSkiff

**Official signed APK:** [GitHub Releases — latest Android download](https://github.com/its-zain-dev/TermuxFileManager/releases/latest)

> Store listings for APKPure, Uptodown and F-Droid are in preparation. Until they are live, GitHub
> Releases is the only official download. The earlier Termux File Manager build is documented in the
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
| Remote OpenCode (optional) | Any device running CodeSkiff; OpenCode runs on another machine and is reached over HTTPS (or a loopback SSH tunnel) |
| Updates | Must be signed with the **same permanent key** as your installed version; Settings → App update checks GitHub Releases, verifies SHA-256 and signature, and installs over the previous app |

### Install on Android

<img src="docs/assets/install-flow.svg" alt="Animated four-stage installation diagram: get signed APK, install, connect Termux, use files and AI tools" width="100%" />

1. Open the [latest signed release](https://github.com/its-zain-dev/TermuxFileManager/releases/latest) on your phone or tablet. Expand **Assets** if the list is collapsed.
2. Download the file named like `CodeSkiff-v3.11.0-Android-signed.apk`. The name changes when a new version is published. Optionally download the matching `.apk.sha256` file.
3. Open the downloaded APK with Android's package installer. If Android blocks installation, allow **Install unknown apps** for the browser or file manager you are using. Revoke this permission afterward if desired.
4. Open CodeSkiff. If Termux is not installed, install it separately from an official source via [termux.dev](https://termux.dev/) and open Termux once.
5. In CodeSkiff, choose **Connect to Termux** and grant the Android permission to **Run commands in Termux environment**. Copy and run the setup command shown by CodeSkiff inside Termux; it configures external app access and required tools.
6. Restart Termux if the setup prompts you, return to CodeSkiff and select **Check connection**. File, terminal and developer operations can now use Termux with its own user permissions.
7. For Android shared storage, run `termux-setup-storage` in Termux and approve the system permission. Configure an AI provider from Settings if you want assistant features, or install the optional local OpenCode agent from the **OpenCode** tab.

**Important:** CodeSkiff cannot browse another Android app's private files or bypass Termux/Android sandbox rules. The app does not ship a full Termux Linux environment or an embedded interactive terminal emulator.

### Verify your APK download

In a terminal with `sha256sum`, keep the APK and its matching checksum file in the same folder and run:

```sh
sha256sum -c CodeSkiff-v3.11.0-Android-signed.apk.sha256
```

Replace `v3.11.0` with your downloaded version. A valid match prints `OK`. A checksum detects a damaged or modified download; installation trust also depends on downloading from the official repository and verifying the Android signing identity.

### Updating an existing installation

Upgrading from an earlier version? Open **Settings → App update** to get CodeSkiff 3.11.0. Keep Play Protect on. See the [installation and verification guide](docs/RELEASES.md) for signing checks.

**In-app updates:** Open **Settings → App update** and tap **Check now** (CodeSkiff also checks GitHub Releases automatically at most once every 12 hours when it starts). When a newer signed release is available, review its notes and choose **Download & install**. The APK is downloaded with progress, verified against the release SHA-256 and the installed app's signing certificate, then handed to Android's package installer so it installs over the previous version while keeping your files, chats, providers and settings. If Android asks, allow **Install unknown apps** for CodeSkiff and return to the update prompt. You can skip a specific version or open the GitHub release instead.

Install a newer signed APK manually over your existing app **only when both use the same signing certificate**. The current release pipeline requires a permanent RSA-3072 signing identity in private GitHub Actions Secrets. Older unsigned APKs are not normally installable. Builds signed with a different key (including F-Droid builds) cannot update each other; back up application data before uninstalling a differently signed version. See [release and signing notes](docs/RELEASES.md).

---

## How it works

<img src="docs/assets/architecture.svg" alt="Animated architecture diagram showing Android Compose UI, action review, Termux RUN_COMMAND bridge, results, file bridge and AI providers" width="100%" />

CodeSkiff runs built-in commands inside its Android sandbox. It connects to **Termux** for file operations and commands that require the Termux environment. The Android app sends requests through the supported Termux command integration and records results for use in the workspace. The filesystem bridge uses a versioned JSON protocol, rather than relying on an embedded privileged shell.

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

CodeSkiff supports configurable provider integrations for **OpenAI/ChatGPT, Google Gemini, Anthropic, OpenRouter, Groq, Mistral, Cohere, DeepSeek, xAI and Together AI**, plus **OpenCode** running locally inside Termux or on a remote server. You can select an editable model identifier and HTTPS endpoint with your own supported API credentials.

Where available in the app, **Continue with ChatGPT** uses a browser-based account sign-in/consent flow with PKCE. Authentication tokens are stored with Android Keystore-backed protection. ChatGPT plan access, availability, model catalogs, supported OAuth capabilities and usage limits depend on the signed-in account and service policies. ChatGPT subscription benefits are not interchangeable with separately billed API credits.

**Organization access during ChatGPT sign-in**

If OpenAI shows `3p_delegated_access_policy_denied`, ask your organization administrator to review **Global Admin Console → External access → All Open Source Software (OSS) → Use ChatGPT plan**, along with the plan, workspace and CodeSkiff permissions. If the browser stays on the error page, cancel the pending sign-in in CodeSkiff. Retry after access is granted. If the restriction looks unexpected, share the request ID privately with [OpenAI Support](https://help.openai.com/).

Provider requests transmit the conversation and any explicitly attached files/images to the selected remote endpoint. Review that provider's privacy and billing terms before connecting.

</details>

<details>
<summary><strong>Local OpenCode integration</strong></summary>

For **Codex**, **OpenCode** or **Antigravity** (`agy`), open **Terminal**, select the tool and review the destination. Check **Install before running** on first use. The local shortcuts open Termux. SSH shortcuts open a new interactive session on the selected server. See [terminal setup](docs/BUILTIN_TERMINAL.md).

CodeSkiff can use **OpenCode** in Termux as both an AI provider in the assistant and a dedicated full-UI tab. The local setup uses the native Termux package through `pkg install opencode` and checks for a dpkg-owned installation. The embedded web UI requires **Android 10 or newer on an arm64 device**.

The assistant talks to the local OpenCode HTTP/SSE API, so OpenCode keeps its own sessions, streaming, tools, permissions and model selection. The **OpenCode** tab embeds the official web UI and pairs with `opencode service` through a one-time sign-in link. Cleartext traffic is permitted only for loopback (`127.0.0.1` and `localhost`). With automatic execution enabled, tool permission prompts are approved once; otherwise they are rejected in the assistant and can be approved in the full OpenCode tab.

**Remote OpenCode server:** toggle **Remote server** in Settings → AI provider → OpenCode (or choose **Configure remote server** from the OpenCode tab) and enter the server URL and optional password. On the server start OpenCode with `opencode serve --hostname 0.0.0.0 --port 4096` (optionally set `OPENCODE_SERVER_PASSWORD` to require HTTP Basic authentication with username `opencode`). Serve it over HTTPS with a reverse proxy or Tailscale, or use an SSH tunnel to `localhost` for plain HTTP. CodeSkiff probes `GET /api/model/default` before switching, lists models from `GET /api/model`, omits the local Termux directory when creating remote sessions, and signs in the embedded WebView automatically. The password is stored encrypted with Android Keystore; disabling remote mode wipes it.

</details>

<details>
<summary><strong>Persistence and update compatibility</strong></summary>

CodeSkiff persists messages, named work sessions and command history in its app data. The Room database migration imports legacy v0.3 chat/session data transactionally. Preferences are kept in DataStore with compatibility for older settings, while existing AI keys remain protected by their historical Android Keystore identity. File operations are stored with completion or failure details so leaving the screen does not erase their history.

Existing Termux workspace files, including `~/.TFM-setting/Memory.md`, `instructions.md`, `config.json` and the older `system-propmet.md` spelling, retain their established names. Back up critical files and settings before major updates or uninstallations.

</details>

---

## Troubleshooting

| Problem | What to check |
| :--- | :--- |
| **APK won't install** | Confirm you downloaded `.apk` from **Assets**, allowed your file manager to install unknown apps, and have a supported Android version. |
| **"App not installed" during update** | The existing install may use a different signing certificate. Back up first; do not assume deleting the app preserves data. |
| **Termux not connected** | Open Termux once, grant CodeSkiff's command permission, run the setup command shown in CodeSkiff and restart Termux. |
| **Shared folders not accessible** | Run `termux-setup-storage` in Termux and approve Android storage permission. Android private app folders remain restricted. |
| **AI authentication or rate limit error** | Check selected provider, endpoint, API key or sign-in state, model availability, account quotas and provider error output. |
| **OpenCode fails to start or pair** | Confirm the device is Android 10+ on arm64 and Termux is connected. Use **Restart** in the OpenCode tab, then **Reconnect** to create a new one-time sign-in link. Installation may take several minutes. |
| **Remote OpenCode server is unreachable** | Confirm the URL uses HTTPS (plain HTTP is only allowed for `127.0.0.1`/`localhost` tunnels), the password matches `OPENCODE_SERVER_PASSWORD`, `opencode serve` is running, and the server is reachable from this device. Reconfigure or disable remote mode from the OpenCode tab. |
| **In-app update won't install** | Confirm the download came from this repository's GitHub Releases, allow **Install unknown apps** for CodeSkiff when prompted, and check that the existing app was installed from a GitHub release signed with the same key. F-Droid builds use a different signature and cannot be updated by the GitHub APK. |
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

## Share CodeSkiff

Use **Settings → About → Share CodeSkiff** to send a link to the project. The Android share sheet contains a short description and the public project URL. It leaves your files, account details and conversations on your device.

For an article or demo, [download the press kit](https://its-zain-dev.github.io/TermuxFileManager/CodeSkiff-press-kit.zip) or read the [English and Arabic announcements](docs/PRESS.md). Use the [Android screenshots](docs/SCREENSHOTS.md), [English artwork](fastlane/metadata/android/en-US/images/featureGraphic.png) or [Arabic artwork](fastlane/metadata/android/ar/images/featureGraphic.png). Link to [the latest signed release](https://github.com/its-zain-dev/TermuxFileManager/releases/latest) so readers can check its signature and checksum.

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
  <a href="https://github.com/its-zain-dev/TermuxFileManager/releases/latest"><strong>Download CodeSkiff for Android</strong></a>
  <br />
  <sub>Native Android tooling for Termux · Open source · English and Arabic</sub>
</div>

## License and F-Droid preparation

CodeSkiff's original project code and artwork are licensed under **[GNU GPL v3 (GPL-3.0-only)](LICENSE)** unless otherwise noted. See [COPYRIGHT](COPYRIGHT) for third-party notices, [privacy information](docs/PRIVACY.md), the [F-Droid preparation checklist](docs/FDROID_SUBMISSION.md), and the [store submission kit](docs/STORE_SUBMISSION.md). Release builds from GitHub and F-Droid may use different signing keys and cannot update one another in-place.
