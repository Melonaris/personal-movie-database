-- ---------------------------------------------------------------------------
-- V20: released episodes to tell the notification service about (step 35,
-- plan.md -> Feature 26, "Messages to the notification service"). Written in
-- the transaction that raises an episode count, sent after the run.
--
-- * One row per raised season: the episodes first_episode to last_episode.
-- * sent_at: when the service took the message; null = still to send.
-- * Not exported. Deleting the entry deletes its rows; the trash keeps them.
-- ---------------------------------------------------------------------------
CREATE TABLE episode_release (
    id            UUID        PRIMARY KEY,
    entry_id      UUID        NOT NULL REFERENCES entry (id) ON DELETE CASCADE,
    season_number INTEGER     NOT NULL,
    first_episode INTEGER     NOT NULL,
    last_episode  INTEGER     NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL,
    sent_at       TIMESTAMPTZ,
    CONSTRAINT episode_release_season_check  CHECK (season_number >= 1),
    CONSTRAINT episode_release_episode_check CHECK (first_episode >= 1 AND last_episode >= first_episode)
);
CREATE INDEX episode_release_entry_idx ON episode_release (entry_id);
CREATE INDEX episode_release_unsent_idx ON episode_release (created_at) WHERE sent_at IS NULL;
