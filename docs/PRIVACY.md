# Privacy Policy — CodeSkiff

**Effective date:** 17 December 2026
**Applies to:** `dev.itszain.termuxfilemanager` (CodeSkiff), version 2.1.0
(versionCode 12), and the corresponding open-source repository.

CodeSkiff, previously Termux File Manager, is an Android development workspace.
The developer operates no backend service and does not receive your files, terminal output, prompts,
API keys, or usage data.

## 1. Summary

| Question | Answer |
|---|---|
| Does the developer collect personal data? | **No.** There are no accounts, analytics, advertising, crash reporting, or telemetry. |
| Is data sent off the device? | Only when **you explicitly use an optional network feature**: an AI provider, web research, a skill import, or the optional OpenCode setup. The request goes directly to the endpoint you chose. |
| Is data encrypted? | API keys, OAuth tokens, and local service passwords are encrypted at rest with Android Keystore AES-GCM. Remote traffic uses HTTPS; cleartext HTTP is limited to `127.0.0.1` / `localhost`. |
| Can I delete my data? | Yes. Clear chat and terminal history, remove API keys, sign out of ChatGPT, or uninstall the app. The developer holds no server-side copy. |

## 2. Data processed on your device

CodeSkiff can run Bash in its own private folder. It accesses Termux files and runs Termux commands only after you grant the Android Termux command
permission and complete setup. The following data is processed and stored locally on the device or
inside your Termux environment:

- File names, paths, contents, searches, archive listings, checksums, and disk-usage results.
- Edited files, editor drafts, terminal commands and output, command snippets, and local history.
- App settings, themes, workspace preferences, model choices, and local chat history.
- Provider API keys, ChatGPT OAuth tokens, and local OpenCode service passwords (encrypted at rest).
- Screenshots you explicitly capture with Android's screen-capture consent and attach to a message.

The developer does not have remote access to any of this data.

## 3. Network features and third parties

All AI features are optional. The file manager, code editor, archive tools, terminal workspace, and
local diagnostics work completely offline.

- **Local loopback AI (Ollama / llama.cpp / OpenCode):** when configured against `127.0.0.1` or
  `localhost`, requests stay on the device's loopback interface. Cleartext HTTP is permitted only for
  those loopback hosts; all remote hosts must use HTTPS.
- **Optional remote OpenCode server:** if you configure a remote OpenCode server URL (over HTTPS, or
  plain HTTP only on loopback/an SSH tunnel), CodeSkiff sends your prompts, attached files and OpenCode web
  UI traffic directly to that server. The server address and optional password are stored on your
  device (the password encrypted via Android Keystore). The developer does not operate or receive
  traffic from that server.
- **Optional GitHub update checks:** CodeSkiff periodically requests the public GitHub Releases API for
  this repository to compare the latest release version with the installed app. A newer APK is
  downloaded from GitHub Releases only after you start the update; the download is verified against
  its SHA-256 checksum and signing certificate before Android installs it over the app.
- **Optional cloud AI providers:** when you explicitly send a prompt, CodeSkiff transmits the prompt,
  the necessary conversation history, and any images or tool results you explicitly attach to the
  HTTPS endpoint of the provider you configured. Providers may include Gemini, Anthropic, OpenAI,
  OpenRouter, Groq, Mistral, Cohere, DeepSeek, xAI, Together, or ChatGPT OAuth. Each provider
  processes that data under its own privacy policy and terms.
- **Optional embeddings:** the configured endpoint receives conversation search queries and excerpts,
  team assignments, and short descriptions of failed tool calls. Clearing the endpoint and model
  disables embeddings.
- **Optional MCP and GitHub tools:** MCP sends tool names and arguments to the server you configure.
  GitHub operations use the `gh` account signed in through Termux and send requests to GitHub.
  Integration access tokens entered in CodeSkiff are kept in Android Keystore-backed storage.
- **Optional web research, skill imports, and OpenCode repository setup:** these contact external
  HTTPS services only when you explicitly start the action and, where applicable, review the exact
  command or URL first.

The developer does not operate an intermediary server, does not receive these requests, and does not
sell or share data.

## 4. Permissions and why they are requested

