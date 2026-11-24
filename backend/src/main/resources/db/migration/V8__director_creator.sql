-- ---------------------------------------------------------------------------
-- V8: director and creator (step 20, plan.md -> Feature 11). Movies name their
-- directors, series their creators: two ordered lists on one shared table of
-- people, so someone who created one show and directed a film is one row.
--
-- * filmmaker names are unique ignoring case (unique index on lower(name)): a
--   typed name links the existing filmmaker. No hidden flag (like composers),
--   so the unique index can't reveal a hidden row (Feature 3, residual risk 6).
-- * tmdb_person_id is unique (nullable: a name typed by hand has none).
-- * Filmmakers are never deleted: the lists reference them ON DELETE RESTRICT,
--   and a filmmaker no entry uses any more is kept.
-- * entry_director / entry_creator: one row per name of the list, position 0 =
--   first; one person at most once per list (the primary key). Deleting an
--   entry removes its lists.
-- * director (MOVIE) and creator (SERIES) are REFERENCE_LIST fields without
--   needs_input: an entry without one never creates a task.
-- ---------------------------------------------------------------------------
CREATE TABLE filmmaker (
    id             UUID PRIMARY KEY,
    name           TEXT        NOT NULL,
    tmdb_person_id INTEGER UNIQUE,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT filmmaker_name_check CHECK (char_length(name) BETWEEN 1 AND 300),
    CONSTRAINT filmmaker_tmdb_person_id_check CHECK (tmdb_person_id >= 1)
);

CREATE UNIQUE INDEX filmmaker_name_lower_idx ON filmmaker (lower(name));

CREATE TABLE entry_director (
    entry_id     UUID    NOT NULL REFERENCES entry (id) ON DELETE CASCADE,
    filmmaker_id UUID    NOT NULL REFERENCES filmmaker (id) ON DELETE RESTRICT,
    position     INTEGER NOT NULL,
    PRIMARY KEY (entry_id, filmmaker_id),
    CONSTRAINT entry_director_position_check CHECK (position >= 0)
);

CREATE INDEX entry_director_filmmaker_idx ON entry_director (filmmaker_id);

CREATE TABLE entry_creator (
    entry_id     UUID    NOT NULL REFERENCES entry (id) ON DELETE CASCADE,
    filmmaker_id UUID    NOT NULL REFERENCES filmmaker (id) ON DELETE RESTRICT,
    position     INTEGER NOT NULL,
    PRIMARY KEY (entry_id, filmmaker_id),
    CONSTRAINT entry_creator_position_check CHECK (position >= 0)
);

CREATE INDEX entry_creator_filmmaker_idx ON entry_creator (filmmaker_id);

INSERT INTO field_definition (field_key, applies_to, needs_input, added_in_version)
VALUES ('director', 'MOVIE', false, 8),
       ('creator', 'SERIES', false, 8);
