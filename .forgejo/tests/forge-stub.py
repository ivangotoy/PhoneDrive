"""Offline stand-in for the forge API that apk-ci.sh release mode calls, for tests/build-mode.sh only.

    python3 -I forge-stub.py <dir> [<repo name>=<fault> ...]

Listens on 127.0.0.1 (port written to <dir>/port), keeps one release per repo test/<name> and appends each
request to <dir>/<name>.log as "METHOD path" (PATCH and POST /releases add their JSON body). Faults:
  shadiff     the asset download returns other bytes
  foreignurl  the asset browser_download_url is on another host
  tagexists   the tag exists before the release is made
  tagwrong    the published tag points at another commit
POST /shutdown stops it.
"""
import email
import email.policy
import json
import os
import sys
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

DIR = sys.argv[1]
FAULTS = dict(a.split("=", 1) for a in sys.argv[2:])
RELEASES = {}
LOCK = threading.Lock()


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def reply(self, code, obj=None, raw=None):
        data = raw if raw is not None else (json.dumps(obj).encode() if obj is not None else b"")
        self.send_response(code)
        self.send_header("Content-Type", "application/octet-stream" if raw is not None else "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def body(self):
        return self.rfile.read(int(self.headers.get("Content-Length") or 0))

    def handle_any(self, method):
        path = self.path.split("?", 1)[0]
        data = self.body() if method in ("POST", "PATCH") else b""
        if method == "POST" and path == "/shutdown":
            self.reply(200, {})
            threading.Thread(target=self.server.shutdown).start()
            return
        parts = path.strip("/").split("/")
        if parts[0] == "attachments" and len(parts) == 2:
            name, rest = parts[1], []
        elif parts[:4] == ["api", "v1", "repos", "test"] and len(parts) > 5:
            name, rest = parts[4], parts[5:]
        else:
            return self.reply(404, {"message": "not found"})
        fault = FAULTS.get(name, "")
        with LOCK:
            with open(os.path.join(DIR, name + ".log"), "a") as log:
                extra = (" " + data.decode()) if method == "PATCH" or rest == ["releases"] else ""
                log.write(f"{method} {path}{extra}\n")
            rel = RELEASES.get(name)
            base = f"http://{self.headers['Host']}"
            if parts[0] == "attachments":
                if not rel or "asset" not in rel:
                    return self.reply(404, {"message": "no asset"})
                return self.reply(200, raw=rel["asset"] + (b"x" if fault == "shadiff" else b""))
            if method == "GET" and rest[:2] == ["releases", "tags"]:
                return self.reply(404, {"message": "no release"})
            if method == "GET" and rest[0] == "tags":
                if fault == "tagexists":
                    return self.reply(200, {"name": rest[1], "commit": {"sha": "0" * 40}})
                if not rel or rel["draft"]:
                    return self.reply(404, {"message": "no tag"})
                sha = "f" * 40 if fault == "tagwrong" else rel["target"]
                return self.reply(200, {"name": rest[1], "commit": {"sha": sha}})
            if method == "POST" and rest == ["releases"]:
                req = json.loads(data)
                RELEASES[name] = {"id": 1, "draft": req["draft"], "target": req["target_commitish"],
                                  "tag": req["tag_name"], "body": req["body"]}
                return self.reply(201, {"id": 1})
            if not rel or rest[:2] != ["releases", "1"]:
                return self.reply(404, {"message": "no release"})
            if method == "POST" and rest[2:] == ["assets"]:
                msg = email.message_from_bytes(
                    b"Content-Type: " + self.headers["Content-Type"].encode() + b"\r\n\r\n" + data,
                    policy=email.policy.default)
                rel["asset"] = next(p.get_payload(decode=True) for p in msg.iter_parts()
                                    if p.get_param("name", header="content-disposition") == "attachment")
                return self.reply(201, {"id": 7})
            if method == "GET" and rest[2:] == ["assets", "7"]:
                host = "http://example.invalid" if fault == "foreignurl" else base
                return self.reply(200, {"id": 7, "browser_download_url": f"{host}/attachments/{name}"})
            if method == "GET" and len(rest) == 2:
                return self.reply(200, {"id": 1, "draft": rel["draft"], "tag_name": rel["tag"]})
            if method == "PATCH" and len(rest) == 2:
                req = json.loads(data)
                rel["draft"] = req.get("draft", rel["draft"])
                rel["target"] = req.get("target_commitish", rel["target"])
                return self.reply(200, {"id": 1, "draft": rel["draft"]})
            if method == "DELETE" and len(rest) == 2:
                del RELEASES[name]
                return self.reply(204)
            return self.reply(404, {"message": "not found"})

    def do_GET(self):
        self.handle_any("GET")

    def do_POST(self):
        self.handle_any("POST")

    def do_PATCH(self):
        self.handle_any("PATCH")

    def do_DELETE(self):
        self.handle_any("DELETE")


server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
with open(os.path.join(DIR, "port.tmp"), "w") as f:
    f.write(str(server.server_address[1]))
os.rename(os.path.join(DIR, "port.tmp"), os.path.join(DIR, "port"))
server.serve_forever()
