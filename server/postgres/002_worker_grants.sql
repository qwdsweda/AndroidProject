-- Run as a database administrator AFTER 001_init.sql.
-- This creates a passwordless role: set its password via PostgreSQL \password (see guide).
BEGIN;
DO $$
BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname='moa_worker') THEN
    CREATE ROLE moa_worker LOGIN;
  END IF;
END
$$;
GRANT USAGE ON SCHEMA moa TO moa_worker;
GRANT SELECT ON moa.schema_version TO moa_worker;
GRANT SELECT, INSERT, UPDATE ON moa.users, moa.rooms TO moa_worker;
GRANT SELECT, INSERT ON moa.members, moa.requests TO moa_worker;
GRANT SELECT, INSERT, DELETE ON moa.messages TO moa_worker;
GRANT USAGE ON ALL SEQUENCES IN SCHEMA moa TO moa_worker;
COMMIT;
