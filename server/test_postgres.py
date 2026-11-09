import os
import unittest
import test_api

@unittest.skipUnless(os.environ.get('MOA_TEST_POSTGRES_URL'), 'Dedicated PostgreSQL test database required')
class PostgresBackendTest(test_api.BackendTest):
    def make_store(self):
        from psycopg.conninfo import conninfo_to_dict
        from postgres_store import PostgresStore
        dsn = os.environ['MOA_TEST_POSTGRES_URL']
        if not conninfo_to_dict(dsn).get('dbname', '').endswith('_test'):
            raise RuntimeError('Use a disposable database with a name ending in _test')
        return PostgresStore(dsn)
