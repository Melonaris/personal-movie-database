-- ---------------------------------------------------------------------------
-- V6: composer (step 15, plan.md -> Feature 6). A composer is stored once in
-- its own table (not the actors' person table) and shared by all entries; an
-- entry names at most one composer (entry.composer_id).
--
-- * Names are unique ignoring case (unique index on lower(name)): a typed name
--   links the existing composer. Composers have no hidden flag, so the unique
--   index can't reveal a hidden row (plan.md -> Feature 3, residual risk 6).
-- * tmdb_person_id is unique (nullable: a composer typed by hand has none).
-- * Composers are never deleted: entry -> composer is ON DELETE RESTRICT, and a
--   composer no entry uses any more is kept.
-- * composer is a REFERENCE field without needs_input: an entry without a
--   composer never creates a task.
-- ---------------------------------------------------------------------------
CREATE TABLE composer (
    id             UUID PRIMARY KEY,
    name           TEXT        NOT NULL,
    tmdb_person_id INTEGER UNIQUE,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT composer_name_check CHECK (char_length(name) BETWEEN 1 AND 300),
    CONSTRAINT composer_tmdb_person_id_check CHECK (tmdb_person_id >= 1)
);

CREATE UNIQUE INDEX composer_name_lower_idx ON composer (lower(name));

ALTER TABLE entry ADD COLUMN composer_id UUID REFERENCES composer (id) ON DELETE RESTRICT;

CREATE INDEX entry_composer_idx ON entry (composer_id);

INSERT INTO field_definition (field_key, applies_to, needs_input, added_in_version)
VALUES ('composer', 'ALL', false, 6);
