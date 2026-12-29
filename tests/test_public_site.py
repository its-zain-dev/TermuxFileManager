"""Check the shipping Android artwork and the site that Pages will upload."""
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import unittest
from xml.etree import ElementTree
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app/src/main/res"
STORE = ROOT / "fastlane/metadata/android/en-US/images"
ANDROID = "{http://schemas.android.com/apk/res/android}"


class PublicSiteTest(unittest.TestCase):
    def test_launcher_artwork(self):
        app = ElementTree.parse(ROOT / "app/src/main/AndroidManifest.xml").find("application")
        for src in ("icon", "roundIcon"):
            self.assertEqual("@mipmap/ic_launcher", app.get(ANDROID + src))
        self.assertEqual((STORE / "icon.png").read_bytes(), (RES / "mipmap-nodpi/ic_launcher.png").read_bytes())
        for api in (26, 33):
            adaptive = ElementTree.parse(RES / f"mipmap-anydpi-v{api}/ic_launcher.xml")
            self.assertEqual("@drawable/ic_launcher_foreground", adaptive.find("foreground").get(ANDROID + "drawable"))

    def test_store_captures_are_published(self):
        screens = ("assistant", "terminal", "tools", "palette", "studio", "mission", "appearance")
        for repo in ("TermuxFileManager", "CodeSkiff"):
            with self.subTest(repo=repo), tempfile.TemporaryDirectory() as folder:
                site = Path(folder) / "site"
                subprocess.run(["bash", "scripts/build-website.sh", str(site)], check=True,
                               cwd=ROOT, env={**os.environ, "GITHUB_REPOSITORY": f"its-zain-dev/{repo}"})
                home = (site / "index.html").read_text()
                arabic = (site / "ar/index.html").read_text()
                schema = json.loads(re.search(r'<script type="application/ld\+json">(.+?)</script>', home, re.S)[1])
                self.assertEqual(schema["name"], "CodeSkiff")
                self.assertEqual(schema["codeRepository"], f"https://github.com/its-zain-dev/{repo}")
                self.assertIn(f"https://its-zain-dev.github.io/{repo}/ar/", arabic)
                self.assertIn(f"its-zain-dev/{repo}", (site / "assets/script.js").read_text())
                self.assertIn(f"github.io/{repo}/ar/", (site / "sitemap.xml").read_text())
                self.assertTrue((site / "assets/featureGraphic-ar.png").is_file())
                self.assertIn('<html lang="ar" dir="rtl">', arabic)
                for page in (home, arabic):
                    schema = json.loads(re.search(r'<script type="application/ld\+json">(.+?)</script>', page, re.S)[1])
                    self.assertEqual(schema["downloadUrl"], f"https://github.com/its-zain-dev/{repo}/releases/latest")
                    self.assertIn('data-download href="' + schema["downloadUrl"] + '"', page)
                    self.assertIn('id="verify-cmd"', page)
                    self.assertIn('CodeSkiff-press-kit.zip', page)
                    captures = re.findall(r'data-lightbox="(?:\.\./)?assets/screenshots/v3-([a-z]+)\.jpg"', page)
                    self.assertCountEqual(captures, screens)
                    self.assertTrue(set(re.findall(r'href="#([^"]+)"', page)) <= set(re.findall(r'id="([^"]+)"', page)))
                css = (site / "assets/style.css").read_text()
                for url in re.findall(r'url\(([^)]+)\)', css):
                    self.assertTrue((site / "assets" / url).is_file(), url)
                with ZipFile(site / "CodeSkiff-press-kit.zip") as kit:
                    self.assertIsNone(kit.testzip())
                    self.assertIn(f"github.io/{repo}/ar/", kit.read("docs/PRESS.md").decode())
                    self.assertIn("LICENSE", kit.namelist())
                    for screen in screens:
                        self.assertIn(f"docs/screenshots/v3-{screen}.jpg", kit.namelist())
                for n, screen in enumerate(screens, 1):
                    img = f"assets/screenshots/v3-{screen}.jpg"
                    self.assertIn(img, home)
                    self.assertEqual((STORE / f"phoneScreenshots/{n}.jpg").read_bytes(), (site / img).read_bytes())
                for path in re.findall(r'(?:src|href)="(\.\./assets/[^"]+)"', arabic):
                    self.assertTrue((site / "ar" / path).is_file(), path)
