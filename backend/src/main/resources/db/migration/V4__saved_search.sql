-- ---------------------------------------------------------------------------
-- V4: saved searches (step 9.1). A saved search is a name plus the JSON the search
-- endpoint takes ({filter, sort}), stored as sent. It belongs to the mode it was
-- created in (full_access, like auth_session): normal mode only sees the searches
-- created in normal mode, so a search made in full mode (which may use the hidden
-- field or name hidden tags) is never shown or usable there. There is deliberately
-- no unique constraint on the name: a conflict could only ever reveal something.
-- ---------------------------------------------------------------------------
CREATE TABLE saved_search (
    id          UUID PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    definition  TEXT         NOT NULL,
    full_access BOOLEAN      NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
