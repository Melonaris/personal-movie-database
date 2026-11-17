-- V1: the full base schema (see docs/plan.md, "Data model").
-- All ids are UUIDs, so gaps in sequential ids can never hint at hidden rows.

CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- ---------------------------------------------------------------------------
-- entry: one movie or series
-- ---------------------------------------------------------------------------
CREATE TABLE entry (
    id               UUID        PRIMARY KEY,
    type             VARCHAR(10) NOT NULL,
    status           VARCHAR(20),
    title            TEXT        NOT NULL,
    original_title   TEXT,
    release_date     DATE,
    description      TEXT,
    poster_path      TEXT,
    tmdb_id          INTEGER,
    runtime_minutes  INTEGER,
    series_status    VARCHAR(20),
    hidden           BOOLEAN     NOT NULL DEFAULT false,
    deleted_at       TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT entry_type_check          CHECK (type IN ('MOVIE', 'SERIES')),
    CONSTRAINT entry_status_check        CHECK (status IN ('WANT_TO_WATCH', 'WATCHED')),
    CONSTRAINT entry_series_status_check CHECK (series_status IN ('RETURNING', 'ENDED', 'CANCELED', 'IN_PRODUCTION')),
    CONSTRAINT entry_runtime_check       CHECK (runtime_minutes > 0),
    -- runtime is a movie field, airing status a series field
    CONSTRAINT entry_runtime_movie_only        CHECK (type = 'MOVIE' OR runtime_minutes IS NULL),
    CONSTRAINT entry_series_status_series_only CHECK (type = 'SERIES' OR series_status IS NULL)
);
-- Deliberately NO unique constraint on tmdb_id: a constraint error when re-adding a hidden
-- entry in normal mode would reveal that it exists. Duplicates are a soft check instead.
CREATE INDEX entry_tmdb_id_idx ON entry (tmdb_id);
CREATE INDEX entry_title_trgm_idx ON entry USING GIN (title gin_trgm_ops);
CREATE INDEX entry_original_title_trgm_idx ON entry USING GIN (original_title gin_trgm_ops);

-- ---------------------------------------------------------------------------
-- series_season: seasons with episode counts (series only)
-- seasonCount and totalEpisodes are computed from these rows, never stored.
-- ---------------------------------------------------------------------------
CREATE TABLE series_season (
    entry_id       UUID    NOT NULL REFERENCES entry (id) ON DELETE CASCADE,
    season_number  INTEGER NOT NULL,
    episode_count  INTEGER NOT NULL,
    PRIMARY KEY (entry_id, season_number),
    CONSTRAINT series_season_number_check  CHECK (season_number >= 0),
    CONSTRAINT series_season_episode_check CHECK (episode_count >= 0)
);

-- ---------------------------------------------------------------------------
-- genre / tag with their own hidden flag, linked m:n
-- ---------------------------------------------------------------------------
CREATE TABLE genre (
    id             UUID    PRIMARY KEY,
    tmdb_genre_id  INTEGER UNIQUE,
    name           TEXT    NOT NULL,
    hidden         BOOLEAN NOT NULL DEFAULT false
);

CREATE TABLE entry_genre (
    entry_id  UUID NOT NULL REFERENCES entry (id) ON DELETE CASCADE,
    genre_id  UUID NOT NULL REFERENCES genre (id) ON DELETE CASCADE,
    PRIMARY KEY (entry_id, genre_id)
);
CREATE INDEX entry_genre_genre_idx ON entry_genre (genre_id);

CREATE TABLE tag (
    id      UUID    PRIMARY KEY,
    name    TEXT    NOT NULL,
    hidden  BOOLEAN NOT NULL DEFAULT false,
    -- (name, hidden): creating a visible tag named like a hidden one never conflicts
    CONSTRAINT tag_name_hidden_key UNIQUE (name, hidden)
);

CREATE TABLE entry_tag (
    entry_id  UUID NOT NULL REFERENCES entry (id) ON DELETE CASCADE,
    tag_id    UUID NOT NULL REFERENCES tag (id) ON DELETE CASCADE,
    PRIMARY KEY (entry_id, tag_id)
);
CREATE INDEX entry_tag_tag_idx ON entry_tag (tag_id);

