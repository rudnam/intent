-- Allow 'zone' in docs so SetZone on /api/sync?tz=... succeeds.
CREATE TABLE docs_new (
    user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    kind    TEXT NOT NULL CHECK (kind IN ('settings', 'focus', 'zone')),
    data    TEXT NOT NULL,
    rev     INTEGER NOT NULL,
    PRIMARY KEY (user_id, kind)
);
INSERT INTO docs_new (user_id, kind, data, rev) SELECT user_id, kind, data, rev FROM docs;
DROP TABLE docs;
ALTER TABLE docs_new RENAME TO docs;
