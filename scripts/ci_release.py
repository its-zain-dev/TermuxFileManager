#!/usr/bin/env python3
"""Prepare a signed Android APK and search-friendly GitHub Release notes.

Does not generate or persist signing keys; the workflow owns signing and verifies
its output before invoking this script.
"""
import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil

ROOT = Path(__file__).resolve().parents[1]
REPO_URL = 'https://github.com/its-zain-dev/TermuxFileManager'
if os.environ.get('GITHUB_REPOSITORY') == 'its-zain-dev/CodeSkiff':
    REPO_URL = 'https://github.com/its-zain-dev/CodeSkiff'


# Public certificate from the signed Android v2.1.0 update channel (build 111).
RELEASE_CERTIFICATE = '4b05a440b519ccc0f83aea5b01f9299bdd269d9a5f44637d84b9e7dca3452cde'


def signing_fingerprint(report: str) -> str:
    """Accept both apksigner signer labels, never a public-key or APK digest."""
    digests = {
        line.rsplit('certificate SHA-256 digest:', 1)[1].strip().lower()
        for line in report.splitlines() if 'certificate SHA-256 digest:' in line
    }
    if digests != {RELEASE_CERTIFICATE}:
        raise ValueError('Missing or unexpected Android release signing certificate')
    return RELEASE_CERTIFICATE


def app_version(build_file: Path) -> str:
    source = build_file.read_text(encoding='utf-8')
    matches = re.findall(r"^\s*versionName\s+['\"]([^'\"]+)['\"]", source, re.MULTILINE)
    if len(matches) != 1 or not re.fullmatch(r'[0-9]+\.[0-9]+\.[0-9]+(?:[-.][A-Za-z0-9.]+)?', matches[0]):
        raise ValueError('Expected one valid versionName in app/build.gradle')
    return matches[0]


def app_version_code(build_file: Path) -> str:
    source = build_file.read_text(encoding='utf-8')
    matches = re.findall(r"^\s*versionCode\s+(\d+)\s*$", source, re.MULTILINE)
    if len(matches) != 1:
        raise ValueError('Expected one numeric versionCode in app/build.gradle')
    return matches[0]


def version_changes(changelog: str, version: str) -> str:
    match = re.search(rf'^##\s+v?{re.escape(version)}\s*\n(?P<changes>.*?)(?=^##\s|\Z)', changelog, re.MULTILINE | re.DOTALL)
    return match.group('changes').strip() if match else 'See the [complete changelog](' + REPO_URL + '/blob/main/CHANGELOG.md).'


def make_notes(version: str, version_code: str, changes: str, mode: str, apk_name: str, sha: str, run: int, commit: str, cert: str = '') -> str:
    if mode != 'persistent':
        raise ValueError('Publishing temporary-signed releases is forbidden')
    banner = ('**Signed with the configured persistent release key.** '
              'Android can update earlier APKs only when they use the same signing identity.')
    if cert:
        if not re.fullmatch('[a-fA-F0-9]{64}', cert):
            raise ValueError('Invalid signing certificate digest')
        banner += f'\n\nSigning certificate SHA-256 `{cert}`'
    return f'''# CodeSkiff v{version} — Android APK download

**CodeSkiff** is an open-source Android coding workspace, previously called Termux File Manager. Edit code, run tests and coordinate AI agents on your phone or SSH server.

Expand **Assets** below and download the signed APK `{apk_name}`. Verify it using the matching `.sha256` file.

- **Version:** {version} · **VersionCode:** {version_code} · **Build:** #{run}
- CodeSkiff supports Android 6.0+ (API 23+). Current Termux releases require Android 7.0+.
- **Installation:** Download the APK, allow installation from your chosen browser/file manager if Android asks, and open CodeSkiff
- **Package:** `dev.itszain.termuxfilemanager`
- **SHA-256:** `{sha}`

## Signing and Android updates

{banner}

Keep Play Protect enabled. Android may offer to scan a new APK from outside Google Play. Check the [installation guide]({REPO_URL}/blob/main/docs/RELEASES.md) before installing.

## What's new in v{version}

{changes}

## Key features

- Split panes, code previews, project snapshots and side-by-side Git diffs
- Built-in Bash, Termux project files and reusable workflows
- Optional AI teams, configurable providers and Remote Agent over SSH
- English and Arabic interface, light/dark/AMOLED themes, and phone/tablet layouts

## Getting started

1. Install the APK from **Assets** below.
2. Install and open [Termux](https://termux.dev/) separately.
3. In CodeSkiff, choose **Connect to Termux** and follow the permission/setup instructions.
4. Optional: configure an AI provider or use supported ChatGPT sign-in through Settings.

**Documentation:** [README]({REPO_URL}#readme) · [Arabic guide]({REPO_URL}/blob/main/دليل-الاستخدام-عربي.md) · [Changelog]({REPO_URL}/blob/main/CHANGELOG.md) · [All Android APK releases]({REPO_URL}/releases)

**Source commit:** [`{commit[:12]}`]({REPO_URL}/commit/{commit}) · **Open-source Android app** · **Build:** GitHub Actions

**ملف APK لأندرويد:** CodeSkiff مساحة تطوير لكتابة الكود وتشغيل الاختبارات وإدارة فريق من وكلاء الذكاء الاصطناعي. نزّل النسخة من قسم **Assets** وراجع ملاحظة التوقيع أعلاه قبل التحديث.
'''


