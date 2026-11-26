"""Local development proxy. NAVER credentials never leave this process.

Run: python3 server/place_search.py
Only binds to loopback. Use emulator 10.0.2.2 or adb reverse for a USB device.
"""
import html
import json
import math
import os
import re
import socket
import time
from collections import deque
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Lock
from urllib.error import HTTPError, URLError
from urllib.parse import parse_qs, urlencode, urlsplit
from urllib.request import Request, urlopen


def load_env(path):
    if path.exists():
        for line in path.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, value = line.split("=", 1)
            os.environ.setdefault(key.strip(), value.strip().strip('"').strip("'"))


def plain(value):
    return html.unescape(re.sub(r"<[^>]*>", "", str(value or ""))).strip()


def coordinate(value, limit):
    number = float(value)
    # Current Local Search returns WGS84 degrees multiplied by 10^7.
    if abs(number) > limit:
        number /= 10_000_000
    if not math.isfinite(number) or abs(number) > limit:
        raise ValueError("Invalid coordinates")
    return number


def normalize(items):
    results, seen = [], set()
    for item in items[:5]:
        try:
            name = plain(item.get("title"))
            address = plain(item.get("roadAddress")) or plain(item.get("address"))
            lat = coordinate(item["mapy"], 90)
            lng = coordinate(item["mapx"], 180)
            # Do not mistake obsolete KATECH examples or missing coordinates for Korean places.
            if not name or not address or not (31 <= lat <= 44.5 and 122 <= lng <= 133):
                continue
            identity = (name, address)
            if identity in seen:
                continue
            seen.add(identity)
            results.append(dict(name=name, address=address, lotAddress=plain(item.get('address')), category=plain(item.get("category")),
                                latitude=lat, longitude=lng))
        except (TypeError, KeyError, ValueError):
            continue
    return results


class SearchError(Exception):
    def __init__(self, status, message):
        self.status, self.message = status, message


def search_naver(query):
    client_id = os.environ.get("NAVER_SEARCH_CLIENT_ID", "")
    secret = os.environ.get("NAVER_SEARCH_CLIENT_SECRET", "")
    if not client_id or not secret:
        raise SearchError(503, "Search credentials are not configured")
    url = "https://naverapihub.apigw.ntruss.com/search/v1/local?" + urlencode(
        dict(query=query, display=5, start=1, sort="random", format="json"))
    request = Request(url, headers={"X-NCP-APIGW-API-KEY-ID": client_id,
                                   "X-NCP-APIGW-API-KEY": secret, "Accept": "application/json"})
    try:
        with urlopen(request, timeout=8) as response:
            body = response.read(262145)
        if len(body) > 262144:
            raise ValueError("Response too large")
        items = json.loads(body)["items"]
        if not isinstance(items, list):
            raise ValueError("Invalid items")
        return normalize(items)
    except HTTPError as error:
        status = 429 if error.code == 429 else 503 if error.code in (401, 403) else 502
        raise SearchError(status, "NAVER search is unavailable") from None
    except (URLError, TimeoutError, socket.timeout, ValueError, KeyError, TypeError):
        raise SearchError(502, "Unable to read NAVER search results") from None


class Handler(BaseHTTPRequestHandler):
    calls = deque()
    lock = Lock()

    def log_message(self, *_):
        pass  # Never log search terms, credentials, or upstream responses.

    def reply(self, status, data):
        body = json.dumps(data, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        try:
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def do_GET(self):
        parsed = urlsplit(self.path)
        if parsed.path == "/health":
            self.reply(200, {"status": "ok", "configured": bool(os.environ.get("NAVER_SEARCH_CLIENT_ID")
                                                               and os.environ.get("NAVER_SEARCH_CLIENT_SECRET"))})
            return
        if parsed.path != "/v1/places/search":
            self.reply(404, {"error": "Not found"})
            return
        query = parse_qs(parsed.query).get("query", [""])[0].strip()
        if not query or len(query) > 100 or any(ord(char) < 32 for char in query):
            self.reply(400, {"error": "query must contain 1 to 100 characters"})
            return
        now = time.monotonic()
        with self.lock:
            while self.calls and now - self.calls[0] >= 60:
                self.calls.popleft()
            limited = len(self.calls) >= 60
            if not limited:
                self.calls.append(now)
        if limited:
            self.reply(429, {"error": "Too many requests"})
            return
        try:
            self.reply(200, {"items": search_naver(query)})
        except SearchError as error:
            self.reply(error.status, {"error": error.message})


if __name__ == "__main__":
    load_env(Path(__file__).with_name(".env"))
    port = int(os.environ.get("PLACE_SEARCH_PORT", "8765"))
    print(f"Place search proxy: http://127.0.0.1:{port} (Ctrl+C to stop)", flush=True)
    if not os.environ.get("NAVER_SEARCH_CLIENT_ID") or not os.environ.get("NAVER_SEARCH_CLIENT_SECRET"):
        print("Set both search credentials in server/.env before searching.", flush=True)
    try:
        ThreadingHTTPServer(("127.0.0.1", port), Handler).serve_forever()
    except KeyboardInterrupt:
        pass
