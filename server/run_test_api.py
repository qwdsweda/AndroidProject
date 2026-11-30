"""Disposable backend for Android integration tests. Uses a fresh temporary database."""
import argparse
import tempfile
from pathlib import Path
from threading import Lock
from api import make_server
from store import ApiError


def fail_first_nickname_save(store):
    # Each new nickname gets one failed write per test account. A retry uses the real storage path.
    original = store.call
    failed = set()
    lock = Lock()

    def call(method, path, data=None, token="", request_id="", query=None):
        if method == "PATCH" and path == "/v1/me":
            change = (token, data["nickname"])
            with lock:
                if change not in failed:
                    failed.add(change)
                    raise ApiError(503, "WORKER_UNAVAILABLE", "Nickname test")
        return original(method, path, data, token, request_id, query)

    store.call = call


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--port', type=int, default=8766)
    parser.add_argument('--fail-first-nickname', action='store_true')
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix='moa-test-') as temp:
        with make_server(Path(temp) / 'test.sqlite3', args.port) as server:
            if args.fail_first_nickname:
                fail_first_nickname_save(server.store)
            print(f'Disposable test API: http://127.0.0.1:{server.server_port}', flush=True)
            try:
                server.serve_forever()
            except KeyboardInterrupt:
                pass
