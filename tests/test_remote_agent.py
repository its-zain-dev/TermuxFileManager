import importlib.util
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from http.server import BaseHTTPRequestHandler, HTTPServer

SCRIPT = Path(__file__).resolve().parents[1] / "app/src/main/assets/remote_agent.py"
spec = importlib.util.spec_from_file_location("agent", SCRIPT)
agent = importlib.util.module_from_spec(spec)
spec.loader.exec_module(agent)


class RemoteTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.home = Path(self.tmp.name)
        agent.BASE = self.home / ".tfm-agent"
        agent.init()
        self.project = self.home / "project"
        self.project.mkdir()
        self.cfg = agent.BASE / "config.json"
        self.cfg.write_text(json.dumps(dict(workspace=str(self.project), model="fake",
                                            endpoint="https://example.invalid")))

    def test_remote_editor_rejects_stale_saves_and_external_files(self):
        c = agent.db()
        self.addCleanup(c.close)
        f = self.project / "hello.txt"
        f.write_text("before")
        (self.project / "external").symlink_to(self.cfg)
        entries = agent.dispatch(c, dict(op="browse", path="."))["entries"]
        self.assertEqual([dict(name=f.name, folder=False)], entries)
        opened = agent.dispatch(c, dict(op="open_file", path=f.name))
        save = dict(op="save_file", path=f.name, fingerprint=opened["fingerprint"], text="after")
        agent.dispatch(c, save)
        self.assertEqual("after", f.read_text())
        with self.assertRaises(ValueError):
            agent.dispatch(c, save)
        for path in ("external", "../secret", str(self.cfg)):
            with self.assertRaises(ValueError):
                agent.dispatch(c, dict(op="open_file", path=path))

    def test_space_traversal_links_and_stale_writes(self):
        root = self.project
        (root / "link").symlink_to(agent.BASE)
        for path in ["../config.json", "/etc/passwd", "link/config.json"]:
            with self.assertRaises(ValueError):
                agent.files(root, "read_file", dict(path=path))
        data = dict(path="src/a.txt", fingerprint="new", text="hello")
        agent.files(root, "write_file", data)
        with self.assertRaises(ValueError):
            agent.files(root, "write_file", data)
        self.assertEqual("hello", agent.files(root, "read_file", data)["text"])

    def test_worker_denied_shell_browser_and_other_team(self):
        c = agent.db()
        self.addCleanup(c.close)
        for key, leader in [("one", "root"), ("two", "root"), ("other", "second")]:
            c.execute("insert into agents values(?,?,?,'running',0,0,0)", (key, leader, key))
        worker = agent.Run(c, "one")
        for name in ["run_shell", "browser", "team_file", "spawn_agent"]:
            with self.assertRaises(ValueError):
                worker.tool(name, dict.fromkeys(agent.FIELDS[name], "test"))
        with self.assertRaises(ValueError):
            worker.tool("team_message", dict(recipient="other", message="hello"))
        worker.tool("team_message", dict(recipient="two", message="hello"))
        self.assertIn("hello", c.execute("select body from events where agent='two'").fetchone()[0])

    def test_leader_transfers_without_cross_worker_access(self):
        c = agent.db()
        self.addCleanup(c.close)
        for key, leader in [("lead", "lead"), ("one", "lead"), ("two", "lead"), ("other", "second")]:
            c.execute("insert into agents values(?,?,?,'running',0,0,0)", (key, leader, key))
        lead = agent.Run(c, "lead")
        first = agent.Run(c, "one")
        second = agent.Run(c, "two")
        lead.tool("team_file", dict(recipient="one", operation="write_file", path="src/a", text="input"))
        self.assertIsNone(second.tool("read_file", dict(path="src/a"))["text"])
        state = first.tool("read_file", dict(path="/work/src/a"))
        self.assertEqual("input", state["text"])
        first.tool("write_file", dict(path="src/a", fingerprint=state["fingerprint"], text="output"))
        output = lead.tool("team_file", dict(recipient="one", operation="read_file", path="src/a", text=""))
        self.assertEqual("output", output["text"])
        self.assertFalse((self.project / "src/a").exists())
        with self.assertRaises(ValueError):
            lead.tool("team_file", dict(recipient="other", operation="read_file", path="src/a", text=""))

    def test_effort_enforces_four_distinct_review_steps(self):
        c = agent.db()
        self.addCleanup(c.close)
        c.execute("insert into agents values('lead','lead','lead','running',0,120,0)")
        agent.event(c, "lead", "user", "test")
        run = agent.Run(c, "lead")

        def respond(history):
            run.truncated = False
            agent.event(c, "lead", "assistant", "done")
            return []

        run.ask = respond
        run.run()
        events = agent.dispatch(c, dict(op="poll", agent="lead"))["events"]
        self.assertEqual(4, len({r["body"] for r in events if r["role"] == "control"}))
        self.assertEqual("done", agent.member(c, "lead")["status"])

    def test_detached_run_reconnect_approval_and_steering(self):
        requests = []

        class Handler(BaseHTTPRequestHandler):
            def do_POST(self):
                requests.append(json.loads(self.rfile.read(int(self.headers["Content-Length"]))))
                self.send_response(200)
                self.end_headers()
                delta = dict(content="finished")
                if len(requests) == 1:
                    args = dict(path="test.txt", text="first", fingerprint="new")
                    delta = dict(tool_calls=[dict(index=0, function=dict(name="write_file", arguments=json.dumps(args)))])
                chunk = json.dumps(dict(choices=[dict(delta=delta, finish_reason="stop")]))
                self.wfile.write(("data: " + chunk + "\n\ndata: [DONE]\n\n").encode())

        server = HTTPServer(("127.0.0.1", 0), Handler)
        self.addCleanup(server.server_close)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        self.addCleanup(server.shutdown)
        self.cfg.write_text(json.dumps(dict(workspace=str(self.project), model="fake",
                                            endpoint=f"http://127.0.0.1:{server.server_port}/chat")))

        def rpc(op, **kwargs):
            out = subprocess.check_output([sys.executable, "-I", str(SCRIPT)],
                                          input=json.dumps(dict(op=op, **kwargs)).encode(),
                                          env=dict(os.environ, HOME=str(self.home)), timeout=8)
            data = json.loads(out)
            self.assertNotIn("error", data)
            return data

        key = rpc("start", text="write test", minutes=0, browser=False)["agent"]
        for _ in range(40):
            approval = rpc("poll", agent=key)["approval"]
            if approval:
                break
            time.sleep(.1)
        self.assertIsNotNone(approval)
        self.assertFalse((self.project / "test.txt").exists())
        rpc("send", agent=key, text="extra info")
        rpc("approve", agent=key, token=approval["id"], allow=True)
        for _ in range(40):
            data = rpc("poll", agent=key)
            if data["members"][0]["status"] == "done":
                break
            time.sleep(.1)
        self.assertEqual("done", data["members"][0]["status"])
        self.assertEqual("first", (self.project / "test.txt").read_text())
        self.assertIn("extra info", str(requests[-1]))
        self.assertEqual("finished", data["events"][-1]["body"])
        messages = requests[-1]["messages"]
        self.assertEqual("tool", messages[-1]["role"])
        self.assertEqual(messages[-2]["tool_calls"][0]["id"], messages[-1]["tool_call_id"])
