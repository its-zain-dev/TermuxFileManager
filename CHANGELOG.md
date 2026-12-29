# Changelog

## 3.11.2

- Install, configure and start the SSH background agent from one screen. Paste a provider URL and optionally a model and key. Management controls are under Advanced.
- Detect models from compatible providers, complete /v1 URLs and create a project folder when the server starts in the home directory.
- Use Copy & links to select text and open web links from Codex and other SSH terminals.

## 3.11.1

- Add or close Codex, OpenCode and Antigravity tabs from the open tabs menu.
- Install and run the CLI on the selected SSH server or in Termux.
- Type directly into SSH terminal applications with touch, cursor keys and automatic resizing.
- Restore a missing Python background agent from the assistant.

## 3.11.0

- Fix SSH connections to servers offering only Ed25519 host keys on Android.
- Preserve existing RSA and ECDSA key preferences and reject changed host fingerprints.

## 3.1.0

- Follow agent progress and inspect tool activity in chat.
- Manage remote tasks and approvals over SSH.
- Use a compact header, consistent phone and tablet tabs, and content-sized code blocks.

## 3.0.0

- Direct a team of AI agents, work on a remote server over SSH, split tabs and preview changes from Android.
- Keep tablet text fields focused as the keyboard opens. The split layout now follows width and orientation.
- Outside a Git working tree, open the assistant’s recorded changes without running a project diff.
- Tap the entire labeled tab in the assistant. The selected section now has a visible background.
- Use one launcher resource for round and regular icons, with a PNG fallback for installers.
- Find settings by the description under each section and share CodeSkiff from About.
- See the Android gallery and Arabic project site. Release notes now include the signing certificate fingerprint.
- Upgrade from 2.1.0 with the existing package name and signing key. The new Android version code is 13.

## 2.1.0

- **CodeSkiff** is the new name of Termux File Manager. The Android package, signing identity, existing workspace paths and update channel are unchanged.
- Pin and split tabs, preview code, inspect symbols and Git diffs, and save project snapshots.
- Use Mission control for local team activity, queues and context. Run Remote Agent on an SSH host and reconnect to check progress.

- **Built-in Linux terminal**: The Terminal tab and the AI agent can now run commands in a bundled static bash 5.2 with Android system tools, or switch back to Termux from the Terminal tab or Settings > Workspace > Terminals. Built-in commands run in an app-private home folder; file tools, OpenCode, memory, workspace sync and image generation continue to use Termux.
- **Fixed AI agent path errors**: File tools now normalize `/` and `~/`/`$HOME` shorthand to the absolute Termux home path (`/data/data/com.termux/files/home`), and relative paths resolve against the selected session directory.
- **Valid shell working directory**: `run_shell` now always receives a non-empty absolute `workdir` (the selected session directory by default) instead of `/` or `~/`, and assistant prompts/tool descriptions instruct the model to use absolute Termux paths.
- Bumped app version to `2.1.0` / `versionCode 12` so v2.0.0 installations receive this as an in-app update.

## 2.0.0

- **Official v2 release**: Bumped the app to version `2.0.0` / `versionCode 11`.
- **Fixed slow AI responses being cut off**: Removed the whole-request and idle timeouts from streaming provider requests, so slow models can keep thinking and typing without the app stopping them mid-response with a timeout error.

## 1.1.0

- **Remote OpenCode servers**: The **OpenCode** tab and the **OpenCode** AI provider can now connect to an OpenCode server running on another machine. Configure a server URL and optional password from Settings or the OpenCode tab; the URL is validated (HTTPS required, plain HTTP only for loopback/SSH tunnels), probed before switching, and the password is stored encrypted with Android Keystore. Remote sessions omit the local Termux working directory, and the embedded WebView signs in to the server with HTTP Basic auth.
- **In-app GitHub updates**: TFM now checks GitHub Releases for newer signed builds (automatically at most every 12 hours, or on demand in Settings), shows release notes, downloads the APK with progress, verifies its SHA-256 checksum, package name, version code and signing certificate match the installed app, then hands it to Android's package installer so the update installs over the previous version while keeping files and settings. If Android requires "Install unknown apps" permission, TFM offers a shortcut to the system setting. Users can skip a version or review releases on GitHub.
- The release pipeline now records `VersionCode` in release notes so the updater can compare both version name and version code.
- Incremented app version to `1.1.0` / `versionCode 10`.

