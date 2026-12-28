#!/usr/bin/env python3
"""Validate store metadata against the project submission template.

Dependency-free. Run from the repository root (or anywhere):

    python3 scripts/check_store_metadata.py

Checks the Fastlane field limits, changelog, graphics, privacy policy, frozen
artifact manifest, and the F-Droid recipe. CI runs the same command.
"""
from __future__ import annotations

import json
import re
import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
META = ROOT / "fastlane" / "metadata" / "android"
LOCALES = ("en-US", "ar")
MIN_SCREENSHOTS = 4
MAX_SCREENSHOTS = 8
MIN_SCREENSHOT_WIDTH = 480
MIN_SCREENSHOT_HEIGHT = 800

failures: list[str] = []
checks = 0


def check(name: str, condition: bool, detail: str = "") -> None:
    global checks
    checks += 1
    status = "PASS" if condition else "FAIL"
    suffix = f" — {detail}" if detail else ""
    print(f"[{status}] {name}{suffix}")
    if not condition:
        failures.append(name)


def read_app_identity() -> tuple[int, str, str | None]:
    candidates = sorted((ROOT / "app").glob("build.gradle*"))
    if not candidates:
        raise SystemExit("app/build.gradle not found")
    text = candidates[0].read_text(encoding="utf-8")
    code = re.search(r"versionCode\s+(\d+)", text)
    name = re.search(r"versionName\s+['\"]([^'\"]+)['\"]", text)
    app_id = re.search(r"applicationId\s+['\"]([^'\"]+)['\"]", text)
    if not code or not name:
        raise SystemExit("versionCode/versionName not found in app/build.gradle")
    return int(code.group(1)), name.group(1), app_id.group(1) if app_id else None


def image_size(path: Path) -> tuple[int, int]:
    data = path.read_bytes()
    if data[:8] == b"\x89PNG\r\n\x1a\n":
        return struct.unpack(">II", data[16:24])
    if data[:2] == b"\xff\xd8":
        sof_markers = {
            0xC0, 0xC1, 0xC2, 0xC3, 0xC5, 0xC6, 0xC7,
            0xC9, 0xCA, 0xCB, 0xCD, 0xCE, 0xCF,
        }
        i = 2
        while i < len(data) - 1:
            if data[i] != 0xFF:
                i += 1
                continue
            marker = data[i + 1]
            if marker == 0xFF:
                i += 1
                continue
            if marker in (0xD8, 0xD9) or 0xD0 <= marker <= 0xD7:
                i += 2
                continue
            if i + 4 > len(data):
                break
            length = int.from_bytes(data[i + 2:i + 4], "big")
            if marker in sof_markers:
                height = int.from_bytes(data[i + 5:i + 7], "big")
                width = int.from_bytes(data[i + 7:i + 9], "big")
                return width, height
            i += 2 + length
    raise ValueError(f"unsupported image format: {path}")


def read_text(path: Path) -> str:
    return path.read_text(encoding="utf-8").strip()


