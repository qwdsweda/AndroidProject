"""Optional one-time, all-or-nothing import into an EMPTY, migrated PostgreSQL database.

Stop the SQLite writer and back up the source first. Never read a live file by copying just
the .sqlite3 file (WAL may contain committed data). This tool opens a read-only snapshot.
"""
import argparse
import os
import sqlite3
from contextlib import closing
from pathlib import Path
from postgres_store import PostgresStore

TABLES = {
    'users': 'id,nickname,token_hash,expires',
    'session_refresh': 'user_id,token_hash,expires',
    'rooms': 'id,code,doc',
    'members': 'room_id,user_id',
    'messages': 'seq,room_id,candidate_id,user_id,nickname,body,created,kind',
    'visit_decisions': 'user_id,room_id,decided_at,doc',
    'requests': 'user_id,request_id,fingerprint,result',
    'hidden_rooms': 'user_id,room_id',
}


def migrate(source, dsn):
    uri = Path(source).resolve(strict=True).as_uri() + '?mode=ro'
    store = PostgresStore(dsn)
    if not store.ready():
        raise ValueError('Apply migrations 001 through 005 first')
    with closing(sqlite3.connect(uri, uri=True)) as old, store.connect() as db:
        old.execute('BEGIN')
        store.begin(db, True)
        try:
            if old.execute('PRAGMA user_version').fetchone()[0] != 1:
                raise ValueError('Unrecognized source schema')
            for table in TABLES:
                if db.execute(f'SELECT 1 FROM {table} LIMIT 1').fetchone():
                    raise ValueError('Destination must be empty')
            counts = {}
            for table, columns in TABLES.items():
                if table in ('visit_decisions', 'session_refresh', 'hidden_rooms') and not old.execute(
                        "SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", (table,)).fetchone():
                    counts[table] = 0
                    continue
                if table == 'messages' and 'kind' not in {r[1] for r in old.execute('PRAGMA table_info(messages)')}:
                    columns = columns.removesuffix(',kind')
                n = 0
                for row in old.execute(f'SELECT {columns} FROM {table} ORDER BY rowid'):
                    db.execute(f'INSERT INTO {table} ({columns}) VALUES (' + ','.join('?' for _ in row) + ')', row)
                    n += 1
                counts[table] = n
            db.execute("""SELECT setval(pg_get_serial_sequence('moa.messages','seq'),
                          coalesce(max(seq),1),max(seq) IS NOT NULL) FROM messages""")
            db.commit()
            return counts
        except Exception:
            db.rollback()
            raise


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path)
    parser.add_argument('--apply', action='store_true', required=True)
    args = parser.parse_args()
    print(migrate(args.source, os.environ['DATABASE_URL']))