## 1.0.0

- **Complete Design System Overhaul**: Rebuilt theming with 5 curated developer themes (`System`, `Midnight Emerald`, `Obsidian AMOLED`, `Nordic Slate`, `Paper Daylight`), Android 12+ Material You dynamic color toggle, semantic color tokens, adaptive themed monochrome app icon, skeleton shimmer loading, ModalBottomSheets, and live status badges in navigation.
- **Next-Gen File Manager**: Added multi-tab folder browsing, full-text content search (`grep`) with regex & jump-to-line, file category filters, extension sorting, live Git branch badge, interactive storage meter & directory disk-usage analyzer, persistent Copy/Cut/Paste clipboard bar, built-in pinch-to-zoom image viewer, archive inspector/creator/extractor (ZIP & TAR.GZ with Zip-Slip protection), MD5/SHA-1/SHA-256 checksums, duplicate & symlink actions, starter file templates, and visual rwx permission matrix.
- **Developer Code Editor**: Rebuilt with zero-dependency syntax highlighting (Kotlin, Java, Python, JS/TS, JSON, XML/HTML, Bash, C/C++/Rust/Go, YAML/TOML, CSS, SQL, Markdown), smart debounced undo/redo (150 steps), find & replace (regex + case sensitive), coding symbol accessory bar, auto-indent, go-to-line, live Markdown preview, JSON formatter, unsaved changes diff preview, force-overwrite conflict resolution, and read-only paginated large-file viewer (> 256 KiB).
- **Enhanced Terminal & Tools Hub**: Added ANSI color rendering, customizable command snippets, searchable command history, one-tap "Ask AI" command debugging, session log export & clear, interactive Termux shell launcher, plus Git Toolkit, Network & Local Server tools, SHA-256 verified HTTPS downloads, and live enable/disable toggles on every assistant tool.
- **Upgraded AI Assistant & Local LLMs**: Added full pure-Compose Markdown rendering (tables, lists, task checklists, blockquotes, links, syntax-highlighted code blocks), 3 new assistant tools (`grep_files`, surgical `edit_file` with live diff previews, `git_log` — 16 tools total), slash-skill autocomplete, smart prompt starters, conversation Markdown export & clear, **Ollama / Local loopback API** provider for offline Termux LLMs, and foreground background-work progress & approval notifications.
- **Security & F-Droid Patch Compliance**: Encrypted OpenCode service passwords via Android Keystore AES-GCM (eliminating plaintext storage and purging password command rows), added explicit command review before OpenCode third-party apt repo setup, added collapsible return/control pill on fullscreen OpenCode tab, disabled AGP `DependencyInfoBlock` and `vcsInfo` for reproducible builds, updated `fastlane/` metadata (`en-US` and `ar` changelogs 6–9), added `fdroid/dev.itszain.termuxfilemanager.yml` & `docs/FDROID_RFP.md`, and wired automated `scripts/check_fdroid.py` verification into GitHub Actions CI.
- Incremented app version to `1.0.0` / `versionCode 9`.

## 0.6.1

- Fixed the OpenCode tab showing "Install OpenCode" again after every app restart; the verified install state (version, compatibility) is now persisted and restored instantly, and transient Termux slow-downs or errors no longer wipe a known-good install status.
- Fixed the long black/blank first open: the OpenCode WebView loads immediately from the persisted service URL and password, with a lightweight progress overlay instead of an empty black view, and the WebView is no longer recreated when status updates.
- Made the OpenCode tab dramatically faster and lighter: status and service/connection checks are batched into single shell round trips, install/update no longer block all other OpenCode operations (separate locks), verification is debounced, and connections are cached for 15 minutes and persisted so repeated sends cost no shell calls at all.
- Made the OpenCode tab fully immersive on phones and tablets: removed the app bar, bottom navigation/rail and the in-screen header and action rows, so the OpenCode UI now uses the entire screen (navigate away with system back).
- Fixed silent dismissal of OpenCode check errors; they now surface as a message dialog.

## 0.6.0

- Added a local **OpenCode (Termux)** AI provider that streams through the OpenCode HTTP/SSE API with persistent sessions, model defaults, image attachments and permission handling.
- Added a fifth **OpenCode** tab with setup, package checks, install/update/restart controls, one-time pairing and the official web UI in a cookie-enabled WebView.
- Added signed **bd-loser/opencode-bionic** apt repository installation after verifying whether a dpkg-owned OpenCode is already present; requires Android 10+ on arm64.
- Scoped cleartext network access to loopback only for the local OpenCode service.
- Incremented app version to 0.6.0 / versionCode 7.

