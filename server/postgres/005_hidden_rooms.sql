BEGIN;

CREATE TABLE IF NOT EXISTS moa.hidden_rooms (
    user_id text NOT NULL REFERENCES moa.users(id),
    room_id text NOT NULL REFERENCES moa.rooms(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, room_id)
);

GRANT SELECT, INSERT ON moa.hidden_rooms TO moa_worker;

COMMIT;