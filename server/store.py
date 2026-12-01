"""Transactional SQLite API for anonymous users and shared appointment rooms."""
import hashlib
import hmac
import json
import math
import re
import secrets
import sqlite3
import time
import uuid
import visits
from contextlib import closing
from pathlib import Path


def now():
    return int(time.time() * 1000)


def uid():
    return str(uuid.uuid4())


def digest(value):
    return hashlib.sha256(value.encode()).hexdigest()


class ApiError(Exception):
    def __init__(self, status, code, message):
        self.status, self.code, self.message = status, code, message


def require(condition, message, status=400, code="INVALID_INPUT"):
    if not condition:
        raise ApiError(status, code, message)


def text(data, key, maximum, optional=False):
    value = data.get(key, "")
    require(isinstance(value, str), key + " must be text")
    value = value.strip()
    require((optional or bool(value)) and len(value) <= maximum, key + " has invalid length")
    require(not any(ord(c) < 32 and c not in '\n\t' for c in value), key + " contains control characters")
    return value


def integer(value, low, high):
    require(type(value) is int and low <= value <= high, "Invalid integer")
    return value


def category(value):
    for word, normalized in [("음식", "식당"), ("식당", "식당"), ("카페", "카페"),
                             ("전시", "전시"), ("문화", "전시"), ("야외", "야외"), ("관광", "야외"), ("쇼핑", "쇼핑")]:
        if word in value:
            return normalized
    return "기타"


ACCESS_LIFETIME = 90 * 86400000
REFRESH_LIFETIME = 365 * 86400000


def normalize_room(room):
    if not isinstance(room.get('revote'), dict):
        room['revote'] = {}
    return room


