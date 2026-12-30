"""Bundle the public launch copy, logo and license with working relative links."""
from pathlib import Path
import sys
from zipfile import ZIP_DEFLATED, ZipFile

ROOT = Path(__file__).resolve().parents[1]


def build(output, repo):
    listing = ROOT / "fastlane/metadata/android"
    media = [
        ROOT / "LICENSE",
        ROOT / "website/assets/favicon.svg",
        listing / "en-US/images/icon.png",
    ]
    with ZipFile(output, "w", compression=ZIP_DEFLATED) as archive:
        for path in media:
            archive.write(path, path.relative_to(ROOT).as_posix())
        for name in ("docs/PRESS.md",):
            content = (ROOT / name).read_text(encoding="utf-8")
            content = content.replace("its-zain-dev/TermuxFileManager", f"its-zain-dev/{repo}")
            content = content.replace("its-zain-dev.github.io/TermuxFileManager", f"its-zain-dev.github.io/{repo}")
            archive.writestr(name, content)


if __name__ == "__main__":
    build(sys.argv[1], sys.argv[2])