def main() -> int:
    version_code, version_name, application_id = read_app_identity()
    print(f"App: {application_id or '(no applicationId)'} {version_name} ({version_code})\n")

    for locale in LOCALES:
        base = META / locale
        title_path = base / "title.txt"
        short_path = base / "short_description.txt"
        full_path = base / "full_description.txt"

        check(f"{locale}: title exists", title_path.is_file())
        check(f"{locale}: short description exists", short_path.is_file())
        check(f"{locale}: full description exists", full_path.is_file())

        if title_path.is_file():
            title = read_text(title_path)
            check(f"{locale}: title <= 50 chars", 0 < len(title) <= 50, f"{len(title)} chars")
        if short_path.is_file():
            short = read_text(short_path)
            check(f"{locale}: short description <= 80 chars", 0 < len(short) <= 80, f"{len(short)} chars")
            check(
                f"{locale}: short description has no trailing punctuation",
                not short.endswith((".", "!", "?", "。", "،")),
            )
        if full_path.is_file():
            full = read_text(full_path)
            check(f"{locale}: full description <= 4000 chars", 0 < len(full) <= 4000, f"{len(full)} chars")

        changelog_path = base / "changelogs" / f"{version_code}.txt"
        check(f"{locale}: changelog {version_code}.txt exists", changelog_path.is_file())
        if changelog_path.is_file():
            changelog = read_text(changelog_path)
            check(f"{locale}: changelog <= 500 chars", 0 < len(changelog) <= 500, f"{len(changelog)} chars")

    icon = META / "en-US" / "images" / "icon.png"
    feature = META / "en-US" / "images" / "featureGraphic.png"
    check("icon exists", icon.is_file())
    if icon.is_file():
        width, height = image_size(icon)
        check("icon is 512x512", (width, height) == (512, 512), f"{width}x{height}")
    check("feature graphic exists", feature.is_file())
    if feature.is_file():
        width, height = image_size(feature)
        check("feature graphic is 1024x500", (width, height) == (1024, 500), f"{width}x{height}")

    shots_dir = META / "en-US" / "images" / "phoneScreenshots"
    shots = sorted(
        (path for path in shots_dir.glob("*") if path.suffix.lower() in {".jpg", ".jpeg", ".png"}),
        key=lambda path: path.name,
    ) if shots_dir.is_dir() else []
    check(
        f"phone screenshots count is {MIN_SCREENSHOTS}-{MAX_SCREENSHOTS}",
        MIN_SCREENSHOTS <= len(shots) <= MAX_SCREENSHOTS,
        f"{len(shots)} images",
    )
    for path in shots:
        try:
            width, height = image_size(path)
        except ValueError as error:
            check(f"screenshot {path.name}: readable image", False, str(error))
            continue
        check(
            f"screenshot {path.name}: portrait and >= {MIN_SCREENSHOT_WIDTH}x{MIN_SCREENSHOT_HEIGHT}",
            height > width and width >= MIN_SCREENSHOT_WIDTH and height >= MIN_SCREENSHOT_HEIGHT,
            f"{width}x{height}",
        )
    if shots:
        stems = []
        for path in shots:
            try:
                stems.append(int(path.stem))
            except ValueError:
                stems.append(-1)
        check("screenshots are numbered sequentially from 1", sorted(stems) == list(range(1, len(shots) + 1)), str(sorted(stems)))

    privacy = ROOT / "docs" / "PRIVACY.md"
    check("privacy policy exists", privacy.is_file())
    if privacy.is_file():
        text = privacy.read_text(encoding="utf-8").lower()
        for term in ("retention", "deletion", "children", "contact", "permissions", "third-part"):
            check(f"privacy policy covers '{term}'", term in text)

    manifest_path = ROOT / "docs" / "store-artifact.json"
    check("frozen artifact manifest exists", manifest_path.is_file())
    manifest = {}
    if manifest_path.is_file():
        try:
            manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
        except json.JSONDecodeError as error:
            check("frozen artifact manifest is valid JSON", False, str(error))
        else:
            check("manifest package matches app", manifest.get("package") == application_id, str(manifest.get("package")))
            # The store record is an immutable snapshot of the APK actually submitted.
            # Verify its own release separately from the current Android/F-Droid build.
            frozen_name = manifest.get("versionName")
            frozen_code = manifest.get("versionCode")
            check("archived version matches its tag", manifest.get("source_tag") == f"v{frozen_name}" and
                  manifest.get("tag", "").startswith(f"v{frozen_name}-build."))
            check("archived versionCode is valid", type(frozen_code) is int and 0 < frozen_code <= version_code)
            check("same code implies same version", frozen_code != version_code or frozen_name == version_name)
            sha = manifest.get("sha256", "")
            check("manifest SHA-256 is 64 hex characters", bool(re.fullmatch(r"[0-9a-f]{64}", sha)))
            check("manifest size is positive", isinstance(manifest.get("size_bytes"), int) and manifest["size_bytes"] > 0)
            url = manifest.get("download_url", "")
            check("manifest URL contains tag and asset", bool(manifest.get("tag")) and manifest["tag"] in url and manifest.get("asset") in url)
            check("manifest source tag is set", bool(manifest.get("source_tag")))

    submission_doc = ROOT / "docs" / "STORE_SUBMISSION.md"
    check("store submission document exists", submission_doc.is_file())
    if submission_doc.is_file() and manifest:
        document = submission_doc.read_text(encoding="utf-8")
        check("archive identifies the exact version and code",
              f"{manifest.get('versionName')} (versionCode {manifest.get('versionCode')})" in document)
        check("submission document references frozen SHA-256", manifest.get("sha256", "") in document)
        check("submission document references frozen tag", manifest.get("tag", "") in document)
    check("store submission template exists", (ROOT / "docs" / "STORE_SUBMISSION_TEMPLATE.md").is_file())

    fdroid_files = sorted((ROOT / "fdroid").glob("*.yml")) if (ROOT / "fdroid").is_dir() else []
    check("F-Droid recipe exists", bool(fdroid_files))
    if fdroid_files:
        recipe = fdroid_files[0].read_text(encoding="utf-8")
        recipe_code = re.search(r"versionCode:\s*(\d+)", recipe)
        recipe_name = re.search(r"versionName:\s*['\"]?([^'\"\s]+)", recipe)
        commit = re.search(r"^\s*commit:\s*(\S+)", recipe, re.MULTILINE)
        check("F-Droid recipe versionCode matches app", bool(recipe_code) and int(recipe_code.group(1)) == version_code, recipe_code.group(1) if recipe_code else "missing")
        check("F-Droid recipe versionName matches app", bool(recipe_name) and recipe_name.group(1) == version_name, recipe_name.group(1) if recipe_name else "missing")
        check("F-Droid recipe has a commit/tag", bool(commit))
        if commit:
            check("F-Droid recipe commit matches current source tag", commit.group(1) == f"v{version_name}", commit.group(1))
        check("F-Droid recipe declares a license", "License:" in recipe)
        check("F-Droid recipe declares source code", "SourceCode:" in recipe)

    passed = checks - len(failures)
    print(f"\n{passed}/{checks} checks passed")
    if failures:
        print("Failures:")
        for failure in failures:
            print(f"  - {failure}")
        return 1
    print("Store metadata check: PASS")
    return 0


if __name__ == "__main__":
    sys.exit(main())
