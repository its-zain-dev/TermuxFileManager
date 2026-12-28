"""Keep the public name in sync while preserving the existing Android update channel."""
import hashlib
from unittest.mock import patch
from pathlib import Path
import tempfile
import unittest
from xml.etree import ElementTree

from scripts import ci_release

ROOT = Path(__file__).resolve().parents[1]


class BrandTests(unittest.TestCase):
    def test_android_and_store_names_match_in_both_locales(self):
        for locale, qualifier in [("en-US", "values"), ("ar", "values-ar")]:
            with self.subTest(locale=locale):
                resources = ElementTree.parse(ROOT / "app/src/main/res" / qualifier / "strings.xml")
                name = resources.findtext("string[@name='app_name']")
                listing = ROOT / "fastlane/metadata/android" / locale / "title.txt"
                self.assertEqual("CodeSkiff", name)
                self.assertEqual(name, listing.read_text().strip())

    @patch.dict("os.environ", CODESKIFF_CERT_SHA256="3" * 64)
    def test_release_uses_new_name_and_original_package(self):
        with tempfile.TemporaryDirectory() as directory:
            folder = Path(directory)
            fixture = folder / "fixture"
            fixture.write_bytes(b"release metadata test")
            result = ci_release.prepare(ROOT, fixture, "persistent", 101, "a" * 40, folder / "assets")
            name = f"CodeSkiff-v{result['version']}-Android-signed.apk"
            self.assertEqual(name, Path(result["apk"]).name)
            self.assertTrue(result["release_name"].startswith("CodeSkiff "))
            sha = hashlib.sha256(fixture.read_bytes()).hexdigest()
            self.assertEqual(f"{sha}  {name}\n", Path(result["checksum"]).read_text())
            notes = Path(result["notes"]).read_text()
            self.assertIn(name, notes)
            self.assertIn("Signing certificate SHA-256 `" + "3" * 64 + "`", notes)
            self.assertIn(f"**SHA-256:** `{sha}`", notes)
            self.assertIn("dev.itszain.termuxfilemanager", notes)
            self.assertIn(ci_release.REPO_URL, ("https://github.com/its-zain-dev/TermuxFileManager",
                                                "https://github.com/its-zain-dev/CodeSkiff"))
            self.assertIn(ci_release.REPO_URL + "/", notes)