def prepare(root: Path, apk: Path, mode: str, run: int, commit: str, target: Path, cert: str = '') -> dict[str, str]:
    if mode != 'persistent':
        raise ValueError('Unknown signing mode')
    if not re.fullmatch('[0-9a-f]{40}', commit):
        raise ValueError('Invalid full Git commit SHA')
    if not apk.is_file() or apk.stat().st_size == 0:
        raise FileNotFoundError(f'Signed APK is missing or empty: {apk}')
    version = app_version(root / 'app/build.gradle')
    version_code = app_version_code(root / 'app/build.gradle')
    changes = version_changes((root / 'CHANGELOG.md').read_text(encoding='utf-8'), version)
    target.mkdir(parents=True, exist_ok=True)
    suffix = 'signed'
    name = f'CodeSkiff-v{version}-Android-{suffix}.apk'
    dest = target / name
    shutil.copy2(apk, dest)
    with dest.open('rb') as stream:
        digest = hashlib.file_digest(stream, 'sha256').hexdigest()
    check = target / (name + '.sha256')
    check.write_text(f'{digest}  {name}\n', encoding='utf-8')
    notes = target / 'release-notes.md'
    notes.write_text(make_notes(version, version_code, changes, mode, name, digest, run, commit, cert), encoding='utf-8')
    return {'apk': str(dest.resolve()), 'checksum': str(check.resolve()), 'notes': str(notes.resolve()),
            'version': version, 'release_name': f'CodeSkiff v{version} | Android APK | Build #{run}'}


def main() -> None:
    p = argparse.ArgumentParser()
    p.add_argument('--signing-mode', choices=['persistent'], required=True)
    p.add_argument('--apk', type=Path, required=True)
    p.add_argument('--signing-report', type=Path, help='Output from apksigner verify --print-certs')
    p.add_argument('--out', type=Path, required=True)
    p.add_argument('--run-number', type=int, required=True)
    p.add_argument('--commit', required=True)
    args = p.parse_args()
    cert = signing_fingerprint(args.signing_report.read_text(encoding='utf-8')) if args.signing_report else ''
    output = prepare(ROOT, args.apk, args.signing_mode, args.run_number, args.commit, args.out, cert)
    if github_output := os.environ.get('GITHUB_OUTPUT'):
        with open(github_output, 'a', encoding='utf-8') as f:
            for key, value in output.items():
                f.write(f'{key}={value}\n')
    if github_summary := os.environ.get('GITHUB_STEP_SUMMARY'):
        with open(github_summary, 'a', encoding='utf-8') as f:
            f.write(f'### Android Release v{output["version"]}\n\nSigning: **{args.signing_mode}**. APK and checksum prepared.\n')
    print(f'Prepared {output["apk"]}, SHA-256, and release notes ({args.signing_mode} signing).')
    print(Path(output["checksum"]).read_text().strip())


if __name__ == '__main__':
    main()
