"""Project index and local file history. All names in manifests are project relative."""
import ast
import hashlib
import json
import os
from pathlib import Path
import re
import stat
import sys
import tempfile
import time
import uuid

EXCLUDE = {".git", "node_modules", "__pycache__", ".gradle", ".venv", ".ssh", ".gnupg",
           ".TFM-setting", ".tfm-agent", "build", "dist", ".cache"}
DEFINITION = re.compile(r"\b(?:class|interface|enum|fun|function|def|struct|type|trait|object|fn)\s+(\w+)")


def digest(data):
    return hashlib.sha256(data).hexdigest()


def files(root):
    for folder, dirs, names in os.walk(root):
        dirs[:] = sorted(d for d in dirs if d not in EXCLUDE and not (Path(folder) / d).is_symlink())
        for name in sorted(names):
            if name.startswith(".env") or name.endswith((".pem", ".key", ".jks", ".keystore")):
                continue
            path = Path(folder) / name
            if not path.is_symlink() and path.is_file():
                yield str(path.relative_to(root)), path


def symbols(path, data):
    try:
        text = data.decode()
    except UnicodeDecodeError:
        return []
    if path.endswith(".py"):
        try:
            tree = ast.parse(text)
            return [[node.name, node.lineno] for node in ast.walk(tree)
                    if isinstance(node, (ast.ClassDef, ast.FunctionDef, ast.AsyncFunctionDef))]
        except (ValueError, SyntaxError):
            pass
    return [[match[1], n] for n, line in enumerate(text.splitlines(), 1)
            for match in DEFINITION.finditer(line)]


def save_json(path, value):
    with tempfile.NamedTemporaryFile(mode="w", dir=path.parent, delete=False) as tmp:
        json.dump(value, tmp)
    os.replace(tmp.name, path)


def handle(req, base):
    root = Path(req["root"]).expanduser().resolve(strict=True)
    if not root.is_dir() or root == Path("/") or root == base or base in root.parents:
        raise ValueError("Select a project directory")
    folder = base / digest(str(root).encode())
    folder.mkdir(parents=True, exist_ok=True, mode=0o700)
    blobs = folder / "blobs"
    blobs.mkdir(exist_ok=True)
    op = req["op"]
    if op == "index":
        target = folder / "index.json"
        old = json.loads(target.read_text()) if target.exists() else {}
        index, matches = {}, []
        query = req.get("query", "").casefold()
        for key, file in files(root):
            info = file.stat()
            if info.st_size > 1048576:
                continue
            stamp = [info.st_size, info.st_mtime_ns, info.st_ctime_ns]
            row = old.get(key)
            if not row or row["stamp"] != stamp:
                row = dict(stamp=stamp, symbols=symbols(key, file.read_bytes()))
            index[key] = row
            for name, line in row["symbols"]:
                if query in (name + " " + key).casefold():
                    matches.append(dict(path=str(file), name=name, line=line))
        save_json(target, index)
        return dict(count=len(index), total=len(matches), rows=matches[:150])
    if op == "snapshot":
        manifest, size = {}, 0
        for name, file in files(root):
            size += file.stat().st_size
            if size > 64 * 1024 * 1024 or len(manifest) >= 10000:
                raise ValueError("Choose a smaller folder (64 MiB, 10000 files)")
            data = file.read_bytes()
            key = digest(data)
            if not (blobs / key).exists():
                with tempfile.NamedTemporaryFile(dir=blobs, delete=False) as tmp:
                    tmp.write(data)
                os.replace(tmp.name, blobs / key)
            manifest[name] = [key, stat.S_IMODE(file.stat().st_mode) & 0o777]
        ident = str(time.time_ns()) + "-" + uuid.uuid4().hex[:8]
        save_json(folder / (ident + ".snapshot"), manifest)
    if op in ("snapshot", "history"):
        return dict(rows=[dict(id=f.stem, time=int(f.stem.split("-")[0]) // 1000000)
                          for f in sorted(folder.glob("*.snapshot"), reverse=True)[:100]])
    ident = req["id"]
    if not re.fullmatch(r"[0-9]+-[a-f0-9]{8}", ident):
        raise ValueError("Invalid snapshot")
    manifest = json.loads((folder / (ident + ".snapshot")).read_text())

    def current(name):
        file = root / name
        if not file.is_relative_to(root) or file.resolve() != file or file == root:
            raise ValueError("Invalid path")
        if file.exists() and (not file.is_file() or file.stat().st_size > 64 * 1024 * 1024):
            raise ValueError("Invalid target")
        return file, digest(file.read_bytes()) if file.exists() else "missing"

    if op == "changes":
        rows = []
        for name, (key, _) in manifest.items():
            _, now = current(name)
            if key != now:
                rows.append(dict(name=name, expected=now))
        return dict(rows=rows[:200], total=len(rows))
    if op == "restore":
        name = req["name"]
        key, mode = manifest[name]
        file, now = current(name)
        if now != req["expected"] or not re.fullmatch("[a-f0-9]{64}", key):
            raise ValueError("File changed. Refresh the list")
        data = (blobs / key).read_bytes()
        if digest(data) != key:
            raise ValueError("Invalid archive data")
        file.parent.mkdir(parents=True, exist_ok=True)
        with tempfile.NamedTemporaryFile(dir=file.parent, delete=False) as tmp:
            tmp.write(data)
        try:
            os.chmod(tmp.name, mode & 0o777)
            if current(name)[1] != now:
                raise ValueError("File changed")
            os.replace(tmp.name, file)
        finally:
            Path(tmp.name).unlink(missing_ok=True)
        return handle(dict(op="changes", root=str(root), id=ident), base)
    raise ValueError("Unknown operation")


if __name__ == "__main__":
    os.umask(0o077)
    try:
        print(json.dumps(handle(json.load(sys.stdin), Path.home() / ".TFM-setting" / "history"), ensure_ascii=False))
    except Exception as error:
        print(json.dumps({"error": str(error)}))
