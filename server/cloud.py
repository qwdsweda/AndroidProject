"""RunPod load-balancing worker. No writable application state on the container disk."""
import hmac
import json
import os
import time
from collections import deque
from http import HTTPStatus
from threading import Lock
from urllib.parse import parse_qs

import psycopg
from place_search import SearchError, search_naver
from postgres_store import PostgresStore
from store import ApiError
from identify import identify


def create_app():
    store = PostgresStore(os.environ['DATABASE_URL'])
    key = os.environ['MOA_ORIGIN_SECRET'].encode()
    if len(key) < 32:
        raise RuntimeError('Set a random MOA_ORIGIN_SECRET (32+ characters)')
    # Probe once per worker instance. Never silently start an empty SQLite database.
    if not store.ready():
        raise RuntimeError('Apply PostgreSQL migrations 001 through 004 before starting the worker')
    buckets = {'search': deque(), 'api': deque(), 'sessions': deque()}
    lock = Lock()

    def limit(bucket, maximum):
        with lock:
            now = time.monotonic()
            calls = buckets[bucket]
            while calls and calls[0] <= now - 60:
                calls.popleft()
            if len(calls) >= maximum:
                raise ApiError(429, 'RATE_LIMITED', 'Please retry later')
            calls.append(now)

    def dispatch(env):
        path, method = env['PATH_INFO'], env['REQUEST_METHOD']
        if path in ('/ping', '/health') and method == 'GET':
            return {'status': 'ok'}
        if not hmac.compare_digest(env.get('HTTP_X_MOA_ORIGIN', '').encode(), key):
            raise ApiError(403, 'FORBIDDEN', 'Gateway required')
        query = {k: v[0] for k, v in parse_qs(env.get('QUERY_STRING',''), max_num_fields=16, keep_blank_values=True).items()}
        if path == '/v1/places/search' and method == 'GET':
            term = query.get('query','').strip()
            if not 1 <= len(term) <= 100 or any(ord(c) < 32 for c in term):
                raise ApiError(400, 'INVALID_INPUT', 'Invalid search query')
            limit('search', 60)
            return {'items': search_naver(term)}
        limit('api', 600)
        if method == 'POST' and path in ('/v1/sessions', '/v1/session'):
            limit('sessions', 30)
        size = int(env.get('CONTENT_LENGTH') or 0)
        if not 0 <= size <= 65536:
            raise ApiError(413, 'BODY_TOO_LARGE', 'Maximum size is 64 KiB')
        data = {}
        if size or env.get('wsgi.input_terminated'):
            raw = env['wsgi.input'].read(size if size else 65537)
            if len(raw) > 65536:
                raise ApiError(413, 'BODY_TOO_LARGE', 'Maximum size is 64 KiB')
            if raw:
                if env.get('CONTENT_TYPE','').split(';')[0].strip().lower() != 'application/json':
                    raise ApiError(415, 'UNSUPPORTED_MEDIA_TYPE', 'Expected JSON')
                data = json.loads(raw)
                if not isinstance(data, dict):
                    raise ValueError('Expected object')
                json.dumps(data, allow_nan=False)
        if path == '/v1/places/identify' and method == 'POST':
            store.call('GET', '/v1/me', token=env.get('HTTP_X_MOA_SESSION',''))
            limit('search', 60)
            return identify(data)
        return store.call(method, path, data, env.get('HTTP_X_MOA_SESSION',''),
                          env.get('HTTP_IDEMPOTENCY_KEY',''), query)

    def application(env, respond):
        status = 200
        try:
            result = dispatch(env)
        except SearchError as e:
            status, result = e.status, {'error': {'code': 'SEARCH_UNAVAILABLE', 'message': e.message}}
        except ApiError as e:
            status, result = e.status, {'error': {'code': e.code, 'message': e.message}}
        except (ValueError, RecursionError):
            status, result = 400, {'error': {'code':'INVALID_INPUT','message':'Invalid input'}}
        except psycopg.Error:
            status, result = 503, {'error': {'code':'STORAGE_UNAVAILABLE','message':'Retry later'}}
        body = json.dumps(result, ensure_ascii=False).encode()
        respond(f'{status} {HTTPStatus(status).phrase}', [('Content-Type','application/json; charset=utf-8'),
                ('Cache-Control','no-store'),('Content-Length',str(len(body)))])
        return [body]
    return application


app = create_app()
