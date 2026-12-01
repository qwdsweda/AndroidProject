"""PostgreSQL persistence for the same room domain/API as the local SQLite demo."""
import psycopg
from psycopg.rows import dict_row
from store import Store

# One writer per database, across processes. Appropriate for the small team test.
# Keep the lock transaction-scoped so serverless termination releases it automatically.
WRITE_LOCK = 520241109


class Connection(psycopg.Connection):
    def execute(self, query, params=None, **kwargs):
        # Domain SQL uses only static statements and qmark bind parameters.
        # Parameters are still bound by the driver, never formatted into the SQL.
        if isinstance(query, str) and params is not None:
            query = query.replace('?', '%s')
        return super().execute(query, params, **kwargs)


class PostgresStore(Store):
    room_order = 'r.creation_order'

    def __init__(self, dsn):
        if not dsn:
            raise ValueError('DATABASE_URL is required')
        self.dsn = dsn

    def connect(self):
        return Connection.connect(self.dsn, autocommit=True, row_factory=dict_row,
                                  connect_timeout=8, prepare_threshold=None)

    def begin(self, db, write):
        db.execute('BEGIN' if write else 'BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY')
        db.execute('SET LOCAL search_path TO moa, pg_catalog')
        db.execute("SET LOCAL statement_timeout = '15s'")
        if write:
            db.execute('SELECT pg_advisory_xact_lock(?)', (WRITE_LOCK,))

    def ready(self):
        with self.connect() as db:
            self.begin(db, False)
            db.execute('SELECT 1 FROM visit_decisions LIMIT 0')
            db.execute('SELECT 1 FROM hidden_rooms LIMIT 0')
            db.execute('SELECT kind FROM messages LIMIT 0')
            db.execute('SELECT user_id,token_hash,expires FROM session_refresh LIMIT 0')
            return db.execute('SELECT max(version) AS v FROM schema_version').fetchone()['v'] == 1
