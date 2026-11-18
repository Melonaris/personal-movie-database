-- =============================================================================
-- V2: tag and genre names ignoring case (review R25)
--
-- Since review R12 the app links tags and genres by name ignoring case. This migration cleans up the case
-- duplicates from before, and makes "one tag per name and hidden flag, ignoring case" a guarantee of the schema.
--
-- Merge rule, per (lower(name), hidden): the hidden flag is part of the key, so a hidden and a visible label are
-- never merged. The links of the losers move to the keeper (a link the entry already has is dropped), then the
-- losers are deleted. The keeper keeps its spelling. It is the label the app links by name today:
--   * tags:   the lowest id
--   * genres: the TMDB genre (the lowest tmdb_genre_id), else the lowest id. Only genres WITHOUT a TMDB id are
--             merged away; a genre with a TMDB id is never deleted (the TMDB import links it by that id).
-- =============================================================================

-- tags --------------------------------------------------------------------------------------------------------------
CREATE TEMPORARY TABLE tag_merge AS
SELECT id AS loser, keeper
FROM (SELECT id, first_value(id) OVER (PARTITION BY lower(name), hidden ORDER BY id) AS keeper FROM tag) t
WHERE id <> keeper;

INSERT INTO entry_tag (entry_id, tag_id)
SELECT et.entry_id, m.keeper
FROM entry_tag et
JOIN tag_merge m ON m.loser = et.tag_id
ON CONFLICT DO NOTHING;

-- the losers' own links go with them (ON DELETE CASCADE)
DELETE FROM tag WHERE id IN (SELECT loser FROM tag_merge);

DROP TABLE tag_merge;

ALTER TABLE tag DROP CONSTRAINT tag_name_hidden_key;
-- (lower(name), hidden): a visible tag named like a hidden one, in any case, still never conflicts
CREATE UNIQUE INDEX tag_lower_name_hidden_key ON tag (lower(name), hidden);

-- genres ------------------------------------------------------------------------------------------------------------
CREATE TEMPORARY TABLE genre_merge AS
SELECT id AS loser, keeper
FROM (SELECT id, tmdb_genre_id,
             first_value(id) OVER (PARTITION BY lower(name), hidden ORDER BY tmdb_genre_id ASC NULLS LAST, id) AS keeper
      FROM genre) g
WHERE id <> keeper AND tmdb_genre_id IS NULL;

INSERT INTO entry_genre (entry_id, genre_id)
SELECT eg.entry_id, m.keeper
FROM entry_genre eg
JOIN genre_merge m ON m.loser = eg.genre_id
ON CONFLICT DO NOTHING;

DELETE FROM genre WHERE id IN (SELECT loser FROM genre_merge);

DROP TABLE genre_merge;

-- No unique index for genre names: a genre with a TMDB id may share its name with one without (normal mode can't
-- give a TMDB id to a genre it can't see, review R10), and hiding a genre doesn't merge it into a hidden case variant
-- the way hiding a tag does.
