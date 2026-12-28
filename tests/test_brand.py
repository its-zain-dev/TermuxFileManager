"""Keep the public name in sync while preserving the existing Android update channel."""
import hashlib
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

    def test_apksigner_certificate_output(self):
        cert = ci_release.RELEASE_CERTIFICATE
        modern = f"V2 Signer: certificate SHA-256 digest: {cert}"
        legacy = f"Signer #1 certificate SHA-256 digest: {cert.upper()}"
        key = "V2 Signer: public key SHA-256 digest: " + "a" * 64
        other = "Signer #2 certificate SHA-256 digest: " + "2" * 64
        for report in (modern, legacy, modern + "\n" + key, legacy + "\r\n" + modern):
            self.assertEqual(cert, ci_release.signing_fingerprint(report))
        for report in ("", key, other, modern[:-1], modern + "\n" + other):
            with self.assertRaises(ValueError):
                ci_release.signing_fingerprint(report)

    def test_release_uses_new_name_and_original_package(self):
        with tempfile.TemporaryDirectory() as directory:
            folder = Path(directory)
            fixture = folder / "fixture"
            fixture.write_bytes(b"release metadata test")
            result = ci_release.prepare(ROOT, fixture, "persistent", 101, "a" * 40, folder / "assets",
                                        ci_release.RELEASE_CERTIFICATE)
            name = f"CodeSkiff-v{result['version']}-Android-signed.apk"
            self.assertEqual(name, Path(result["apk"]).name)
            self.assertTrue(result["release_name"].startswith("CodeSkiff "))
            sha = hashlib.sha256(fixture.read_bytes()).hexdigest()
            self.assertEqual(f"{sha}  {name}\n", Path(result["checksum"]).read_text())
            notes = Path(result["notes"]).read_text()
            self.assertIn(name, notes)
            self.assertIn(f"Signing certificate SHA-256 `{ci_release.RELEASE_CERTIFICATE}`", notes)
            self.assertIn(f"**SHA-256:** `{sha}`", notes)
            self.assertIn("dev.itszain.termuxfilemanager", notes)
            self.assertIn(ci_release.REPO_URL, ("https://github.com/its-zain-dev/TermuxFileManager",
                                                "https://github.com/its-zain-dev/CodeSkiff"))
            self.assertIn(ci_release.REPO_URL + "/", notes)
