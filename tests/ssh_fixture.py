"""Opt-in test host for LoopbackTest. Requires Paramiko and an isolated test account.
Listens only on IPv4 loopback. Authentication keys and files are temporary.
Pass --ed25519 for an Ed25519-only host instead of RSA (requires ssh-keygen).
Run the printed command from the repo, then interrupt this process.
"""
import os, pathlib, sys, threading, subprocess, socket, secrets, hashlib, base64, json, contextlib
import tempfile
import paramiko
fixture=tempfile.TemporaryDirectory(prefix="tfm-ssh-")
base=pathlib.Path(fixture.name)
(base / "project").mkdir()
os.umask(0o077)
if "--ed25519" in sys.argv:
    subprocess.run(["ssh-keygen", "-q", "-t", "ed25519", "-N", "", "-f", str(base/"host")], check=True)
    host=paramiko.Ed25519Key.from_private_key_file(str(base/"host"))
else:
    host=paramiko.RSAKey.generate(2048)
user=paramiko.RSAKey.generate(2048)
secret=secrets.token_urlsafe(24)
user.write_private_key_file(str(base/"key.pem"))
fingerprint="SHA256:"+base64.b64encode(hashlib.sha256(host.asbytes()).digest()).decode().rstrip("=")
sock=socket.socket()
sock.bind(("127.0.0.1",0))
sock.listen(10)
(base/"config").write_text(json.dumps(dict(host_type=host.get_name(),port=sock.getsockname()[1],password=secret,pin=fingerprint)))
(base/"hello.txt").write_text("before")


class Server(paramiko.ServerInterface):
    def check_auth_password(self,username,password):
        if username=="tfm" and password==secret: return paramiko.AUTH_SUCCESSFUL
        return paramiko.AUTH_FAILED
    def check_auth_publickey(self,username,key):
        if username=="tfm" and key==user: return paramiko.AUTH_SUCCESSFUL
        return paramiko.AUTH_FAILED
    def get_allowed_auths(self,user): return "publickey,password"
    def check_channel_request(self,kind,chanid):
        return paramiko.OPEN_SUCCEEDED if kind=="session" else paramiko.OPEN_FAILED_ADMINISTRATIVELY_PROHIBITED
    def check_channel_pty_request(self,ch,term,width,height,*unused):
        ch.terminal = term
        ch.size = (width, height)
        return True
    def check_channel_window_change_request(self,ch,width,height,*unused):
        ch.size = (width, height)
        return True
    def check_channel_exec_request(self,ch,cmd):
        if hasattr(ch, 'terminal'):
            def echo():
                try:
                    ch.sendall(ch.terminal + b" %dx%d\r\n" % ch.size)
                    while data := ch.recv(16384):
                        if data == b"\x05":
                            ch.sendall(b"%dx%d" % ch.size)
                        else:
                            ch.sendall(data)
                finally:
                    ch.close()
            threading.Thread(target=echo,daemon=True).start()
            return True
        def work():
            buf=b""
            while True:
                part=ch.recv(16384)
                if not part: break
                buf+=part
            proc=subprocess.run(cmd.decode(),shell=True,input=buf,capture_output=True,timeout=40,cwd=base,
                env={"PATH":"/usr/bin:/bin","HOME":str(base),"LANG":"C.UTF-8"})
            if proc.stdout: ch.sendall(proc.stdout)
            if proc.stderr: ch.sendall_stderr(proc.stderr)
            ch.send_exit_status(proc.returncode)
            ch.close()
        threading.Thread(target=work,daemon=True).start()
        return True
def run(client):
    with contextlib.closing(paramiko.Transport(client)) as t:
        t.add_server_key(host)
        t.start_server(server=Server())
        while t.is_active():
            ch=t.accept(3)
print(f"TFM_LOOPBACK_DIR={base} ./gradlew :app:testDebugUnitTest --tests '*.LoopbackTest' --rerun-tasks", flush=True)
while True:
    client,_=sock.accept()
    threading.Thread(target=run,args=(client,),daemon=True).start()
