-- One row per person who signed in with Google. rev counts their writes:
-- every synced row carries the rev it was written at, so a device asks for
-- what changed after the last rev it saw.
CREATE TABLE users (
    id         INTEGER PRIMARY KEY,
    google_sub TEXT NOT NULL UNIQUE,
    email      TEXT NOT NULL,
    rev        INTEGER NOT NULL DEFAULT 0,
    created_at TEXT NOT NULL
);

-- Sessions and the Android app's one-time sign-in codes, stored hashed.
CREATE TABLE sessions (
    token_hash BLOB PRIMARY KEY,
    user_id    INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    expires_at TEXT NOT NULL
);
CREATE TABLE app_codes (
    code_hash  BLOB PRIMARY KEY,
    user_id    INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    challenge  BLOB NOT NULL,
    expires_at TEXT NOT NULL
);

-- What the phone keeps, as the same JSON: one morning per day, the settings
-- both devices share, and the pomodoro running on either.
CREATE TABLE mornings (
    user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    day     TEXT NOT NULL,
    data    TEXT NOT NULL,
    rev     INTEGER NOT NULL,
    PRIMARY KEY (user_id, day)
);
CREATE INDEX mornings_rev ON mornings (user_id, rev);

CREATE TABLE docs (
    user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    kind    TEXT NOT NULL CHECK (kind IN ('settings', 'focus')),
    data    TEXT NOT NULL,
    rev     INTEGER NOT NULL,
    PRIMARY KEY (user_id, kind)
);

-- MCP clients (Claude's connectors and others) that registered themselves,
-- their one-time sign-in codes, and the connections they hold. Tokens are
-- stored hashed.
CREATE TABLE mcp_clients (
    client_id     TEXT PRIMARY KEY,
    name          TEXT NOT NULL,
    redirect_uris TEXT NOT NULL,
    created_at    TEXT NOT NULL
);
CREATE TABLE mcp_codes (
    code_hash    BLOB PRIMARY KEY,
    client_id    TEXT NOT NULL REFERENCES mcp_clients(client_id) ON DELETE CASCADE,
    user_id      INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    redirect_uri TEXT NOT NULL,
    challenge    TEXT NOT NULL,
    expires_at   TEXT NOT NULL
);
CREATE TABLE mcp_tokens (
    id           INTEGER PRIMARY KEY,
    user_id      INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    client_id    TEXT NOT NULL REFERENCES mcp_clients(client_id) ON DELETE CASCADE,
    name         TEXT NOT NULL,
    token_hash   BLOB NOT NULL UNIQUE,
    refresh_hash BLOB NOT NULL UNIQUE,
    expires_at   TEXT NOT NULL,
    created_at   TEXT NOT NULL
);
