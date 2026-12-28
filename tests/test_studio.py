import importlib.util
from pathlib import Path
import tempfile
import unittest

spec = importlib.util.spec_from_file_location("studio", Path(__file__).parents[1] / "app/src/main/assets/studio.py")
studio = importlib.util.module_from_spec(spec)
spec.loader.exec_module(studio)


class ProjectTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.base = Path(tmp.name)
        self.root = self.base / "project"
        self.root.mkdir()
        self.file = self.root / "مرحبا.py"
        self.file.write_text("class Greeter:\n    def greet(self): pass\n")

    def call(self, op, **kwargs):
        return studio.handle(dict(root=str(self.root), op=op, **kwargs), self.base / "history")

    def test_index_reuses_and_invalidates_symbols(self):
        row = self.call("index", query="greet")["rows"][1]
        self.assertEqual(2, row["line"])
        self.assertEqual(row, self.call("index", query="greet")["rows"][1])
        self.file.write_text("def update(): pass")
        self.assertEqual(0, self.call("index", query="greet")["total"])
        self.assertEqual("update", self.call("index")["rows"][0]["name"])
        self.file.unlink()
        self.assertEqual(0, self.call("index")["count"])

    def test_restore_is_scoped_and_checks_for_concurrent_edits(self):
        original = self.file.read_bytes()
        other = self.root / "unrelated"
        other.write_text("first")
        ident = self.call("snapshot")["rows"][0]["id"]
        self.file.write_text("changed")
        entry = self.call("changes", id=ident)["rows"][0]
        self.file.write_text("newer")
        with self.assertRaises(ValueError):
            self.call("restore", id=ident, **entry)
        self.file.unlink()
        other.write_text("second")
        entry = next(row for row in self.call("changes", id=ident)["rows"] if row["name"] == self.file.name)
        self.call("restore", id=ident, **entry)
        self.assertEqual(original, self.file.read_bytes())
        self.assertEqual("second", other.read_text())

    def test_skips_links_and_rejects_link_substitution(self):
        external = self.base / "secret"
        external.write_text("private")
        (self.root / "linked").symlink_to(external)
        (self.root / ".env").write_text("ignored")
        self.assertEqual(1, self.call("index")["count"])
        ident = self.call("snapshot")["rows"][0]["id"]
        self.file.unlink()
        self.file.symlink_to(external)
        with self.assertRaises(ValueError):
            self.call("changes", id=ident)
        with self.assertRaises(ValueError):
            self.call("restore", id="../secret", name="x")
        self.assertEqual("private", external.read_text())
