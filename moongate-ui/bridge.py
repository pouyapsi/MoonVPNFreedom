#!/usr/bin/env python3
"""Moon VPN Manager — local SSH bridge.

Serves the moongate-ui static files AND a localhost-only JSON+SSE API that
performs REAL SSH work against the user's servers via paramiko.

Security contract (from the project spec):
  * Binds to 127.0.0.1 only — never 0.0.0.0.
  * The SSH password crosses the wire exactly once (the /api/connect body),
    is handed straight to paramiko, and is NEVER stored in the session
    registry, a log line, an SSE frame, or a query string.
  * Credentials persisted to disk are Fernet-encrypted (.moongate/creds.enc);
    the key lives in .moongate/key with 0600 perms.
  * Request bodies are never logged (log_message is silenced).

Run:  python bridge.py --port 8931 --dir .
Fallback: if this is not running, the UI is still served by any static server
and every screen degrades to its built-in simulation.
"""
import argparse
import base64
import json
import os
import queue
import secrets
import stat
import threading
import time
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

try:
    import paramiko
except ImportError:
    paramiko = None

try:
    from cryptography.fernet import Fernet
except ImportError:
    Fernet = None

VERSION = "1"
STATE_DIR = ".moongate"
KEY_FILE = os.path.join(STATE_DIR, "key")
CREDS_FILE = os.path.join(STATE_DIR, "creds.enc")

# ---------------------------------------------------------------------------
# Encrypted credential store (Fernet). Key file is 0600.
# ---------------------------------------------------------------------------
class CredStore:
    def __init__(self):
        self._lock = threading.Lock()
        self._fernet = None
        if Fernet is None:
            return
        os.makedirs(STATE_DIR, exist_ok=True)
        if os.path.exists(KEY_FILE):
            with open(KEY_FILE, "rb") as f:
                key = f.read().strip()
        else:
            key = Fernet.generate_key()
            with open(KEY_FILE, "wb") as f:
                f.write(key)
            try:
                os.chmod(KEY_FILE, stat.S_IRUSR | stat.S_IWUSR)  # 0600
            except OSError:
                pass
        self._fernet = Fernet(key)

    def _load(self):
        if not self._fernet or not os.path.exists(CREDS_FILE):
            return {}
        try:
            with open(CREDS_FILE, "rb") as f:
                raw = self._fernet.decrypt(f.read())
            return json.loads(raw.decode("utf-8"))
        except Exception:
            return {}

    def _save(self, data):
        if not self._fernet:
            return
        blob = self._fernet.encrypt(json.dumps(data).encode("utf-8"))
        with open(CREDS_FILE, "wb") as f:
            f.write(blob)
        try:
            os.chmod(CREDS_FILE, stat.S_IRUSR | stat.S_IWUSR)
        except OSError:
            pass

    def put(self, server_id, record):
        """record: {ip, port, user, password, label} — encrypted at rest."""
        with self._lock:
            data = self._load()
            data[server_id] = record
            self._save(data)

    def get(self, server_id):
        with self._lock:
            return self._load().get(server_id)

    def drop(self, server_id):
        with self._lock:
            data = self._load()
            if server_id in data:
                del data[server_id]
                self._save(data)


CREDS = CredStore()


# ---------------------------------------------------------------------------
# SSH session registry. One paramiko client per sid. Password is NEVER stored.
# ---------------------------------------------------------------------------
class Session:
    def __init__(self, client, meta):
        self.client = client
        self.meta = meta          # {ip, port, user, label} — no password
        self.shells = {}          # shid -> {chan, out_queue, alive}
        self.lock = threading.Lock()
        self.last_used = time.time()


