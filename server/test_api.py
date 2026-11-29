import concurrent.futures
from contextlib import closing
import json
import secrets
import sqlite3
import tempfile
import threading
import unittest
import uuid
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from api import make_server
from store import ApiError, Store, digest


class BackendTest(unittest.TestCase):
    def make_store(self):
        return Store(self.path)

    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.path = Path(self.temp.name)/'test.sqlite3'
        self.store = self.make_store()
        self.a = self.store.call('POST', '/v1/sessions', {'nickname': '같은이름'})
        self.b = self.store.call('POST', '/v1/sessions', {'nickname': '같은이름'})
        self.outsider = self.store.call('POST', '/v1/sessions', {'nickname': '외부'})
        self.room = self.call('POST', '/v1/rooms', {'name': '테스트 방', 'appointmentAtMillis': 1800000000000})
        self.root = '/v1/rooms/'+self.room['id']

    def tearDown(self):
        self.temp.cleanup()

    def call(self, method, path, data=None, user=None, key=None, query=None):
        return self.store.call(method, path, data, (user or self.a)['token'], key or uuid.uuid4().hex, query)

    def get(self):
        return self.call('GET', self.root)

    def candidate(self, name='가게', address='서울 중구 1', cat='식당', user=None):
        result = self.call('POST', self.root+'/candidates', dict(name=name, address=address, category=cat,
            latitude=37.56, longitude=126.98, sourceNote='개인 메모는 공유 금지', visited=True), user)
        return next(c for c in result['candidates'] if c['name']==name and c['address']==address)

    def vote(self, c, user=None, selected=True):
        return self.call('PUT', self.root+'/candidates/'+c['id']+'/vote',
                         {'selected': selected, 'round': self.get()['round']}, user)

    def join(self):
        return self.call('POST', '/v1/rooms/join', {'code': self.room['code'].lower()}, self.b)

    def draft(self):
        return self.call('POST', self.root+'/draft', {'version': self.get()['version']})

    def test_visit_is_private_revisioned_and_survives_leaving(self):
        self.join()
        c = self.candidate()
        def owner(method, suffix, **data):
            return self.call(method,self.root+suffix,dict(version=self.get()['version'], **data))
        owner('PUT','/schedule',appointmentAtMillis=1)
        owner('PUT','/course',stops=[dict(candidateId=c['id'],time='11:30')])
        owner('POST','/confirm')
        agenda = lambda user: self.call('GET','/v1/visits',user=user)
        self.assertEqual([],agenda(self.outsider)['pending'])
        pending = agenda(self.b)['pending'][0]
        self.assertEqual(c['id'],pending['places'][0]['id'])
        data = dict(version=pending['version'],mode='auto',candidateIds=[c['id']])
        with self.assertRaises(ApiError):
            self.call('POST',self.root+'/visits',dict(data,candidateIds=['another']),self.b)
        receipt = self.call('POST',self.root+'/visits',data,self.b)
        self.assertEqual(receipt,self.call('POST',self.root+'/visits',data,self.b))
        self.assertEqual([],agenda(self.b)['pending'])
        self.assertEqual([],agenda(self.a)['history'])
        self.assertEqual(1,len(agenda(self.a)['pending']))
        self.call('POST',self.root+'/leave',{},self.b)
        self.assertEqual(receipt,agenda(self.b)['history'][0])
        route='/v1/visits/'+self.room['id']
        correction=dict(revision=1,candidateIds=[])
        with self.assertRaises(ApiError): self.call('PUT',route,correction,self.outsider)
        self.assertEqual('skip',self.call('PUT',route,correction,self.b)['mode'])
        with self.assertRaises(ApiError): self.call('PUT',route,correction,self.b)
        self.assertEqual([],agenda(self.b)['history'][0]['places'])

    def test_rescheduled_cancelled_and_author_only_deletion(self):
        self.join()
        c=self.candidate()
        for suffix in ('/messages','/candidates/'+c['id']+'/comments'):
            before = self.call('GET',self.root+suffix)['items']
            self.call('POST',self.root+suffix,{'text':'내 글'},self.b)
            seq=self.call('GET',self.root+suffix)['items'][-1]['seq']
            path=self.root+suffix+'/'+str(seq)
            with self.assertRaises(ApiError): self.call('DELETE',path)
            self.call('DELETE',path,user=self.b)
            self.assertEqual(before,self.call('GET',self.root+suffix)['items'])
        self.call('PUT',self.root+'/course',dict(version=self.get()['version'],stops=[dict(candidateId=c['id'])]))
        self.call('POST',self.root+'/confirm',dict(version=self.get()['version']))
        with self.assertRaises(ApiError): self.call('PUT',self.root+'/schedule',dict(version=self.get()['version'],appointmentAtMillis=1),self.b)
        for instant,expected in ((1,True),(4102444800000,False)):
            self.call('PUT',self.root+'/schedule',dict(version=self.get()['version'],appointmentAtMillis=instant))
            self.assertEqual(expected,bool(self.call('GET','/v1/visits')['pending']))
        self.call('PUT',self.root+'/schedule',dict(version=self.get()['version'],appointmentAtMillis=1))
        self.call('POST',self.root+'/cancel',dict(version=self.get()['version']))
        self.assertEqual([],self.call('GET','/v1/visits')['pending'])
        with self.assertRaises(ApiError):self.call('POST',self.root+'/messages',{'text':'closed'})
        with self.assertRaises(ApiError):self.call('POST','/v1/rooms/join',{'code':self.room['code']},self.outsider)
        self.assertTrue(self.call('POST',self.root+'/leave')['left'])

    def test_persists_across_restart(self):
        c = self.candidate()
        self.vote(c)
        self.call('POST', self.root+'/messages', {'text':'계속 남아요'})
        self.store = self.make_store()
        self.assertEqual('계속 남아요', self.get()['messages'][-1]['text'])
        self.assertEqual([self.a['id']], self.get()['candidates'][0]['voters'])
        with closing(self.store.connect()) as db:
            self.store.begin(db, False)
            self.assertNotEqual(self.a['token'], db.execute('SELECT token_hash FROM users WHERE id=?', (self.a['id'],)).fetchone()['token_hash'])

    def test_member_isolation_and_same_nickname(self):
        with self.assertRaises(ApiError) as e:
            self.call('GET', self.root, user=self.outsider)
        self.assertEqual(404, e.exception.status)
        self.join()
        self.join()
        self.assertEqual(2, len(self.get()['members']))
        c=self.candidate(); self.vote(c); self.vote(c,self.b)
        self.assertEqual(2,len(self.get()['candidates'][0]['voters']))
        self.assertNotEqual(self.a['id'], self.b['id'])

    def test_no_auth_rejected(self):
        with self.assertRaises(ApiError) as e:
            self.store.call('GET', self.root)
        self.assertEqual(401,e.exception.status)

    def test_short_poll_and_system_timeline(self):
        version = self.room['version']
        since = dict(since=str(version))
        self.assertEqual(dict(id=self.room['id'], version=version, unchanged=True), self.call('GET', self.root, query=since))
        with self.assertRaises(ApiError) as outside:
            self.call('GET', self.root, user=self.outsider, query=since)
        self.assertEqual(404, outside.exception.status)
        with self.assertRaises(ApiError):
            self.call('GET', self.root, query=dict(since='invalid'))
        data = dict(name='가게 하나', address='서울 중구', category='카페')
        key = uuid.uuid4().hex
        first = self.call('POST', self.root+'/candidates', data, key=key)
        self.assertEqual(first, self.call('POST', self.root+'/candidates', data, key=key))
        self.assertEqual(first, self.call('POST', self.root+'/candidates', data))
        self.assertEqual(first, self.call('GET', self.root, query=since))
        self.assertEqual(first, self.call('GET', self.root, query=dict(since='999999')))
        self.assertEqual(version+1, first['version'])
        event, = first['messages']
        self.assertEqual(('system',''), (event['type'],event['authorId']))
        self.assertIn('가게 하나', event['text'])
        self.assertEqual([event], self.call('GET', self.root+'/messages')['items'])
        with self.assertRaises(ApiError) as err:
            self.call('DELETE', self.root+'/messages/'+str(event['seq']))
        self.assertEqual(403, err.exception.status)
        result = self.call('POST', self.root+'/messages', {'text':'hello', 'type':'system'})
        self.assertEqual('user', result['messages'][-1]['type'])

    def test_old_room_and_cached_receipt_revote(self):
        legacy = dict(self.room)
        legacy.pop('revote')
        creation = dict(name=self.room['name'], appointmentAtMillis=self.room['appointmentAtMillis'])
        key = uuid.uuid4().hex
        fingerprint = digest('POST/v1/rooms' + json.dumps(creation, sort_keys=True))
        with closing(self.store.connect()) as db:
            self.store.begin(db, True)
            db.execute('UPDATE rooms SET doc=? WHERE id=?', (json.dumps(dict(legacy, revote=None)), legacy['id']))
            db.execute('INSERT INTO requests VALUES (?,?,?,?)', (self.a['id'],key,fingerprint,json.dumps(legacy)))
            db.commit()
        self.assertEqual({}, self.call('POST', '/v1/rooms', creation, key=key)['revote'])
        self.assertEqual({}, self.get()['revote'])
        self.assertEqual({}, self.join()['revote'])
        self.candidate()
        self.assertEqual({}, self.get()['revote'])

    def test_reconnect_after_expiry_preserves_identity_and_rejects_revocation(self):
        recovery = 'rf_' + secrets.token_urlsafe(32)
        credential = dict(token=recovery)
        with self.assertRaises(ApiError):
            self.call('POST', '/v1/session')
        registration = self.call('PUT', '/v1/session', dict(refreshToken=recovery))
        self.assertEqual(registration, self.call('PUT', '/v1/session', dict(refreshToken=recovery)))
        with self.assertRaises(ApiError):
            self.call('PUT', '/v1/session', dict(refreshToken=recovery), user=self.b)
        with self.assertRaises(ApiError):
            self.call('GET', self.root, user=credential)
        with closing(self.store.connect()) as db:
            self.store.begin(db, True)
            db.execute('UPDATE users SET expires=1 WHERE id=?', (self.a['id'],))
            db.commit()
        with self.assertRaises(ApiError) as stale:
            self.get()
        self.assertEqual(401, stale.exception.status)
        def renew(_):
            return self.call('POST', '/v1/session', user=credential)
        with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
            sessions = list(pool.map(renew, range(3)))
        new = sessions[0]
        self.assertEqual([new]*3, sessions)
        self.assertEqual(self.a['id'], new['id'])
        self.assertNotEqual(self.a['token'], new['token'])
        self.assertEqual(self.room, self.call('GET', self.root, user=new))
        self.call('DELETE', '/v1/session', user=new)
        with self.assertRaises(ApiError) as err:
            renew(0)
        self.assertEqual(401, err.exception.status)

    def test_refresh_expiry_is_independent_of_access(self):
        recovery = 'rf_' + secrets.token_urlsafe(32)
        self.call('PUT', '/v1/session', dict(refreshToken=recovery))
        with closing(self.store.connect()) as db:
            self.store.begin(db, True)
            db.execute('DELETE FROM session_refresh WHERE user_id=?', (self.a['id'],))
            db.execute('INSERT INTO session_refresh VALUES (?,?,?)', (self.a['id'], digest(recovery), 1))
            db.commit()
        with self.assertRaises(ApiError) as err:
            self.call('POST', '/v1/session', user=dict(token=recovery))
        self.assertEqual('REFRESH_UNAUTHORIZED', err.exception.code)
        self.assertEqual(self.a['id'], self.call('GET', '/v1/me')['id'])
        self.call('PUT', '/v1/session', dict(refreshToken=recovery))
        self.assertEqual(self.a['id'], self.call('POST', '/v1/session', user=dict(token=recovery))['id'])

    def test_code_format(self):
        code=self.room['code']
        self.assertRegex(code,r'^[A-Z2-9]{5}$')
        self.assertTrue(any(c.isalpha() for c in code) and any(c.isdigit() for c in code))
        with self.assertRaises(ApiError):
            self.call('POST','/v1/rooms/join',{'code':'XXXXX'},self.b)

    def test_invalid_input_rolls_back(self):
        for body in [{'name':' ', 'appointmentAtMillis':1}, {'name':'방', 'appointmentAtMillis':True}, {'name':'방','appointmentAtMillis':None}]:
            with self.assertRaises(ApiError): self.call('POST','/v1/rooms',body)
        self.assertEqual(1,len(self.call('GET','/v1/rooms')['items']))
        for lat in [True, 91, float('inf')]:
            with self.assertRaises((ApiError,ValueError)):
                self.call('POST',self.root+'/candidates',dict(name='가게',address='주소',category='카페',latitude=lat,longitude=127))
        self.assertEqual([],self.get()['candidates'])

    def test_candidate_privacy_and_branch_identity(self):
        c=self.candidate();self.candidate()
        self.candidate(address='부산 중구 2')
        self.assertEqual(2,len(self.get()['candidates']))
        self.assertNotIn('sourceNote',c);self.assertNotIn('visited',c)
        self.assertEqual(37.56,c['latitude'])

    def test_idempotent_messages_and_payload_conflict(self):
        key=uuid.uuid4().hex
        first=self.call('POST',self.root+'/messages',{'text':'한 번'},key=key)
        again=self.call('POST',self.root+'/messages',{'text':'한 번'},key=key)
        self.assertEqual(first,again)
        self.assertEqual(1,len(self.get()['messages']))
        with self.assertRaises(ApiError) as e:
            self.call('POST',self.root+'/messages',{'text':'다른 내용'},key=key)
        self.assertEqual('IDEMPOTENCY_CONFLICT',e.exception.code)

    def test_concurrent_duplicate_delivery(self):
        key=uuid.uuid4().hex
        with concurrent.futures.ThreadPoolExecutor(max_workers=5) as pool:
            results=list(pool.map(lambda _: self.call('POST',self.root+'/messages',{'text':'동시 전송'},key=key),range(5)))
        self.assertTrue(all(r==results[0] for r in results))
        self.assertEqual(1,len(self.get()['messages']))

    def test_concurrent_votes_no_lost_update(self):
        self.join();c=self.candidate()
        with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
            list(pool.map(lambda u: self.vote(c,u),[self.a,self.b]))
        self.assertEqual(2,len(self.get()['candidates'][0]['voters']))
        self.vote(c,selected=False)
        self.assertEqual([self.b['id']],self.get()['candidates'][0]['voters'])

    def test_nickname_snapshot_and_comment_isolation(self):
        c=self.candidate()
        self.call('POST',self.root+'/messages',{'text':'옛 이름'})
        old_version=self.get()['version']
        self.call('PATCH','/v1/me',{'nickname':'새 이름'})
        self.assertGreater(self.get()['version'],old_version)
        self.call('POST',self.root+'/candidates/'+c['id']+'/comments',{'text':'후보 의견'})
        room=self.get()
        self.assertEqual('같은이름',room['messages'][-1]['author'])
        self.assertEqual('새 이름',self.call('GET',self.root+'/candidates/'+c['id']+'/comments')['items'][0]['author'])
        self.assertEqual(['system','user'],[m['type'] for m in room['messages']])
        with self.assertRaises(ApiError): self.call('POST',self.root+'/messages',{'text':'\u3000\u00a0\n'})

    def test_message_pagination(self):
        for i in range(105): self.call('POST',self.root+'/messages',{'text':str(i)})
        page=self.call('GET',self.root+'/messages')
        self.assertEqual(100,len(page['items']));self.assertTrue(page['hasMore'])
        page2=self.call('GET',self.root+'/messages',query={'after':str(page['nextAfter'])})
        self.assertEqual(5,len(page2['items']));self.assertFalse(page2['hasMore'])
        self.assertEqual('104',self.get()['messages'][-1]['text'])

    def test_owner_permissions_and_transfer(self):
        self.join(); c=self.candidate();self.vote(c)
        with self.assertRaises(ApiError) as e:
            self.call('POST',self.root+'/draft',{'version':self.get()['version']},self.b)
        self.assertEqual(403,e.exception.status)
        self.call('PUT',self.root+'/owner',{'version':self.get()['version'],'userId':self.b['id']})
        self.call('POST',self.root+'/draft',{'version':self.get()['version']},self.b)
        self.assertEqual(self.b['id'],self.get()['ownerId'])

    def test_candidate_delete_author_or_owner(self):
        self.join();c=self.candidate()
        with self.assertRaises(ApiError):
            self.call('DELETE',self.root+'/candidates/'+c['id'],{'version':self.get()['version']},self.b)
        self.call('DELETE',self.root+'/candidates/'+c['id'],{'version':self.get()['version']})
        self.assertEqual([],self.get()['candidates'])

    def test_draft_revote_category_and_round(self):
        self.join();a=self.candidate('식당 A');b=self.candidate('식당 B');c=self.candidate('카페',cat='카페')
        self.vote(a);self.vote(b,self.b);self.vote(c)
        room=self.draft();self.assertEqual('재투표 중',room['status']);self.assertEqual([],room['course'])
        with self.assertRaises(ApiError): self.vote(c)
        with self.assertRaises(ApiError): self.call('PUT',self.root+'/candidates/'+a['id']+'/vote',{'round':0,'selected':True})
        self.vote(a);self.vote(b) # one revote choice per category per UID
        room=self.get();self.assertEqual([],room['candidates'][0]['revoters'])
        room=self.draft()
        self.assertEqual([b['id'],c['id']],[s['candidateId'] for s in room['course']])
        self.assertEqual({},room['revote'])

    def test_tie_again_and_no_votes(self):
        with self.assertRaises(ApiError): self.draft()
        self.join();a=self.candidate('A');b=self.candidate('B');self.vote(a);self.vote(b,self.b)
        self.draft();self.vote(a);self.vote(b,self.b)
        room=self.draft();self.assertEqual(2,room['round']);self.assertEqual('재투표 중',room['status'])
        self.assertEqual([],room['candidates'][0]['revoters'])

    def test_course_conflict_confirm_and_edit_unconfirms(self):
        c=self.candidate();self.vote(c);room=self.draft()
        old=room['version']
        self.call('POST',self.root+'/confirm',{'version':old})
        with self.assertRaises(ApiError) as e:
            self.call('PUT',self.root+'/course',{'version':old,'stops':[]})
        self.assertEqual('VERSION_CONFLICT',e.exception.code)
        room=self.get()
        with self.assertRaises(ApiError):
            self.call('PUT',self.root+'/course',{'version':room['version'],'stops':[{'candidateId':c['id'],'time':'25:00'}]})
        room=self.call('PUT',self.root+'/course',{'version':room['version'],'stops':[{'candidateId':c['id'],'time':'13:30'}]})
        self.assertEqual('투표 중',room['status']);self.assertEqual('13:30',room['course'][0]['time'])

    def test_token_revocation(self):
        self.call('DELETE','/v1/session')
        with self.assertRaises(ApiError): self.get()


