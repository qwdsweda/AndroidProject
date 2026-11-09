"""Exercise two team sessions through the gateway, then replace API container and recheck."""
import json
import subprocess
import uuid
from urllib.request import Request,urlopen
from urllib.error import HTTPError
from pathlib import Path

def call(method, path, data=None, token='', team=True):
    headers={'Content-Type':'application/json','Idempotency-Key':uuid.uuid4().hex}
    if team: headers['X-Moa-Team-Key']='local-test-team-key-not-for-production'
    if token: headers['Authorization']='Bearer '+token
    req=Request('http://127.0.0.1:18767/moa-api'+path,json.dumps(data).encode() if data is not None else None,headers,method=method)
    with urlopen(req,timeout=15) as response: return json.load(response)

def main():
    import time
    try: call('GET','/health',team=False)
    except HTTPError as e: assert e.code==403
    else: raise AssertionError('Gateway allowed missing team key')
    a,b=[call('POST','/v1/sessions',{'nickname':'동명이인'}) for _ in range(2)]
    room=call('POST','/v1/rooms',{'name':'서버 교체 검사','appointmentAtMillis':1800000000000},a['token'])
    call('POST','/v1/rooms/join',{'code':room['code']},b['token'])
    path='/v1/rooms/'+room['id']
    call('POST',path+'/messages',{'text':'재시작 후에도 유지'},b['token'])
    subprocess.run(['docker','compose','-p','moa-runpod-check','-f',str(Path(__file__).resolve().parents[1]/'compose.test.yml'),
                    'up','-d','--no-deps','--force-recreate','api'],check=True)
    for _ in range(30):
        try:
            if call('GET','/health')['status']=='ok': break
        except OSError: pass
        time.sleep(1)
    for user in (a,b):
        restored=call('GET',path,token=user['token'])
        assert restored['code']==room['code'] and len(restored['members'])==2
        assert restored['messages'][0]['authorId']==b['id'] and restored['messages'][0]['text']=='재시작 후에도 유지'
    print('PASS: Both sessions retained the room, invite, members and message after replacing the worker.')

if __name__=='__main__': main()