## 0.5.0

- Added native ChatGPT function calling with a namespaced tool registry, durable call/result pairing and interruption recovery.
- Added 13 assistant tools, including authoritative app/model inspection and guarded file/project helpers.
- Fixed legacy actions embedded in prose or code fences; greetings cannot trigger tools that access Termux.
- Rebuilt the tools hub with searchable categories and editable assistant request drafts.
- Added tool request/result cards, persisted execution states and in-conversation approval controls.
- Replaced the shell-only auto-analysis toggle with automatic result handoff; execution approval remains separate.

## 0.4.1

- Resize the window for the keyboard, consume Scaffold insets once, and keep the tablet conversation full-height.
- Parse named SSE events and completed JSON Responses, retain server error details, and stop reading after completion.
- Exclude empty failed assistant messages from subsequent requests.

## 0.4.0

- Rebuilt the interface in Kotlin, Jetpack Compose and Material 3, with English/Arabic RTL, four themes and adaptive phone/tablet navigation.
- Added paginated file browsing, search, selection, favorites/recent places, sorting, list/grid layouts and batch conflict handling.
- Added an editor with drafts, undo/redo, search and protection against overwriting external changes.
- Moved conversations, sessions, commands and drafts to Room with transactional legacy import; moved preferences to DataStore while retaining Keystore compatibility.
- Added cancellable streamed provider requests, persistent command results and application-scoped assistant execution.
- Added official ChatGPT public-client sign-in with account selection, PKCE, validated identity, encrypted rotating tokens, plan model discovery and streamed Responses requests.
- Added automatic persistent local release signing, secure GitHub Secrets provisioning when authorized, and a publication check that rejects unsigned releases.
- Added filesystem, persistence, provider, OAuth and UI tests; retained Termux tools, skills, memory and screen capture.

## 0.3.0

- Added a single, understated AI Assistant entry point and persistent multi-chat UI.
- Added API configuration for Google Gemini, Anthropic, OpenAI, OpenRouter, Groq, Mistral AI, Cohere, DeepSeek, xAI, and Together AI.
- Added editable provider model IDs/endpoints, provider docs, model-list discovery where supported, HTTPS enforcement, connection test, and per-provider encrypted API keys backed by Android Keystore AES-GCM.
- Added local rate limiting with configurable per-provider daily request caps and minimum spacing; improved HTTP 401/403/429 messages and Retry-After reporting.
- Linked AI chats to named Termux working sessions and passed recent session output into prompts; added send-to-all-chats and send-to-all-terminal-workdirs flows with confirmation.
- Added review-before-run actions for shell code suggested by the assistant.
- Added explicit Android MediaProjection screen sharing with an ongoing notification; AI-requested screenshots require an app confirmation and Android system consent, then capture one frame after opening Termux.
- Added an optional auto-analysis loop that sends approved command output to the same AI chat for next-step diagnosis; suggested follow-up commands still require user approval.
- Added a screenshot-saved signal and timed capture path so a confirmed AI screenshot request can complete while the user is viewing Termux.
- Added terminal command/output popups, named working-directory sessions, TUI launching in Termux, app settings, and Midnight/AMOLED/Light themes.
- Added Termux runtime/package helpers and HTTPS downloads, preserved existing file browsing/editing and selected-text `RUN CODE ON TERMUX` functionality.
- Fixed Termux result callback integration to use the documented `RUN_COMMAND_PENDING_INTENT` extra and a mutable one-shot PendingIntent so Termux can return the command result.
- Incremented app version to 0.3.0 / versionCode 3.

## 0.2.0

- Added Android `PROCESS_TEXT` action labeled `RUN CODE ON TERMUX` for selected text in compatible apps, with preview and confirmation before execution.
- Added a Tools Center for Shell commands, working directories, packages/libraries, runtime inventory, diagnostics and archive operations.
- Added automatic launch commands for common programming-language extensions and custom runner fallback.
- Added terminal editor action (`nano` / `vi`) for larger files and increased the built-in UTF-8 editor limit to 256 KiB.
- Improved folder/search transitions and stale-result handling.
