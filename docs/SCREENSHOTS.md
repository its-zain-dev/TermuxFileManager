# Application screenshot guide

Current v1.0.0 captures (11 December 2026) are stored in both places:

- `docs/screenshots/` — README gallery and documentation.
- `fastlane/metadata/android/en-US/images/phoneScreenshots/` — store/F-Droid metadata (`1.jpg`–`4.jpg`).

| File | Screen |
|---|---|
| `tools-hub-2026-12-11.jpg` | Tools hub with the workspace toolkit |
| `assistant-agent-2026-12-11.jpg` | AI assistant inspecting Termux with tool results |
| `assistant-chat-2026-12-11.jpg` | Assistant conversation with Google Gemini |
| `assistant-approval-2026-12-11.jpg` | Review-before-run Termux command approval |

Two older captures (`agent-workspace-legacy.jpg`, `agent-tool-review-legacy.jpg`) remain for historical reference only and are no longer linked from the README.

## Adding more screenshots

A complete store listing should also show:

1. Files browser with real folders and files (no private paths).
2. Code editor with a harmless demo file.
3. Terminal with non-sensitive sample output.
4. OpenCode tab with a safe demo session, if configured.

Capture at 1080×1920 or similar, keep the phone aspect ratio, remove tokens, API keys, account names, personal chats, notifications and private paths, then:

- Add the image to `docs/screenshots/` with a descriptive name.
- Add it to `fastlane/metadata/android/en-US/images/phoneScreenshots/` as the next number (`5.jpg`, `6.jpg`, ...).
- Update the README screenshot table.

Do not use illustration SVGs as replacements for in-app screenshots without clearly labeling them as diagrams.
