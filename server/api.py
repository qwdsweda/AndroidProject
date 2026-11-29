"""Local development API; keep loopback binding, use adb reverse for USB clients."""
import json
import os
import sqlite3
import time
from collections import deque
from http.server import ThreadingHTTPServer
from pathlib import Path
from threading import Lock
from urllib.parse import parse_qs, urlsplit

from place_search import Handler as SearchHandler, load_env
from store import ApiError, Store
from identify import identify
from place_search import SearchError


class ApiHandler(SearchHandler):
    def setup(self):
        super().setup()
        self.connection.settimeout(15)

    def dispatch(self):
        parsed = urlsplit(self.path)
        if self.command == 'GET' and parsed.path in ('/health', '/v1/places/search'):
            return super().do_GET()
        try:
            with self.server.rate_lock:
                current = time.monotonic()
                calls = self.server.rates
                while calls and calls[0] < current-60:
                    calls.popleft()
                if len(calls) >= 600:
                    raise ApiError(429, 'RATE_LIMITED', 'Please retry later')
                calls.append(current)
            if self.headers.get('Transfer-Encoding'):
                raise ApiError(400, 'INVALID_INPUT', 'Transfer-Encoding not supported')
            try:
                length = int(self.headers.get('Content-Length', '0'))
            except ValueError:
                raise ApiError(400, 'INVALID_INPUT', 'Invalid content length')
            if not 0 <= length <= 65536:
                raise ApiError(413, 'BODY_TOO_LARGE', 'Maximum body size is 64 KiB')
            data = {}
            if length:
                if self.headers.get_content_type() != 'application/json':
                    raise ApiError(415, 'UNSUPPORTED_MEDIA_TYPE', 'Expected application/json')
                raw = self.rfile.read(length)
                if len(raw) != length:
                    raise ApiError(400, 'INVALID_INPUT', 'Incomplete body')
                try:
                    def reject_constant(_):
                        raise ValueError('Non-finite number')
                    data = json.loads(raw, parse_constant=reject_constant)
                except (ValueError, UnicodeDecodeError):
                    raise ApiError(400, 'INVALID_JSON', 'Invalid JSON')
            auth = self.headers.get('Authorization', '')
            token = auth[7:] if auth.startswith('Bearer ') else ''
            if parsed.path == '/v1/places/identify' and self.command == 'POST':
                self.server.store.call('GET', '/v1/me', token=token)
                self.reply(200, identify(data))
                return
            result = self.server.store.call(self.command, parsed.path, data, token,
                self.headers.get('Idempotency-Key', ''),
                {key: value[0] for key, value in parse_qs(parsed.query, keep_blank_values=True).items()})
            self.reply(200, result)
        except SearchError as e:
            self.reply(e.status, {'error': {'code': 'SEARCH_UNAVAILABLE', 'message': e.message}})
        except ApiError as e:
            self.reply(e.status, {'error': {'code': e.code, 'message': e.message}})
        except (TimeoutError, ConnectionError):
            self.close_connection = True
        except sqlite3.OperationalError:
            self.reply(503, {'error': {'code': 'STORAGE_UNAVAILABLE', 'message': 'Please retry later'}})
        except Exception:
            # Do not expose database paths, SQL, credentials or request content.
            self.reply(500, {'error': {'code': 'INTERNAL_ERROR', 'message': 'Unable to process request'}})

    do_GET = dispatch
    do_POST = dispatch
    do_PUT = dispatch
    do_PATCH = dispatch
    do_DELETE = dispatch


def make_server(path, port=8765):
    server = ThreadingHTTPServer(('127.0.0.1', port), ApiHandler)
    server.store = Store(path)
    server.rates, server.rate_lock = deque(), Lock()
    return server


if __name__ == '__main__':
    load_env(Path(__file__).with_name('.env'))
    os.umask(0o077)
    path = os.environ.get('MOA_DB_PATH', str(Path(__file__).with_name('data') / 'moa.sqlite3'))
    with make_server(path, int(os.environ.get('PLACE_SEARCH_PORT', '8765'))) as server:
        print('Moa API ready on loopback port ' + str(server.server_port), flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass
