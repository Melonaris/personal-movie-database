-- ---------------------------------------------------------------------------
-- V5: actors (step 13, plan.md -> Feature 5). An actor is a person row, stored
-- once and shared by all entries; a role is an entry_cast row: one actor playing
-- one character on one entry (an actor can have several roles on one entry).
--
-- * person.tmdb_person_id is unique (nullable: an actor added by hand has none;
--   Postgres allows any number of nulls under a unique constraint), so a TMDB
--   actor is never stored twice, also not when it is hidden.
-- * Actors are never deleted: entry_cast -> person is ON DELETE RESTRICT, and
--   deleting an entry (ON DELETE CASCADE) only removes its roles.
-- * A role is identified by its actor and its character (review R60: no TMDB
--   role key). There is deliberately no unique constraint on (entry, person,
--   character): a constraint error when normal mode attaches a role a hidden
--   actor already has would reveal the hidden actor, and a role added by hand
--   may repeat one. The service skips a TMDB pick the entry already has instead.
-- * The CHECKs keep the database no looser than the API (which checks more,
--   e.g. no user info in a picture URL).
-- ---------------------------------------------------------------------------
CREATE TABLE person (
    id                UUID PRIMARY KEY,
    tmdb_person_id    INTEGER UNIQUE,
    name              TEXT        NOT NULL,
    picture_url       TEXT,
    tmdb_profile_path TEXT,
    hidden            BOOLEAN     NOT NULL DEFAULT false,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT person_name_check CHECK (char_length(name) BETWEEN 1 AND 300),
    CONSTRAINT person_picture_url_check
        CHECK (char_length(picture_url) <= 2000 AND picture_url ~* '^https?://\S+$'),
    CONSTRAINT person_tmdb_profile_path_check
        CHECK (char_length(tmdb_profile_path) <= 200 AND tmdb_profile_path ~ '^/\S+$')
);

CREATE TABLE entry_cast (
    id             UUID PRIMARY KEY,
    entry_id       UUID        NOT NULL REFERENCES entry (id) ON DELETE CASCADE,
    person_id      UUID        NOT NULL REFERENCES person (id) ON DELETE RESTRICT,
    character_name TEXT,
    voice          BOOLEAN     NOT NULL DEFAULT false,
    billing_order  INTEGER,
    episode_count  INTEGER,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT entry_cast_character_check CHECK (char_length(character_name) <= 200),
    CONSTRAINT entry_cast_billing_order_check CHECK (billing_order >= 0),
    CONSTRAINT entry_cast_episode_count_check CHECK (episode_count >= 0)
);

CREATE INDEX entry_cast_entry_idx ON entry_cast (entry_id);
CREATE INDEX entry_cast_person_idx ON entry_cast (person_id);