class SessionManager:
    def __init__(self):
        self._sessions = {}       # sid -> Session
        self._by_server = {}      # serverId -> sid
        self._lock = threading.Lock()
        self._reaper()

    def connect(self, server_id, ip, port, user, password, label):
        """Open a paramiko client. `password` stays a local; never stored."""
        if paramiko is None:
            raise RuntimeError("paramiko-missing")
        client = paramiko.SSHClient()
        client.set_missing_host_key_policy(paramiko.AutoAddPolicy())
        client.connect(
            hostname=ip, port=int(port or 22), username=user,
            password=password, timeout=15, banner_timeout=15,
            auth_timeout=15, look_for_keys=False, allow_agent=False,
        )
        transport = client.get_transport()
        if transport:
            transport.set_keepalive(20)
        fp = ""
        key = transport.get_remote_server_key() if transport else None
        if key is not None:
            fp = base64.b64encode(key.get_fingerprint()).decode("ascii")
        sid = "sid_" + secrets.token_urlsafe(16)
        sess = Session(client, {"ip": ip, "port": port, "user": user, "label": label})
        with self._lock:
            # drop any prior session for this server
            old = self._by_server.get(server_id)
            if old and old in self._sessions:
                self._close_locked(old)
            self._sessions[sid] = sess
            self._by_server[server_id] = sid
        # persist connection metadata + password encrypted (not in memory)
        CREDS.put(server_id, {"ip": ip, "port": port, "user": user,
                              "password": password, "label": label})
        return sid, fp

    def sid_for(self, server_id):
        with self._lock:
            return self._by_server.get(server_id)

    def get(self, sid):
        with self._lock:
            s = self._sessions.get(sid)
        if s:
            s.last_used = time.time()
        return s

    def resolve(self, server_id=None, sid=None):
        """Prefer explicit sid; else look up by serverId; else try reconnect
        from the encrypted store so a page reload can resume without re-typing."""
        if sid:
            s = self.get(sid)
            if s:
                return sid, s
        if server_id:
            existing = self.sid_for(server_id)
            if existing:
                s = self.get(existing)
                if s:
                    return existing, s
            rec = CREDS.get(server_id)
            if rec:
                new_sid, _ = self.connect(server_id, rec["ip"], rec["port"],
                                          rec["user"], rec["password"],
                                          rec.get("label", ""))
                return new_sid, self.get(new_sid)
        return None, None

    def disconnect(self, server_id):
        with self._lock:
            sid = self._by_server.pop(server_id, None)
            if sid:
                self._close_locked(sid)

    def _close_locked(self, sid):
        sess = self._sessions.pop(sid, None)
        if not sess:
            return
        for shid, sh in list(sess.shells.items()):
            try:
                sh["chan"].close()
            except Exception:
                pass
        try:
            sess.client.close()
        except Exception:
            pass

    def _reaper(self):
        def loop():
            while True:
                time.sleep(60)
                cutoff = time.time() - 30 * 60
                with self._lock:
                    stale = [sid for sid, s in self._sessions.items()
                             if s.last_used < cutoff and not s.shells]
                    for sid in stale:
                        server = next((k for k, v in self._by_server.items()
                                       if v == sid), None)
                        if server:
                            self._by_server.pop(server, None)
                        self._close_locked(sid)
        threading.Thread(target=loop, daemon=True).start()


SSH = SessionManager()


def scrub(text, secret):
    """Belt-and-suspenders: never let a password reach a log/stream frame."""
    if secret and secret in text:
        return text.replace(secret, "***")
    return text


# ---------------------------------------------------------------------------
# HTTP + SSE handler
# ---------------------------------------------------------------------------
UI_DIR = "."


