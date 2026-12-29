#!/usr/bin/env python3
"""Relay server (stdlib only).

Rooms are keyed by a pair code + secret created on the receiver phone.
The sender phone POSTs /push, the receiver phone GETs /poll.

Run:  python server.py [--port 8080] [--file data.json]
In production put it behind HTTPS (reverse proxy) — the Android app
talks plain HTTP to whatever URL you type in, so use an https:// URL there.
"""
import argparse
import json
import os
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

LOCK = threading.Lock()
# code -> {"secret": str, "next_id": int, "messages": [ {...} ]}
ROOMS = {}
DATA_FILE = None


def save_locked():
    if not DATA_FILE:
        return
    tmp = DATA_FILE + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(ROOMS, f, ensure_ascii=False)
    os.replace(tmp, DATA_FILE)


def load():
    if DATA_FILE and os.path.exists(DATA_FILE):
        try:
            with open(DATA_FILE, encoding="utf-8") as f:
                ROOMS.update(json.load(f))
        except Exception as e:
            print("warning: could not load data file:", e)


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        pass  # quiet

    def _json(self, obj, status=200):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        u = urlparse(self.path)
        if u.path == "/health":
            return self._json({"ok": True})
        if u.path == "/poll":
            q = parse_qs(u.query)
            code = (q.get("code") or [""])[0]
            secret = (q.get("secret") or [""])[0]
            try:
                after = int((q.get("after") or ["0"])[0])
            except ValueError:
                after = 0
            if not code or not secret:
                return self._json({"error": "code and secret required"}, 400)
            with LOCK:
                room = ROOMS.get(code)
                if room is None:
                    return self._json({"messages": [], "next": after})
                if room["secret"] != secret:
                    return self._json({"error": "bad secret"}, 403)
                msgs = [m for m in room["messages"] if m["id"] > after]
                return self._json({"messages": msgs, "next": room["next_id"] - 1})
        return self._json({"error": "not found"}, 404)

    def do_POST(self):
        u = urlparse(self.path)
        if u.path != "/push":
            return self._json({"error": "not found"}, 404)
        try:
            n = int(self.headers.get("Content-Length") or 0)
            data = json.loads(self.rfile.read(n).decode("utf-8") or "{}")
        except Exception:
            return self._json({"error": "bad json"}, 400)
        code = str(data.get("code") or "").strip()
        secret = str(data.get("secret") or "").strip()
        text = str(data.get("text") or "").strip()
        if not code or not secret or not text:
            return self._json({"error": "code, secret and text required"}, 400)
        with LOCK:
            room = ROOMS.get(code)
            if room is None:
                room = {"secret": secret, "next_id": 1, "messages": []}
                ROOMS[code] = room
            elif room["secret"] != secret:
                return self._json({"error": "bad secret"}, 403)
            msg = {
                "id": room["next_id"],
                "chat": str(data.get("chat") or "MAX"),
                "author": str(data.get("author") or ""),
                "text": text,
                "ts": data.get("ts") or int(time.time() * 1000),
            }
            room["next_id"] += 1
            room["messages"].append(msg)
            room["messages"] = room["messages"][-1000:]
            save_locked()
            return self._json({"ok": True, "id": msg["id"]})


def main():
    global DATA_FILE
    ap = argparse.ArgumentParser()
    ap.add_argument("--port", type=int, default=8080)
    ap.add_argument("--host", default="0.0.0.0")
    ap.add_argument("--file", default="data.json")
    args = ap.parse_args()
    DATA_FILE = args.file
    load()
    print(f"Maxless relay on http://{args.host}:{args.port}  (data: {DATA_FILE})")
    ThreadingHTTPServer((args.host, args.port), Handler).serve_forever()


if __name__ == "__main__":
    main()
