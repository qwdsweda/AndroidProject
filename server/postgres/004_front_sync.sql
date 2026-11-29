-- Apply before the new worker starts. Existing messages are authored by users.
BEGIN;
ALTER TABLE moa.messages ADD COLUMN IF NOT EXISTS kind text NOT NULL DEFAULT 'user'
    CHECK (kind IN ('user','system'));
CREATE TABLE IF NOT EXISTS moa.session_refresh (
    user_id text PRIMARY KEY REFERENCES moa.users(id),
    token_hash text UNIQUE NOT NULL, expires bigint NOT NULL);
REVOKE ALL ON moa.session_refresh FROM PUBLIC;
GRANT SELECT, INSERT, DELETE ON moa.session_refresh TO moa_worker;
COMMIT;