class Handler(SimpleHTTPRequestHandler):
    def __init__(self, *a, **kw):
        super().__init__(*a, directory=UI_DIR, **kw)

    # Never log request lines — bodies/paths could carry sensitive query data.
    def log_message(self, *a):
        pass

    # ---- small helpers ----
    def _json(self, obj, code=200):
        body = json.dumps(obj).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def _read_json(self):
        length = int(self.headers.get("Content-Length", 0) or 0)
        if not length:
            return {}
        try:
            return json.loads(self.rfile.read(length).decode("utf-8"))
        except Exception:
            return {}

    def _localhost_ok(self):
        """Reject cross-origin / DNS-rebinding hits on the API."""
        host = (self.headers.get("Host") or "").split(":")[0]
        if host not in ("localhost", "127.0.0.1", ""):
            return False
        origin = self.headers.get("Origin")
        if origin:
            oh = urlparse(origin).hostname
            if oh not in ("localhost", "127.0.0.1"):
                return False
        return True

    def _sse_open(self):
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Connection", "keep-alive")
        self.send_header("X-Accel-Buffering", "no")
        self.end_headers()

    def _sse_send(self, event, data):
        try:
            self.wfile.write(f"event: {event}\ndata: {data}\n\n".encode("utf-8"))
            self.wfile.flush()
            return True
        except (BrokenPipeError, ConnectionResetError, OSError):
            return False

    def _sse_comment(self):
        try:
            self.wfile.write(b":\n\n")
            self.wfile.flush()
            return True
        except (BrokenPipeError, ConnectionResetError, OSError):
            return False

    # ---- routing ----
    def do_GET(self):
        parsed = urlparse(self.path)
        if parsed.path.startswith("/api/"):
            if not self._localhost_ok():
                self._json({"error": "forbidden"}, 403)
                return
            self._api_get(parsed)
            return
        super().do_GET()

    def do_POST(self):
        parsed = urlparse(self.path)
        if not parsed.path.startswith("/api/"):
            self._json({"error": "not-found"}, 404)
            return
        if not self._localhost_ok():
            self._json({"error": "forbidden"}, 403)
            return
        self._api_post(parsed)

    # ---- API: GET (health + SSE streams) ----
    def _api_get(self, parsed):
        path = parsed.path
        q = parse_qs(parsed.query)
        if path == "/api/health":
            self._json({"ok": True, "version": VERSION,
                        "paramiko": paramiko is not None,
                        "crypto": Fernet is not None})
            return
        if path == "/api/stream":
            self._stream_exec(q)
            return
        if path == "/api/shell/stream":
            self._shell_stream(q)
            return
        self._json({"error": "not-found"}, 404)

    # ---- API: POST ----
    def _api_post(self, parsed):
        path = parsed.path
        body = self._read_json()
        if path == "/api/connect":
            self._connect(body)
        elif path == "/api/disconnect":
            SSH.disconnect(body.get("serverId"))
            self._json({"ok": True})
        elif path == "/api/exec":
            self._exec(body)
        elif path == "/api/shell/open":
            self._shell_open(body)
        elif path == "/api/shell/input":
            self._shell_input(body)
        elif path == "/api/shell/close":
            self._shell_close(body)
        else:
            self._json({"error": "not-found"}, 404)

    def _connect(self, body):
        pw = body.get("password", "")
        try:
            sid, fp = SSH.connect(
                body.get("serverId"), body.get("ip"), body.get("port", 22),
                body.get("user", "root"), pw, body.get("label", ""))
            self._json({"ok": True, "sid": sid, "fingerprint": fp})
        except RuntimeError as e:
            self._json({"error": str(e)}, 500)
        except Exception as e:
            # Message must not echo the password. paramiko messages don't.
            kind = "auth" if paramiko and isinstance(
                e, paramiko.AuthenticationException) else "unreachable"
            self._json({"error": kind, "detail": type(e).__name__}, 502)
        finally:
            pw = None  # drop local ref

    def _exec(self, body):
        sid, sess = SSH.resolve(body.get("serverId"), body.get("sid"))
        if not sess:
            self._json({"error": "no-session"}, 409)
            return
        cmd = body.get("cmd", "")
        timeout = float(body.get("timeout", 30))
        try:
            with sess.lock:
                stdin, stdout, stderr = sess.client.exec_command(
                    cmd, timeout=timeout, get_pty=False)
                out = stdout.read().decode("utf-8", "replace")
                err = stderr.read().decode("utf-8", "replace")
                code = stdout.channel.recv_exit_status()
            self._json({"exit": code, "stdout": out, "stderr": err, "sid": sid})
        except Exception as e:
            self._json({"error": "exec-failed", "detail": type(e).__name__}, 502)

    # ---- streamed one-shot exec (install steps / long commands) ----
    def _stream_exec(self, q):
        server_id = (q.get("serverId") or [None])[0]
        sid = (q.get("sid") or [None])[0]
        cmd = (q.get("cmd") or [""])[0]
        sid, sess = SSH.resolve(server_id, sid)
        self._sse_open()
        if not sess:
            self._sse_send("error", json.dumps({"code": "no-session"}))
            return
        secret = None  # we never stream the password; nothing to scrub against
        try:
            chan = sess.client.get_transport().open_session()
            chan.settimeout(1.0)
            chan.exec_command(cmd)
        except Exception as e:
            self._sse_send("error", json.dumps({"code": "open-failed",
                                                "detail": type(e).__name__}))
            return
        last_beat = time.time()
        while True:
            got = False
            try:
                if chan.recv_ready():
                    data = chan.recv(4096)
                    if data:
                        got = True
                        b64 = base64.b64encode(data).decode("ascii")
                        if not self._sse_send("data", b64):
                            break
                if chan.recv_stderr_ready():
                    data = chan.recv_stderr(4096)
                    if data:
                        got = True
                        b64 = base64.b64encode(data).decode("ascii")
                        if not self._sse_send("data", b64):
                            break
            except Exception:
                self._sse_send("error", json.dumps({"code": "disconnect"}))
                return
            if chan.exit_status_ready() and not chan.recv_ready() \
                    and not chan.recv_stderr_ready():
                code = chan.recv_exit_status()
                self._sse_send("end", json.dumps({"exit": code}))
                break
            if not got:
                now = time.time()
                if now - last_beat > 15:
                    if not self._sse_comment():
                        break
                    last_beat = now
                time.sleep(0.05)
        try:
            chan.close()
        except Exception:
            pass

    # ---- interactive shell ----
    def _shell_open(self, body):
        sid, sess = SSH.resolve(body.get("serverId"), body.get("sid"))
        if not sess:
            self._json({"error": "no-session"}, 409)
            return
        try:
            chan = sess.client.invoke_shell(term="xterm", width=120, height=34)
            chan.settimeout(0.0)
            shid = "sh_" + secrets.token_urlsafe(10)
            with sess.lock:
                sess.shells[shid] = {"chan": chan, "alive": True}
            self._json({"ok": True, "shid": shid, "sid": sid})
        except Exception as e:
            self._json({"error": "shell-failed", "detail": type(e).__name__}, 502)

    def _shell_input(self, body):
        sid, sess = SSH.resolve(body.get("serverId"), body.get("sid"))
        shid = body.get("shid")
        if not sess or shid not in sess.shells:
            self._json({"error": "no-shell"}, 409)
            return
        data = body.get("data", "")
        try:
            sess.shells[shid]["chan"].send(data)
            self._json({"ok": True})
        except Exception as e:
            self._json({"error": "send-failed", "detail": type(e).__name__}, 502)

    def _shell_close(self, body):
        sid, sess = SSH.resolve(body.get("serverId"), body.get("sid"))
        shid = body.get("shid")
        if sess and shid in sess.shells:
            try:
                sess.shells[shid]["chan"].close()
            except Exception:
                pass
            with sess.lock:
                sess.shells.pop(shid, None)
        self._json({"ok": True})

    def _shell_stream(self, q):
        server_id = (q.get("serverId") or [None])[0]
        sid = (q.get("sid") or [None])[0]
        shid = (q.get("shid") or [None])[0]
        sid, sess = SSH.resolve(server_id, sid)
        self._sse_open()
        if not sess or shid not in sess.shells:
            self._sse_send("error", json.dumps({"code": "no-shell"}))
            return
        chan = sess.shells[shid]["chan"]
        last_beat = time.time()
        while True:
            got = False
            try:
                if chan.recv_ready():
                    data = chan.recv(4096)
                    if data:
                        got = True
                        b64 = base64.b64encode(data).decode("ascii")
                        if not self._sse_send("data", b64):
                            break
            except Exception:
                self._sse_send("error", json.dumps({"code": "disconnect"}))
                break
            if chan.exit_status_ready() and not chan.recv_ready():
                self._sse_send("end", json.dumps({"exit": chan.recv_exit_status()}))
                break
            if not got:
                now = time.time()
                if now - last_beat > 15:
                    if not self._sse_comment():
                        break
                    last_beat = now
                time.sleep(0.03)


def main():
    global UI_DIR
    ap = argparse.ArgumentParser()
    ap.add_argument("--port", type=int, default=8931)
    ap.add_argument("--dir", default=os.path.dirname(os.path.abspath(__file__)))
    args = ap.parse_args()
    UI_DIR = args.dir
    if paramiko is None:
        print("[bridge] WARNING: paramiko not installed — SSH endpoints will error.")
    if Fernet is None:
        print("[bridge] WARNING: cryptography not installed — creds not encrypted.")
    srv = ThreadingHTTPServer(("127.0.0.1", args.port), Handler)
    print(f"[bridge] Moon VPN Manager bridge on http://127.0.0.1:{args.port}")
    print(f"[bridge] serving UI from {os.path.abspath(UI_DIR)}")
    try:
        srv.serve_forever()
    except KeyboardInterrupt:
        print("\n[bridge] shutting down")
        srv.shutdown()


if __name__ == "__main__":
    main()