class SQLiteUpgradeTest(unittest.TestCase):
    def test_old_message_table_upgraded_without_losing_user_posts(self):
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp)/'old.sqlite3'
            with closing(sqlite3.connect(path)) as db:
                db.execute('CREATE TABLE messages(seq INTEGER PRIMARY KEY,room_id TEXT,candidate_id TEXT,'
                           'user_id TEXT,nickname TEXT,body TEXT,created INTEGER)')
                db.execute("INSERT INTO messages VALUES(1,'room','','user','닉네임','기존 의견',1)")
                db.commit()
            for _ in range(2):
                store = Store(path)
                with closing(store.connect()) as db:
                    item, = store.messages(db, 'room', '', {})['items']
                    self.assertEqual(('user','기존 의견'), (item['type'],item['text']))


class HttpTest(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        self.server=make_server(Path(self.temp.name)/'api.sqlite3',0)
        self.thread=threading.Thread(target=self.server.serve_forever,daemon=True);self.thread.start()
        self.base='http://127.0.0.1:'+str(self.server.server_port)

    def tearDown(self):
        self.server.shutdown();self.server.server_close();self.thread.join();self.temp.cleanup()

    def request(self,method,path,body=None,headers=None):
        req=Request(self.base+path, data=body,method=method,headers=headers or {'Content-Type':'application/json'})
        try:
            with urlopen(req,timeout=5) as r: return r.status,json.load(r)
        except HTTPError as e:
            try: return e.code,json.load(e)
            finally: e.close()

    def test_http_auth_and_persistence(self):
        status,session=self.request('POST','/v1/sessions',json.dumps({'nickname':'HTTP'}).encode())
        self.assertEqual(200,status)
        headers={'Content-Type':'application/json','Authorization':'Bearer '+session['token'],'Idempotency-Key':uuid.uuid4().hex}
        status,room=self.request('POST','/v1/rooms',json.dumps({'name':'실제 HTTP 방','appointmentAtMillis':1800000000000}).encode(),headers)
        self.assertEqual(200,status)
        status,fetched=self.request('GET','/v1/rooms/'+room['id'],headers=headers)
        self.assertEqual(room,fetched)
        status, compact = self.request('GET', '/v1/rooms/'+room['id']+'?since=1', headers=headers)
        self.assertEqual((200, dict(id=room['id'], version=1, unchanged=True)), (status, compact))
        self.assertEqual(401,self.request('GET','/v1/rooms')[0])
        self.assertEqual(200,self.request('GET','/health')[0])

    def test_bad_json_size_and_type(self):
        for value in [b'{',b'{"nickname":NaN}',b'[]',b'null']:
            self.assertEqual(400,self.request('POST','/v1/sessions',value)[0])
        self.assertEqual(413,self.request('POST','/v1/sessions',b'x'*65537)[0])
        self.assertEqual(415,self.request('POST','/v1/sessions',b'{}',{'Content-Type':'text/plain'})[0])


if __name__=='__main__': unittest.main()
