# Application screenshot guide

Seven current v1.0.0 captures (11 December 2026) are stored in both places:

- `docs/screenshots/` — README gallery and documentation.
- `fastlane/metadata/android/en-US/images/phoneScreenshots/` — store/F-Droid metadata (`1.jpg`–`7.jpg`).

| Store file | Docs file | Screen |
|---|---|---|
| `1.jpg` | `editor-python-2026-12-11.jpg` | Code editor with Python syntax highlighting |
| `2.jpg` | `files-disk-usage-2026-12-11.jpg` | File browser with the disk-usage analyzer |
| `3.jpg` | `terminal-sessions-2026-12-11.jpg` | Terminal with snippets, an error card and a completed run |
| `4.jpg` | `tools-hub-2026-12-11.jpg` | Tools hub with the workspace toolkit |
| `5.jpg` | `assistant-agent-2026-12-11.jpg` | AI assistant inspecting Termux with tool results |
| `6.jpg` | `assistant-chat-2026-12-11.jpg` | Assistant conversation with Google Gemini |
| `7.jpg` | `assistant-approval-2026-12-11.jpg` | Review-before-run Termux command approval |

Two older captures (`agent-workspace-legacy.jpg`, `agent-tool-review-legacy.jpg`) remain for historical reference only and are no longer linked from the README.

## Adding more screenshots

The only major screen still missing is the OpenCode tab with a safe demo session (no tokens, account
names or private chats).

Capture at 1080×1920 or similar, keep the phone aspect ratio, remove tokens, API keys, account names, personal chats, notifications and private paths, then:

- Add the image to `docs/screenshots/` with a descriptive name.
- Add it to `fastlane/metadata/android/en-US/images/phoneScreenshots/` as `8.jpg`.
- Update the README screenshot table and this file.

Do not use illustration SVGs as replacements for in-app screenshots without clearly labeling them as diagrams.
