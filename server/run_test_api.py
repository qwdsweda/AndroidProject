"""Disposable backend for RoomApiTest. No real credentials or persistent room data."""
import tempfile
from pathlib import Path
from api import make_server

if __name__ == '__main__':
    with tempfile.TemporaryDirectory(prefix='moa-test-') as temp:
        with make_server(Path(temp) / 'test.sqlite3', 8766) as server:
            print('Disposable test API: http://127.0.0.1:8766', flush=True)
            try:
                server.serve_forever()
            except KeyboardInterrupt:
                pass