class Store:
    def __init__(self, path):
        self.path = str(path)
        Path(path).parent.mkdir(parents=True, exist_ok=True)
        with closing(self.connect()) as db:
            db.executescript('''
            PRAGMA journal_mode=WAL;
            CREATE TABLE IF NOT EXISTS users (
                id TEXT PRIMARY KEY, nickname TEXT NOT NULL,
                token_hash TEXT UNIQUE NOT NULL, expires INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS session_refresh (
                user_id TEXT PRIMARY KEY REFERENCES users(id), token_hash TEXT UNIQUE NOT NULL, expires INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS rooms (id TEXT PRIMARY KEY, code TEXT UNIQUE NOT NULL, doc TEXT NOT NULL);
            CREATE TABLE IF NOT EXISTS members (
                room_id TEXT REFERENCES rooms(id) ON DELETE CASCADE,
                user_id TEXT REFERENCES users(id), PRIMARY KEY(room_id,user_id));
            CREATE INDEX IF NOT EXISTS membership_user ON members(user_id);
            CREATE TABLE IF NOT EXISTS messages (
                seq INTEGER PRIMARY KEY AUTOINCREMENT, room_id TEXT REFERENCES rooms(id) ON DELETE CASCADE,
                candidate_id TEXT NOT NULL, user_id TEXT NOT NULL,
                nickname TEXT NOT NULL, body TEXT NOT NULL, created INTEGER NOT NULL);
            CREATE INDEX IF NOT EXISTS message_room ON messages(room_id,candidate_id,seq);
            CREATE TABLE IF NOT EXISTS requests (
                user_id TEXT NOT NULL, request_id TEXT NOT NULL, fingerprint TEXT NOT NULL,
                result TEXT NOT NULL, PRIMARY KEY(user_id,request_id));
            CREATE TABLE IF NOT EXISTS hidden_rooms (
                user_id TEXT NOT NULL REFERENCES users(id),
                room_id TEXT NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
                PRIMARY KEY (user_id, room_id));
            CREATE TABLE IF NOT EXISTS visit_decisions (
                user_id TEXT REFERENCES users(id), room_id TEXT REFERENCES rooms(id),
                decided_at INTEGER NOT NULL, doc TEXT NOT NULL, PRIMARY KEY(user_id,room_id));
            PRAGMA user_version=1;
            ''')

            db.execute('BEGIN IMMEDIATE')
            if 'kind' not in {row['name'] for row in db.execute('PRAGMA table_info(messages)')}:
                db.execute("ALTER TABLE messages ADD COLUMN kind TEXT NOT NULL DEFAULT 'user' CHECK(kind IN ('user','system'))")
            db.commit()

    def connect(self):
        db = sqlite3.connect(self.path, timeout=10, isolation_level=None)
        db.row_factory = sqlite3.Row
        db.execute('PRAGMA foreign_keys=ON')
        return db

    room_order = 'r.rowid'

    def begin(self, db, write):
        db.execute('BEGIN IMMEDIATE' if write else 'BEGIN')

    def call(self, method, path, data=None, token="", request_id="", query=None):
        data = {} if data is None else data
        require(isinstance(data, dict), "Expected JSON object")
        query = query or {}
        with closing(self.connect()) as db:
            self.begin(db, method != 'GET')
            try:
                if method == 'POST' and path == '/v1/sessions':
                    nickname = text(data, 'nickname', 20)
                    token = secrets.token_urlsafe(32)
                    result = dict(id=uid(), nickname=nickname, token=token, expiresAt=now()+ACCESS_LIFETIME)
                    db.execute('INSERT INTO users VALUES (?,?,?,?)',
                               (result['id'], nickname, digest(token), result['expiresAt']))
                elif method == 'POST' and path == '/v1/session':
                    result = self.refresh_session(db, token)
                else:
                    user = db.execute('SELECT * FROM users WHERE token_hash=? AND expires>?', (digest(token), now())).fetchone() if token else None
                    require(user is not None, "Session expired or missing", 401, "UNAUTHORIZED")
                    mutating = method != 'GET'
                    if mutating:
                        require(bool(re.fullmatch(r'[A-Za-z0-9_-]{16,80}', request_id)), 'Idempotency-Key required')
                        fingerprint = digest(method + path + json.dumps(data, sort_keys=True, allow_nan=False))
                        old = db.execute('SELECT * FROM requests WHERE user_id=? AND request_id=?', (user['id'], request_id)).fetchone()
                        if old:
                            require(old['fingerprint'] == fingerprint, 'Key already used for a different request', 409, 'IDEMPOTENCY_CONFLICT')
                            db.commit()
                            result = json.loads(old['result'])
                            if 'candidates' in result and 'messages' in result:
                                normalize_room(result)
                                for message in result['messages']:
                                    message.setdefault('type', 'user')
                            return result
                    result = self.dispatch(db, user, method, path, data, query)
                    if mutating:
                        db.execute('INSERT INTO requests VALUES (?,?,?,?)',
                                   (user['id'], request_id, fingerprint, json.dumps(result, ensure_ascii=False)))
                db.commit()
                return result
            except Exception:
                db.rollback()
                raise

    def refresh_session(self, db, secret):
        row = db.execute(
            'SELECT u.id,u.nickname,u.token_hash,u.expires FROM session_refresh f JOIN users u ON u.id=f.user_id '
            'WHERE f.token_hash=? AND f.expires>? AND u.expires>0', (digest(secret), now())).fetchone()
        require(row is not None, 'Recovery expired or unregistered', 401, 'REFRESH_UNAUTHORIZED')

        def access_for(expires):
            # Overlapping renewals for the same validity period return the same bearer.
            message = f"moa-access-v1:{row['id']}:{expires}".encode()
            return hmac.new(secret.encode(), message, hashlib.sha256).hexdigest()

        expires = row['expires']
        token = access_for(expires)
        if expires <= now() or not hmac.compare_digest(digest(token), row['token_hash']):
            expires = now() + ACCESS_LIFETIME
            token = access_for(expires)
            db.execute('UPDATE users SET token_hash=?, expires=? WHERE id=?', (digest(token), expires, row['id']))
        return dict(id=row['id'], nickname=row['nickname'], token=token, expiresAt=expires)

    def member_room(self, db, rid, user):
        row = db.execute('SELECT r.doc FROM rooms r JOIN members m ON r.id=m.room_id WHERE r.id=? AND m.user_id=?', (rid, user['id'])).fetchone()
        require(row is not None, 'Room not found', 404, 'NOT_FOUND')
        return normalize_room(json.loads(row['doc']))

    def save(self, db, room):
        room['version'] += 1
        room['updatedAt'] = now()
        db.execute('UPDATE rooms SET doc=? WHERE id=?', (json.dumps(room, ensure_ascii=False, allow_nan=False), room['id']))

    def snapshot(self, db, room):
        result = normalize_room(json.loads(json.dumps(room)))
        result['members'] = [dict(r) for r in db.execute('SELECT u.id,u.nickname FROM users u JOIN members m ON u.id=m.user_id WHERE m.room_id=? ORDER BY u.id', (room['id'],))]
        result['messages'] = self.messages(db, room['id'], '', {'latest': 'true'})['items']
        for c in result['candidates']:
            c['commentCount'] = db.execute('SELECT count(*) AS n FROM messages WHERE room_id=? AND candidate_id=?', (room['id'], c['id'])).fetchone()['n']
        return result

    def messages(self, db, rid, cid, query):
        try:
            after = integer(int(query.get('after', '0')), 0, 2**63-1)
        except (ValueError, TypeError):
            raise ApiError(400, 'INVALID_INPUT', 'Invalid message cursor')
        latest = query.get('latest') == 'true'
        rows = [dict(r) for r in db.execute('SELECT seq,kind AS type,user_id AS "authorId",nickname AS author,body AS text,created AS "createdAt" FROM messages WHERE room_id=? AND candidate_id=? AND seq>? ORDER BY seq '+('DESC' if latest else 'ASC')+' LIMIT 101', (rid, cid, after))]
        for message in rows:
            if message['type'] == 'system':
                message.update(authorId='', author='시스템')
        more = len(rows) > 100
        rows = rows[:100]
        if latest:
            rows.reverse()
        return dict(items=rows, nextAfter=rows[-1]['seq'] if rows else after, hasMore=more)

    def owner(self, room, user):
        require(room['ownerId'] == user['id'], 'Only the room owner can do this', 403, 'FORBIDDEN')

    def version(self, room, data):
        require(type(data.get('version')) is int and data['version'] == room['version'],
                'Room changed; reload before editing', 409, 'VERSION_CONFLICT')

    def dispatch(self, db, user, method, path, data, query):
        if path == '/v1/me':
            if method == 'PATCH':
                nickname = text(data, 'nickname', 20)
                db.execute('UPDATE users SET nickname=? WHERE id=?', (nickname, user['id']))
                for row in db.execute('SELECT r.doc FROM rooms r JOIN members m ON r.id=m.room_id WHERE m.user_id=?', (user['id'],)).fetchall():
                    self.save(db, json.loads(row['doc']))
                return dict(id=user['id'], nickname=nickname)
            if method == 'GET':
                return dict(id=user['id'], nickname=user['nickname'], expiresAt=user['expires'])
        if path == '/v1/session' and method == 'PUT':
            secret = data.get('refreshToken')
            require(isinstance(secret, str) and re.fullmatch(r'rf_[A-Za-z0-9_-]{43}', secret), 'Invalid refreshToken')
            expires = now() + REFRESH_LIFETIME
            db.execute('DELETE FROM session_refresh WHERE user_id=? AND expires<=?', (user['id'], now()))
            db.execute('INSERT INTO session_refresh(user_id,token_hash,expires) VALUES (?,?,?) ON CONFLICT DO NOTHING',
                       (user['id'], digest(secret), expires))
            current = db.execute('SELECT expires FROM session_refresh WHERE user_id=? AND token_hash=?',
                                 (user['id'], digest(secret))).fetchone()
            require(current is not None, 'Recovery credential already registered', 409, 'RECOVERY_CONFLICT')
            return dict(refreshExpiresAt=current['expires'])
        if path == '/v1/session' and method == 'DELETE':
            db.execute('DELETE FROM session_refresh WHERE user_id=?', (user['id'],))
            db.execute('UPDATE users SET expires=0 WHERE id=?', (user['id'],))
            return {'revoked': True}
        visit_path = re.fullmatch(r'/v1/visits/([a-f0-9-]{36})', path)
        if visit_path and method == 'PUT':
            row = db.execute('SELECT doc FROM visit_decisions WHERE user_id=? AND room_id=?',
                             (user['id'],visit_path[1])).fetchone()
            require(row is not None, 'Visit not found', 404, 'NOT_FOUND')
            record = json.loads(row['doc'])
            require(data.get('revision') == record['revision'], 'Visit changed', 409, 'VERSION_CONFLICT')
            record['places'] = visits.select(record['options'], data.get('candidateIds'))
            record['mode'] = 'manual' if record['places'] else 'skip'
            record['revision'] += 1
            db.execute('UPDATE visit_decisions SET doc=? WHERE user_id=? AND room_id=?',
                       (json.dumps(record, ensure_ascii=False), user['id'],visit_path[1]))
            return record
        if path == '/v1/visits' and method == 'GET':
            return visits.agenda(db, user['id'], now())
        if path == '/v1/rooms':
            if method == 'GET':
                items = []
                rows = db.execute(
                    'SELECT r.doc FROM rooms r JOIN members m ON r.id=m.room_id '
                    'WHERE m.user_id=? AND NOT EXISTS ('
                    'SELECT 1 FROM hidden_rooms h WHERE h.user_id=m.user_id AND h.room_id=r.id'
                    ') ORDER BY ' + self.room_order + ' DESC',
                    (user['id'],))
                for row in rows:
                    room = json.loads(row['doc'])
                    summary = {k: room[k] for k in ('id', 'code', 'name', 'appointmentAtMillis', 'ownerId', 'status', 'version', 'updatedAt')}
                    summary['memberCount'] = db.execute('SELECT count(*) AS n FROM members WHERE room_id=?', (room['id'],)).fetchone()['n']
                    summary['candidateCount'], summary['courseCount'] = len(room['candidates']), len(room['course'])
                    items.append(summary)
                return {'items': items}
            if method == 'POST':
                require(db.execute('SELECT count(*) AS n FROM members WHERE user_id=?', (user['id'],)).fetchone()['n'] < 100, 'Room limit reached', 409, 'LIMIT_REACHED')
                name = text(data, 'name', 80)
                appointment = integer(data.get('appointmentAtMillis'), 1, 4102444800000)
                while True:
                    code = ''.join(secrets.choice('ABCDEFGHJKMNPQRSTUVWXYZ23456789') for _ in range(5))
                    if any(c.isdigit() for c in code) and any(c.isalpha() for c in code) and not db.execute('SELECT 1 FROM rooms WHERE code=?', (code,)).fetchone():
                        break
                room = dict(id=uid(), code=code, name=name, appointmentAtMillis=appointment, ownerId=user['id'],
                            status='후보 모으는 중', version=1, updatedAt=now(), candidates=[], course=[], revote={}, revoteWinners={}, round=0)
                db.execute('INSERT INTO rooms(id,code,doc) VALUES (?,?,?)', (room['id'], code, json.dumps(room)))
                db.execute('INSERT INTO members VALUES (?,?)', (room['id'], user['id']))
                return self.snapshot(db, room)
        if path == '/v1/rooms/join' and method == 'POST':
            code = re.sub(r'[\s-]', '', text(data, 'code', 40)).upper()
            row = db.execute('SELECT doc FROM rooms WHERE code=?', (code,)).fetchone()
            require(row is not None, 'Invite code not found', 404, 'NOT_FOUND')
            room = json.loads(row['doc'])
            if not db.execute('SELECT 1 FROM members WHERE room_id=? AND user_id=?', (room['id'], user['id'])).fetchone():
                require(room['status'] != '취소', 'Appointment cancelled', 409, 'ROOM_CANCELLED')
                require(db.execute('SELECT count(*) AS n FROM members WHERE room_id=?', (room['id'],)).fetchone()['n'] < 50, 'Room is full', 409, 'LIMIT_REACHED')
                require(db.execute('SELECT count(*) AS n FROM members WHERE user_id=?', (user['id'],)).fetchone()['n'] < 100, 'Room limit reached', 409, 'LIMIT_REACHED')
                db.execute('INSERT INTO members VALUES (?,?)', (room['id'], user['id']))
                self.save(db, room)
            return self.snapshot(db, room)
        parts = path.strip('/').split('/')
        require(len(parts) >= 3 and parts[:2] == ['v1', 'rooms'], 'Endpoint not found', 404, 'NOT_FOUND')
        room = self.member_room(db, parts[2], user)
        tail = parts[3:]
        if not tail and method == 'GET':
            if 'since' in query:
                since = query['since']
                require(isinstance(since, str) and re.fullmatch(r'[0-9]{1,19}', since), 'Invalid room version')
                if int(since) == room['version']:
                    return dict(id=room['id'], version=room['version'], unchanged=True)
            return self.snapshot(db, room)
        if tail == ['visits'] and method == 'POST':
            existing = db.execute('SELECT doc FROM visit_decisions WHERE user_id=? AND room_id=?',
                                  (user['id'],room['id'])).fetchone()
            if existing:
                return json.loads(existing['doc'])
            self.version(room, data)
            require(visits.due(room, now()), 'Not a past confirmed appointment', 409, 'VISIT_NOT_DUE')
            selected = data.get('candidateIds')
            options = visits.choices(room)
            places = visits.select(options, selected)
            mode = data.get('mode', 'manual')
            require(mode in ('manual', 'auto', 'skip'), 'Invalid visit mode')
            require(mode != 'skip' or not selected, 'Skipped visits must be empty')
            record = dict(roomId=room['id'], name=room['name'], appointmentAtMillis=room['appointmentAtMillis'],
                          mode=mode, places=places, options=options, revision=1)
            db.execute('INSERT INTO visit_decisions(user_id,room_id,decided_at,doc) VALUES (?,?,?,?)',
                       (user['id'],room['id'],now(),json.dumps(record,ensure_ascii=False)))
            return record
        if tail == ['hide'] and method == 'POST':
            require(visits.is_past_appointment(room['appointmentAtMillis'], now()),
                    'Only past appointments can be removed', 409, 'ROOM_NOT_PAST')
            db.execute(
                'INSERT INTO hidden_rooms (user_id, room_id) VALUES (?, ?) '
                'ON CONFLICT (user_id, room_id) DO NOTHING',
                (user['id'], room['id']))
            return {'hidden': True}
        if tail == ['leave'] and method == 'POST':
            require(room['status'] == '취소' or user['id'] != room['ownerId'], 'Transfer ownership before leaving', 409, 'TRANSFER_FIRST')
            db.execute('DELETE FROM members WHERE room_id=? AND user_id=?', (room['id'],user['id']))
            for c in room['candidates']:
                for key in ('voters','revoters'):
                    if user['id'] in c[key]:
                        c[key].remove(user['id'])
            self.save(db,room)
            return {'left': True}
        if room['status'] == '취소' and method != 'GET':
            raise ApiError(409, 'ROOM_CANCELLED', 'Appointment cancelled')
        if tail == ['schedule'] and method == 'PUT':
            self.owner(room,user)
            self.version(room,data)
            room['appointmentAtMillis'] = integer(data.get('appointmentAtMillis'),1,4102444800000)
        elif tail == ['cancel'] and method == 'POST':
            self.owner(room,user)
            self.version(room,data)
            room['status'] = '취소'
        elif method == 'DELETE' and (len(tail)==2 and tail[0]=='messages' or
                                     len(tail)==4 and tail[0]=='candidates' and tail[2]=='comments'):
            seq = tail[-1]
            require(bool(re.fullmatch(r'[0-9]{1,18}',seq)), 'Invalid message number')
            cid = '' if len(tail)==2 else tail[1]
            row = db.execute('SELECT user_id,kind FROM messages WHERE room_id=? AND candidate_id=? AND seq=?',
                             (room['id'],cid,int(seq))).fetchone()
            require(row is not None,'Message not found',404,'NOT_FOUND')
            require(row['kind']=='user' and row['user_id']==user['id'],'Only the author may delete',403,'FORBIDDEN')
            db.execute('DELETE FROM messages WHERE seq=?',(int(seq),))
        elif tail == ['messages']:
            if method == 'GET':
                return self.messages(db, room['id'], '', query)
            if method == 'POST':
                self.add_message(db, room, '', user, text(data, 'text', 4000))
            else:
                raise ApiError(405, 'METHOD_NOT_ALLOWED', 'Unsupported method')
        elif tail == ['candidates'] and method == 'POST':
            require(not room['revote'], 'Finish revote before changing candidates', 409, 'REVOTE_ACTIVE')
            require(len(room['candidates']) < 100, 'Candidate limit reached', 409, 'LIMIT_REACHED')
            # Explicit allowlist: private notes, visit history and raw shared media never enter a room.
            c = {k: text(data, k, size, optional) for k, size, optional in [
                ('name', 120, False), ('address', 300, False), ('category', 80, False),
                ('region', 120, True), ('source', 80, True), ('providerCategory', 200, True)]}
            c['category'] = category(c['category'])
            c['latitude'], c['longitude'] = data.get('latitude'), data.get('longitude')
            require((c['latitude'] is None) == (c['longitude'] is None), 'Both coordinates are required together')
            for key, limit in [('latitude', 90), ('longitude', 180)]:
                value = c[key]
                require(value is None or (type(value) in (float, int) and math.isfinite(value) and abs(value) <= limit), 'Invalid coordinates')
            for existing in room['candidates']:
                if (existing['name'], existing['address']) == (c['name'], c['address']):
                    return self.snapshot(db, room)
            c.update(id=uid(), addedById=user['id'], addedBy=user['nickname'], voters=[], revoters=[])
            room['candidates'].append(c)
            self.add_message(db, room, '', user, f"{user['nickname']}님이 후보 ‘{c['name']}’을 추가했어요.", 'system')
        elif len(tail) >= 2 and tail[0] == 'candidates':
            c = next((c for c in room['candidates'] if c['id'] == tail[1]), None)
            require(c is not None, 'Candidate not found', 404, 'NOT_FOUND')
            action = tail[2:]
            if not action and method == 'DELETE':
                require(user['id'] in (room['ownerId'], c['addedById']), 'Only author or owner can remove candidate', 403, 'FORBIDDEN')
                self.version(room, data)
                require(not room['revote'], 'Finish revote before deleting', 409, 'REVOTE_ACTIVE')
                room['candidates'].remove(c)
                room['course'] = [s for s in room['course'] if s['candidateId'] != c['id']]
                room['status'] = '투표 중' if room['candidates'] else '후보 모으는 중'
                db.execute('DELETE FROM messages WHERE room_id=? AND candidate_id=?', (room['id'], c['id']))
            elif action == ['vote'] and method == 'PUT':
                require(type(data.get('selected')) is bool, 'selected must be boolean')
                require(type(data.get('round')) is int and data['round'] == room['round'], 'Voting round changed', 409, 'ROUND_CONFLICT')
                key = 'revoters' if room['revote'] else 'voters'
                if room['revote']:
                    require(c['id'] in room['revote'].get(c['category'], []), 'Candidate is not in revote', 409, 'NOT_IN_REVOTE')
                    if data['selected'] and c['category'] != '기타':
                        for other in room['candidates']:
                            if other['category'] == c['category'] and user['id'] in other['revoters']:
                                other['revoters'].remove(user['id'])
                if user['id'] in c[key]:
                    c[key].remove(user['id'])
                if data['selected']:
                    c[key].append(user['id'])
                if room['status'] == '후보 모으는 중':
                    room['status'] = '투표 중'
            elif action == ['comments']:
                if method == 'GET':
                    return self.messages(db, room['id'], c['id'], query)
                require(method == 'POST', 'Unsupported method', 405, 'METHOD_NOT_ALLOWED')
                self.add_message(db, room, c['id'], user, text(data, 'text', 4000))
            else:
                raise ApiError(404, 'NOT_FOUND', 'Endpoint not found')
        elif tail == ['draft'] and method == 'POST':
            self.owner(room, user)
            self.version(room, data)
            require(not room['course'], 'Clear the existing course before drafting again', 409, 'COURSE_EXISTS')
            self.draft(room)
        elif tail == ['course'] and method == 'PUT':
            self.owner(room, user)
            self.version(room, data)
            require(not room['revote'], 'Finish revote first', 409, 'REVOTE_ACTIVE')
            stops = data.get('stops')
            require(isinstance(stops, list) and len(stops) <= 100, 'Invalid course')
            ids = set()
            course = []
            for stop in stops:
                require(isinstance(stop, dict), 'Invalid stop')
                cid, at = text(stop, 'candidateId', 36), text(stop, 'time', 5, True)
                require(cid not in ids and any(c['id'] == cid for c in room['candidates']), 'Unknown or duplicate candidate')
                require(not at or bool(re.fullmatch(r'(?:[01]\d|2[0-3]):[0-5]\d', at)), 'Invalid time')
                ids.add(cid)
                course.append(dict(candidateId=cid, time=at))
            room['course'], room['status'] = course, '투표 중'
            room['revoteWinners'] = {}
        elif tail == ['confirm'] and method == 'POST':
            self.owner(room, user)
            self.version(room, data)
            require(room['course'] and not room['revote'], 'Course is empty or revote is active', 409, 'COURSE_NOT_READY')
            room['status'] = '확정'
        elif tail == ['owner'] and method == 'PUT':
            self.owner(room, user)
            self.version(room, data)
            target = text(data, 'userId', 36)
            require(db.execute('SELECT 1 FROM members WHERE room_id=? AND user_id=?', (room['id'], target)).fetchone() is not None, 'New owner must be a member')
            room['ownerId'] = target
        else:
            raise ApiError(404, 'NOT_FOUND', 'Endpoint not found')
        self.save(db, room)
        return self.snapshot(db, room)

    def add_message(self, db, room, cid, user, body, kind='user'):
        db.execute('INSERT INTO messages(room_id,candidate_id,user_id,nickname,body,created,kind) VALUES (?,?,?,?,?,?,?)',
                   (room['id'], cid, user['id'], user['nickname'], body, now(), kind))

    def draft(self, room):
        def top(candidates, key):
            maximum = max((len(c[key]) for c in candidates), default=0)
            return [c for c in candidates if len(c[key]) == maximum] if maximum else []
        if room['revote']:
            for cat, ids in list(room['revote'].items()):
                tied = [c for c in room['candidates'] if c['id'] in ids]
                leaders = top(tied, 'revoters')
                if len(leaders) == 1:
                    room['revoteWinners'][cat] = leaders[0]['id']
                    del room['revote'][cat]
                else:
                    room['revote'][cat] = [c['id'] for c in leaders or tied]
                    for c in tied:
                        c['revoters'] = []
            if room['revote']:
                room['round'] += 1
                return
        groups = {}
        for c in room['candidates']:
            groups.setdefault(c['category'], []).append(c)
        picks = []
        for cat, candidates in groups.items():
            winner = next((c for c in candidates if c['id'] == room['revoteWinners'].get(cat)), None)
            leaders = [winner] if winner else top(candidates, 'voters')
            if len(leaders) == 1:
                picks.extend(leaders)
            elif len(leaders) > 1:
                room['revote'][cat] = [c['id'] for c in leaders]
                for c in leaders:
                    c['revoters'] = []
        if room['revote']:
            room['status'] = '재투표 중'
            room['round'] += 1
            return
        require(picks, 'No voted candidates', 409, 'NO_VOTES')
        picks.sort(key=lambda c: 0 if c['category'] == '식당' else 2 if c['category'] == '카페' else 1)
        room['course'] = [dict(candidateId=c['id'], time='') for c in picks]
        room['revoteWinners'] = {}
        room['status'] = '투표 중'
        room['round'] += 1
