-- Apply after 002. Older workers can continue serving during the rollout.
BEGIN;
CREATE TABLE IF NOT EXISTS moa.visit_decisions (
    user_id text REFERENCES moa.users(id), room_id text REFERENCES moa.rooms(id),
    decided_at bigint NOT NULL, doc text NOT NULL, PRIMARY KEY(user_id,room_id));
GRANT SELECT, INSERT, UPDATE ON moa.visit_decisions TO moa_worker;
GRANT DELETE ON moa.members TO moa_worker;
COMMIT;
