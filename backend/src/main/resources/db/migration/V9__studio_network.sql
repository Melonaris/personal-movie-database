-- ---------------------------------------------------------------------------
-- V9: studio and network (step 21, plan.md -> Feature 12). Studios are TMDB's
-- production companies (movies and series), networks TMDB's networks (series
-- only). Both are labels like genres: a list per entry, their own hidden flag
-- (full mode only), linked m:n.
--
-- * Two tables: TMDB's company ids and network ids are separate id spaces.
-- * tmdb_company_id / tmdb_network_id are unique (nullable: a name typed by
--   hand has none); TMDB studios and networks are linked by them first.
-- * No unique index on the name (closest reading, like genres, see V2): a TMDB
--   studio may share its name with another TMDB studio or with one typed by
--   hand that normal mode can't give a TMDB id (it may not see it), and a
--   unique name would turn that into a conflict error a normal session could
--   learn from. Names are linked ignoring case by the app.
-- * Names are 1 to 300 characters (the composer's and filmmaker's limit).
-- * Never deleted: the links reference them ON DELETE RESTRICT, and a studio
--   or network no entry uses any more is kept. Deleting an entry removes its
--   links.
-- * studio (ALL) and network (SERIES) are label fields without needs_input:
--   an entry without one never creates a task.
-- ---------------------------------------------------------------------------
CREATE TABLE studio (
    id              UUID PRIMARY KEY,
    tmdb_company_id INTEGER UNIQUE,
    name            TEXT        NOT NULL,
    hidden          BOOLEAN     NOT NULL DEFAULT false,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT studio_name_check CHECK (char_length(name) BETWEEN 1 AND 300),
    CONSTRAINT studio_tmdb_company_id_check CHECK (tmdb_company_id >= 1)
);

CREATE TABLE network (
    id              UUID PRIMARY KEY,
    tmdb_network_id INTEGER UNIQUE,
    name            TEXT        NOT NULL,
    hidden          BOOLEAN     NOT NULL DEFAULT false,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT network_name_check CHECK (char_length(name) BETWEEN 1 AND 300),
    CONSTRAINT network_tmdb_network_id_check CHECK (tmdb_network_id >= 1)
);

CREATE TABLE entry_studio (
    entry_id  UUID NOT NULL REFERENCES entry (id) ON DELETE CASCADE,
    studio_id UUID NOT NULL REFERENCES studio (id) ON DELETE RESTRICT,
    PRIMARY KEY (entry_id, studio_id)
);

CREATE INDEX entry_studio_studio_idx ON entry_studio (studio_id);

CREATE TABLE entry_network (
    entry_id   UUID NOT NULL REFERENCES entry (id) ON DELETE CASCADE,
    network_id UUID NOT NULL REFERENCES network (id) ON DELETE RESTRICT,
    PRIMARY KEY (entry_id, network_id)
);

CREATE INDEX entry_network_network_idx ON entry_network (network_id);

INSERT INTO field_definition (field_key, applies_to, needs_input, added_in_version)
VALUES ('studio', 'ALL', false, 9),
       ('network', 'SERIES', false, 9);
