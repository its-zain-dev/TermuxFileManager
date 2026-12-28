#!/usr/bin/env python3
"""Fetch public GitHub repo + latest release data into the static site.

Runs during the Pages deploy (and on a schedule / release / star events) so
visitors read a same-origin JSON snapshot instead of depending on the
rate-limited public GitHub API. If a request fails the existing snapshot is
kept, so a deploy never breaks because of a transient API error.
"""
import json
import os
import re
import sys
import tempfile
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

REPO = os.environ.get("GITHUB_REPOSITORY", "its-zain-dev/TermuxFileManager").strip("/")
API = "https://api.github.com/repos/" + REPO


def fetch(path, token):
    headers = {"Accept": "application/vnd.github+json", "User-Agent": "tfm-website-data"}
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(API + path, headers=headers)
    with urllib.request.urlopen(req, timeout=20) as resp:
        return json.load(resp)


def main():
    out = Path(sys.argv[1] if len(sys.argv) > 1 else "website/assets/github-data.json")
    token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN") or ""

    data = {}
    if out.exists():
        try:
            loaded = json.loads(out.read_text(encoding="utf-8"))
            if isinstance(loaded, dict):
                data = loaded
        except (OSError, ValueError):
            data = {}

    changed = False

    try:
        repo = fetch("", token)
        if isinstance(repo.get("stargazers_count"), int):
            data["stars"] = repo["stargazers_count"]
            changed = True
    except Exception as exc:  # noqa: BLE001 - keep the existing snapshot
        print(f"warning: repo request failed ({exc}); keeping existing stars", file=sys.stderr)

    try:
        rel = fetch("/releases/latest", token)
        assets = rel.get("assets") or []
        apks = [a for a in assets if str(a.get("name", "")).lower().endswith(".apk")]
        apk = apks[0] if apks else None
        data["downloads"] = sum(int(a.get("download_count") or 0) for a in assets)
        match = re.search(r"(\d+\.\d+\.\d+)", str(rel.get("tag_name") or ""))
        if match:
            data["version"] = "v" + match.group(1)
        if apk:
            data["apk_name"] = apk.get("name")
            data["apk_size"] = apk.get("size")
            data["apk_url"] = apk.get("browser_download_url")
            data.pop("apk_sha256", None)
            digest = str(apk.get("digest") or "")
            if digest.startswith("sha256:"):
                data["apk_sha256"] = digest[7:]
        changed = True
    except Exception as exc:  # noqa: BLE001 - keep the existing snapshot
        print(f"warning: release request failed ({exc}); keeping existing release data", file=sys.stderr)

    data["repo"] = REPO
    if changed:
        data["updated_at"] = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

    if not data.get("version"):
        print("error: no existing snapshot and the GitHub API is unavailable", file=sys.stderr)
        return 1

    ordered = {
        key: data[key]
        for key in (
            "repo",
            "updated_at",
            "stars",
            "downloads",
            "version",
            "apk_name",
            "apk_size",
            "apk_url",
            "apk_sha256",
        )
        if key in data
    }

    out.parent.mkdir(parents=True, exist_ok=True)
    fd, tmp = tempfile.mkstemp(dir=str(out.parent), prefix=out.name + ".", suffix=".tmp")
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as fh:
            json.dump(ordered, fh, indent=2)
            fh.write("\n")
        os.chmod(tmp, 0o644)
        os.replace(tmp, out)
    except Exception:
        try:
            os.unlink(tmp)
        except OSError:
            pass
        raise

    print(
        f"Wrote {out}: stars={ordered.get('stars')} downloads={ordered.get('downloads')} "
        f"version={ordered.get('version')}"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
