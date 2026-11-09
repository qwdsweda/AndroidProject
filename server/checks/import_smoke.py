"""Run only with a fresh disposable PG schema created by postgres/001_init.sql."""
import os
import tempfile
import uuid
from pathlib import Path
from psycopg.conninfo import conninfo_to_dict
from store import Store
from postgres_store import PostgresStore
from migrate_sqlite import migrate


def main():
    dsn = os.environ['MOA_TEST_POSTGRES_URL']
    assert conninfo_to_dict(dsn)['dbname'].endswith('_test')
    with tempfile.TemporaryDirectory() as temp:
        path = Path(temp) / 'fixture.sqlite3'
        old = Store(path)
        token = old.call('POST','/v1/sessions',{'nickname':'검수자'})['token']
        room = old.call('POST','/v1/rooms',{'name':'기존 방','appointmentAtMillis':1800000000000},token,uuid.uuid4().hex)
        url = '/v1/rooms/' + room['id']
        key = uuid.uuid4().hex
        snap = old.call('POST',url+'/messages',{'text':'원본 의견'},token,key)
        migrate(path,dsn)
        pg = PostgresStore(dsn)
        assert pg.call('GET',url,token=token) == snap
        assert pg.call('POST',url+'/messages',{'text':'원본 의견'},token,key) == snap
        next_snap = pg.call('POST',url+'/messages',{'text':'이전 후 의견'},token,uuid.uuid4().hex)
        assert [m['seq'] for m in next_snap['messages']] == [1,2]
        try:
            migrate(path,dsn)
        except ValueError as e:
            assert 'empty' in str(e)
        else:
            raise AssertionError('Overwrote a nonempty database')
    print('PASS: SQLite import, session, room, messages, receipts, next sequence and overwrite refusal.')


if __name__ == '__main__':
    main()
