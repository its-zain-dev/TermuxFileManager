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

    def test_public_frames_and_hidden_fields(self):
        payload = json.dumps(dict(status="continue", content="next",
                                  tool_calls=[dict(name="run_shell", arguments='{"command":"echo"}')]))
        for boundary in range(len(payload)):
            reader = agent.PublicText()
            reader.feed("<think>not public</think>ok " + payload[:boundary])
            self.assertEqual("ok ", reader.text())
            reader.feed(payload[boundary:])
            self.assertEqual("ok next", reader.text())
        self.assertNotIn("private", str(agent.redacted(dict(api_key="private", detail="password=private"), "")))

    def test_tool_content_is_never_a_public_status(self):
        for value in (dict(role="tool", content="hidden", status="done"),
                      dict(type="tool_result", content="hidden"),
                      dict(type="reasoning", content="hidden", status="final"),
                      dict(reasoning_content="hidden"),
                      dict(choices=[dict(delta=dict(content="hidden"))]),
                      dict(type="response.output_item.added", item="hidden")):
            reader = agent.PublicText()
            for ch in json.dumps(value):
                reader.feed(ch)
                self.assertEqual("", reader.text())
        reader = agent.PublicText()
        reader.feed('{"status":"ok","content":"an example"}')
        self.assertEqual('{"status":"ok","content":"an example"}', reader.text())

    def test_setup_creates_project_and_enables_agent(self):
        c = agent.db()
        self.addCleanup(c.close)
        self.cfg.unlink()
        self.project.rmdir()
        (agent.BASE / "disabled").touch()
        request = dict(op="setup", workspace="~/", endpoint="https://example.invalid/v1/",
                       model="kilo/kilo-auto/free", api_key="private")
        result = agent.dispatch(c, request)
        self.assertTrue(result["ready"])
        self.assertTrue(self.project.is_dir())
        self.assertEqual(result["workspace"], str(self.project))
        self.assertEqual(self.cfg.stat().st_mode & 0o777, 0o600)
        self.assertNotIn("private", str(agent.dispatch(c, {"op":"health"})))
        request.pop("api_key")
        request["endpoint"] = "https://example.invalid/v1/chat/completions"
        self.assertTrue(agent.dispatch(c, request)["ready"])
        saved = json.loads(self.cfg.read_text())
        self.assertEqual(saved["endpoint"], request["endpoint"])
        self.assertEqual(saved["api_key"], "private")
        with self.assertRaises(ValueError):
            agent.dispatch(c, dict(request, endpoint="https://other.invalid/v1"))
        self.assertEqual(json.loads(self.cfg.read_text()), saved)

    def test_model_discovery_does_not_guess_or_replace_settings(self):
        class Provider(BaseHTTPRequestHandler):
            def do_GET(self):
                self.send_response(200 if self.path == "/v1/models" else 404)
                self.end_headers()
                self.wfile.write(json.dumps({"data": self.server.models}).encode())
        with HTTPServer(("127.0.0.1", 0), Provider) as server:
            server.models = [{"id":"alpha"}, {"id":"beta"}]
            threading.Thread(target=server.serve_forever, daemon=True).start()
            try:
                c = agent.db()
                self.addCleanup(c.close)
                request = dict(op="setup", endpoint=f"http://127.0.0.1:{server.server_port}/v1",
                               workspace="~/", model="")
                original = self.cfg.read_text()
                self.assertEqual(agent.dispatch(c, request)["models"], ["alpha","beta"])
                self.assertEqual(original, self.cfg.read_text())
                server.models.pop()
                self.assertEqual(agent.dispatch(c, request)["model"], "alpha")
            finally:
                server.shutdown()

    def test_config_and_scoped_grants(self):
        conn = agent.db()
        self.addCleanup(conn.close)
        config = dict(op="configure", workspace=str(self.project), model="test",
                      endpoint="http://127.0.0.1:8000/chat", shell=True)
        self.assertTrue(agent.dispatch(conn, config)["ready"])
        self.assertEqual(0o600, self.cfg.stat().st_mode & 0o777)
        self.cfg.write_text(json.dumps(dict(config, api_key="private")))
        with self.assertRaises(ValueError):
            agent.dispatch(conn, dict(config, endpoint="https://example.invalid"))
        conn.execute("insert into agents values('a','a','task','running',0,0,0)")
        run = agent.Run(conn, "a")
        auto = dict(mode="auto", tools="create_file\nrun_shell", commands="pwd", roots=str(self.project/"sub"))
        run.policy = auto
        self.assertTrue(run.review("read_file", dict(path="another/file")))
        self.assertFalse(run.review("create_file", dict(path="sub/file")))
        self.assertTrue(run.review("run_shell", dict(command="pwd")))
        run.policy = dict(auto, roots="")
        self.assertFalse(run.review("run_shell", dict(command="pwd")))
        self.assertTrue(run.review("run_shell", dict(command="pwd && env")))
        run.policy["mode"] = "smart"
        self.assertFalse(run.review("run_shell", dict(command="./gradlew test")))
        self.assertTrue(run.review("run_shell", dict(command="pwd")))
        run.policy["mode"] = "ask"
        self.assertTrue(run.review("run_shell", dict(command="./gradlew test")))
        self.assertTrue(run.review("create_file", dict(path="sub/file")))
        run.policy = dict(auto, disabled=["read_file"])
        with self.assertRaisesRegex(ValueError, "disabled"):
            run.tool("read_file", dict(path="hello"))
        run.policy = dict(auto, expires=1)
        self.assertTrue(run.review("create_file", dict(path="sub/file")))

    def test_cursor_replaces_mutable_events_and_reopens_old_database(self):
        conn = agent.db()
        self.addCleanup(conn.close)
        conn.execute("insert into agents values('a','a','task','running',0,0,0)")
        for i in range(610):
            agent.event(conn, "a", "user", str(i))
        item = agent.event(conn, "a", "stream", "partial")
        seen = set()
        cursor = 0
        while True:
            page = agent.changes(conn, "a", cursor)
            cursor = page["cursor"]
            seen.update(row["id"] for row in page["events"])
            if not page["more"]:
                break
        self.assertEqual(611,len(seen))
        conn.execute("update events set role='assistant',body='final' where id=?", (item,))
        agent.init()
        change = agent.changes(conn,"a",cursor)
        self.assertEqual([item], [row["id"] for row in change["events"]])
        self.assertEqual("final", change["events"][0]["body"])
        self.assertFalse(agent.changes(conn,"a",change["cursor"])["events"])

    def test_parallel_detached_workers_retry_recovery_cancel_and_watch(self):
        from http.server import ThreadingHTTPServer
        calls = {}
        class Handler(BaseHTTPRequestHandler):
            def do_POST(self):
                packet = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
                target = next(m["content"] for m in packet["messages"] if m["role"]=="user")
                n = calls[target] = calls.get(target,0)+1
                self.send_response(200)
                self.end_headers()
                def send(delta, finish=None, marker=1):
                    event = dict(choices=[dict(delta=delta,finish_reason=finish)])
                    self.wfile.write(("id: %s\ndata: %s\n\n"%(marker,json.dumps(event))).encode())
                if n == 1 and target == "auto":
                    self.wfile.write(b'data: {"choices":\n\n')
                    return
                if not any(m["role"]=="tool" for m in packet["messages"]):
                    a = json.dumps(dict(path=target+".txt",text="ok"))
                    send(dict(tool_calls=[dict(index=0,id=target,function=dict(name="create_file",arguments=a[:7]))]))
                    send(dict(tool_calls=[dict(index=0,id=target,function=dict(name="create_file",arguments=a[:7]))]))
                    send(dict(tool_calls=[dict(index=0,function=dict(arguments=a[7:]))]),"tool_calls",2)
                else:
                    send(dict(content="verified"),"stop")
                self.wfile.write(b"data: [DONE]\n\n")
        server = ThreadingHTTPServer(("127.0.0.1",0), Handler)
        self.addCleanup(server.server_close)
        threading.Thread(target=server.serve_forever,daemon=True).start()
        self.addCleanup(server.shutdown)
        self.cfg.write_text(json.dumps(dict(workspace=str(self.project),model="test",
                                    endpoint=f"http://127.0.0.1:{server.server_port}/chat")))

        def rpc(op, **args):
            # A separate SSH-like process for each request, no connection while the model works.
            return json.loads(subprocess.check_output([sys.executable,"-I",str(SCRIPT)],
                input=json.dumps(dict(op=op,**args)).encode(),env=dict(os.environ, HOME=str(self.home)),timeout=10))
        opts=dict(minutes=0,browser=False)
        first = dict(text="auto",request_id="stable",policy=dict(mode="auto",tools="create_file"),**opts)
        a = rpc("start",**first)["agent"]
        self.assertEqual(a, rpc("start",**first)["agent"])
        b = rpc("start",text="cancel",policy=dict(mode="ask"),**opts)["agent"]
        time.sleep(2)
        for _ in range(40):
            records = {t["agent"]:t for t in rpc("tasks")["tasks"]}
            if records[a]["status"]=="done" and records[b]["status"]=="waiting":
                break
            time.sleep(.1)
        self.assertEqual("done",records[a]["status"])
        self.assertEqual("waiting",records[b]["status"])
        self.assertEqual("ok",(self.project/"auto.txt").read_text())
        self.assertFalse((self.project/"cancel.txt").exists())
        self.assertEqual(["auto.txt"],records[a]["modified"])
        self.assertEqual("verified",records[a]["result"])
        events=rpc("sync",agent=a)["events"]
        self.assertEqual(1,len([v for v in events if v["role"]=="tool"]))
        self.assertEqual("complete",next(v["state"] for v in events if v["role"]=="activity"))
        self.assertTrue(any(v["role"]=="progress" and v["body"]=="retrying" for v in events))
        alerts=rpc("watch")
        self.assertEqual({"done","waiting"}, {row["kind"] for row in alerts["entries"]})
        self.assertFalse(rpc("watch",cursor=alerts["cursor"])["entries"])
        rpc("stop",agent=b,task=records[b]["id"])
        for _ in range(30):
            if rpc("sync",agent=b)["members"][0]["status"]=="stopped":
                break
            time.sleep(.1)
        self.assertEqual("stopped",rpc("sync",agent=b)["members"][0]["status"])
        self.assertFalse((self.project/"cancel.txt").exists())
        rpc("send",agent=a,text="follow up",**opts)
        for _ in range(30):
            result = [row for row in rpc("tasks")["tasks"] if row["agent"]==a]
            if len(result)==2 and result[0]["status"]=="done":
                break
            time.sleep(.1)
        self.assertEqual(["follow up","auto"],[t["prompt"] for t in result])
        self.assertEqual(["done","done"],[t["status"] for t in result])

    def test_stop_interrupts_silent_provider_and_cost_requires_prices(self):
        """A stop is honored even before the HTTP response starts."""
        from unittest.mock import patch
        conn = agent.db()
        self.addCleanup(conn.close)
        conn.execute("insert into agents values('job','job','job','running',0,0,0)")
        args = ('budget', 'job', str(self.project), time.time(), '{"max_cost":1}')
        conn.execute("insert into tasks(id,agent,workspace,started,policy) values(?,?,?,?,?)", args)
        with self.assertRaisesRegex(ValueError, "input_per_million"):
            agent.Run(conn,"job")
        conn.execute("update tasks set policy='{}'")
        run = agent.Run(conn,"job")
        entered = threading.Event()
        release = threading.Event()
        self.addCleanup(release.set)

        def no_bytes(*args, **kwargs):
            entered.set()
            release.wait(5)
            raise TimeoutError

        def stop():
            entered.wait(2)
            other = agent.db()
            try:
                agent.dispatch(other, dict(op="stop",agent="job"))
            finally:
                other.close()

        with patch.object(agent.urllib.request,"urlopen",no_bytes):
            helper = threading.Thread(target=stop)
            helper.start()
            started = time.monotonic()
            try:
                with self.assertRaises(agent.Stopped):
                    run.ask([])
                self.assertLess(time.monotonic()-started, 4)
            finally:
                release.set()
                helper.join()

    def test_failed_tool_is_recorded_before_verified_retry(self):
        c=agent.db()
        self.addCleanup(c.close)
        c.execute("insert into agents values('a','a','task','running',0,0,0)")
        run=agent.Run(c,"a")
        run.policy=dict(mode="auto",tools="create_file")
        agent.event(c,"a","user","create a file")
        (self.project/"exists").write_text("unchanged")
        frames=iter([[("create_file",json.dumps(dict(path=name,text="ok")),name)] for name in ["exists","fresh"]]+[[]])

        def ask(history):
            run.truncated=False
            batch=next(frames)
            if not batch:
                agent.event(c,"a","assistant","done")
            return batch

        run.ask=ask
        run.run()
        self.assertEqual(["failed","complete"],[x[0] for x in c.execute("select state from calls order by event_id")])
        self.assertEqual("unchanged",(self.project/"exists").read_text())
        self.assertEqual("ok",(self.project/"fresh").read_text())