-- ---------------------------------------------------------------------------
-- watch_event: one row per viewing (movies only, enforced in the service)
-- ---------------------------------------------------------------------------
CREATE TABLE watch_event (
    id          UUID        PRIMARY KEY,
    entry_id    UUID        NOT NULL REFERENCES entry (id) ON DELETE CASCADE,
    watched_on  DATE        NOT NULL,
    note        TEXT,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX watch_event_entry_idx ON watch_event (entry_id);

-- ---------------------------------------------------------------------------
-- watchthrough: series progress (series only, enforced in the service)
-- ---------------------------------------------------------------------------
CREATE TABLE watchthrough (
    id               UUID        PRIMARY KEY,
    entry_id         UUID        NOT NULL REFERENCES entry (id) ON DELETE CASCADE,
    started_on       DATE,
    finished_on      DATE,
    status           VARCHAR(20) NOT NULL,
    current_season   INTEGER,
    current_episode  INTEGER,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT watchthrough_status_check  CHECK (status IN ('IN_PROGRESS', 'FINISHED', 'ABANDONED')),
    CONSTRAINT watchthrough_season_check  CHECK (current_season >= 0),
    CONSTRAINT watchthrough_episode_check CHECK (current_episode >= 1)
);
CREATE INDEX watchthrough_entry_idx ON watchthrough (entry_id);
-- only one IN_PROGRESS watchthrough per entry
CREATE UNIQUE INDEX watchthrough_one_in_progress_idx ON watchthrough (entry_id) WHERE status = 'IN_PROGRESS';

-- ---------------------------------------------------------------------------
-- field_definition: the complete list of stored fields (columns and tag/genre links).
-- Read-only computed fields (lastWatched, seasonCount, ...) have no row: they hold no
-- value of their own, so they can never be unknown or missing.
-- ---------------------------------------------------------------------------
CREATE TABLE field_definition (
    field_key         VARCHAR(64) PRIMARY KEY,
    applies_to        VARCHAR(10) NOT NULL,
    needs_input       BOOLEAN     NOT NULL,
    added_in_version  INTEGER     NOT NULL,
    added_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT field_definition_applies_to_check CHECK (applies_to IN ('MOVIE', 'SERIES', 'ALL'))
);

-- ---------------------------------------------------------------------------
-- entry_unknown_field: "this field of this entry is deliberately unknown".
-- May only exist while the field is null (kept consistent by FieldStateService).
-- ---------------------------------------------------------------------------
CREATE TABLE entry_unknown_field (
    entry_id   UUID        NOT NULL REFERENCES entry (id) ON DELETE CASCADE,
    field_key  VARCHAR(64) NOT NULL REFERENCES field_definition (field_key),
    PRIMARY KEY (entry_id, field_key)
);
CREATE INDEX entry_unknown_field_key_idx ON entry_unknown_field (field_key);

-- ---------------------------------------------------------------------------
-- auth_session: opaque login sessions; the token itself is never stored
-- ---------------------------------------------------------------------------
CREATE TABLE auth_session (
    token_hash   VARCHAR(64) PRIMARY KEY, -- hex SHA-256 of the token
    full_access  BOOLEAN     NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at   TIMESTAMPTZ NOT NULL
);
CREATE INDEX auth_session_expires_idx ON auth_session (expires_at);

-- ---------------------------------------------------------------------------
-- Base fields (version 1). Keys are the API / search keys.
-- needs_input = false where an empty value is normal (poster, TMDB id, tags, genres)
-- or where the column can never be empty (hidden).
-- ---------------------------------------------------------------------------
INSERT INTO field_definition (field_key, applies_to, needs_input, added_in_version) VALUES
    ('type',           'ALL',    true,  1),
    ('status',         'ALL',    true,  1),
    ('title',          'ALL',    true,  1),
    ('originalTitle',  'ALL',    true,  1),
    ('releaseDate',    'ALL',    true,  1),
    ('description',    'ALL',    true,  1),
    ('posterPath',     'ALL',    false, 1),
    ('tmdbId',         'ALL',    false, 1),
    ('runtimeMinutes', 'MOVIE',  true,  1),
    ('seriesStatus',   'SERIES', true,  1),
    ('hidden',         'ALL',    false, 1),
    ('genre',          'ALL',    false, 1),
    ('tag',            'ALL',    false, 1);