| Permission | Purpose |
|---|---|
| `INTERNET` | Optional AI providers, web research, skill imports, and downloads. Core offline features do not require it. |
| `com.termux.permission.RUN_COMMAND` | Core integration: browse Termux files and run commands in the Termux environment. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` | Keep long-running workspace tasks (downloads, installs, AI requests) alive and visible. |
| `FOREGROUND_SERVICE_MEDIA_PROJECTION` | User-initiated screen capture, used only to attach a screenshot to a message. |
| `ACCESS_NETWORK_STATE` | Detects when an interrupted online assistant request can resume. |
| `WAKE_LOCK` | Keeps the CPU available during assistant work with the screen off. |
| `POST_NOTIFICATIONS` | Show foreground-task and screen-capture notifications on Android 13+. |
| `REQUEST_INSTALL_PACKAGES` | Install a downloaded, checksum- and signature-verified GitHub update over this app when you start an update (Android 8+ "Install unknown apps" permission). |

CodeSkiff does not request location, contacts, SMS, call logs, camera, microphone, or broad shared-storage
permissions. Shared storage is accessed through Termux after you run `termux-setup-storage`.

## 5. Data retention and deletion

- Local files, settings, history, drafts, and keys remain on your device until you delete them.
- In **Settings** you can clear chat history, clear terminal history, remove saved API keys, sign out
  of ChatGPT, disable background notifications, and change or remove provider configurations.
- Uninstalling CodeSkiff removes its app-private data. Files you created in Termux or shared storage are
  yours and are not removed by uninstalling the app.
- The developer has no server-side data to retain or delete.
- Data already sent to a third-party AI provider is governed by that provider's retention and
  deletion policy; use the provider's controls to delete it.

## 6. Security

- API keys, OAuth tokens, and local service passwords are encrypted with a non-exportable Android
  Keystore AES-GCM key.
- Internal commands that retrieve pairing tokens or service passwords are purged from local command
  history.
- Remote connections require HTTPS. Cleartext HTTP is restricted to loopback addresses for optional
  local AI services.
- Android backup is disabled (`android:allowBackup="false"`), so app-private data is not copied into
  cloud backups by the operating system.
- Archive extraction validates member paths to block path traversal (Zip Slip) and malicious symlink
  entries.

No method of storage or transmission is completely secure, but CodeSkiff minimizes what leaves the device
and encrypts the sensitive values it stores.

## 7. Analytics, advertising, and tracking

CodeSkiff contains no Google Play Services, Firebase, Crashlytics, advertising SDKs, telemetry, or
third-party analytics. The release build disables Google's `DependencyInfoBlock` and Git `vcsInfo`
metadata to keep the APK auditable.

## 8. Children

CodeSkiff is a developer tool intended for technical users and is not directed to children under 13 (or the
minimum age required in your region). The developer does not knowingly collect personal data from
children. Because the app has no accounts or developer-operated servers, no such data is received.

## 9. International transfers

The developer does not transfer data internationally because the developer receives no data. When you
choose a cloud AI provider, your request travels directly from your device to that provider, which
may process it in other countries under its own policy.

## 10. Changes to this policy

This policy may be updated when the app's data practices change. The effective date at the top will
be revised, and the current version is always available in the repository at
`docs/PRIVACY.md`. Material changes will also be noted in the release notes.

## 11. Contact

- Source code and issue tracker: https://github.com/its-zain-dev/TermuxFileManager
- Privacy questions: https://github.com/its-zain-dev/TermuxFileManager/issues

### Remote Agent, browser and file history

Remote Agent is optional. The phone uses Termux OpenSSH with an existing verified host and key, sends task instructions and decisions, and polls the selected server for responses and team state. SSH command results pass through the app command database and are removed after consumption. Interrupted transfers may leave local records. The server stores agent conversations, workspaces, pending approvals and runtime logs under `~/.tfm-agent`. Its configured model endpoint receives the server's prompts, peer messages and tool results. Switch off remote mode to return to local chats. Stop active remote work separately before removing server data.

Browser actions can send page text and controls to the model. Device browsing uses the app WebView profile, which can retain website data. Server browsing uses a temporary Playwright context. Avoid authenticated or sensitive sessions. The private worker folders are separate from the project. The leader can transfer files and inspect reports. Local file revision contents are stored in app-private no-backup storage until restored or the corresponding chat is cleared or deleted. Deleting a worker chat removes its local private folder.

### Project studio and workspaces

Local project indexes store paths, symbol names and file metadata. Manual snapshots may include sensitive file contents despite exclusions. These files remain under `~/.TFM-setting/history` in Termux independently of app or chat deletion. Layouts include open paths. Imported extension definitions and saved workflows may contain commands. Keep secrets out of these settings. Scheduled prompts and usage metadata are stored locally.

Optional semantic ranking sends a query and up to 150 symbol names to the configured embedding endpoint after confirmation. Editor completions can send the surrounding source to the selected model. Swarm and Autonomous reviews can send the task, recent evidence and draft to the model again. Live URL previews contact the chosen website and can retain WebView state. Offline code previews block network loads and default to scripts disabled. Opening a remote text file transfers its contents to the phone through Termux.
