-- ---------------------------------------------------------------------------
-- V11: the entry ranking (step 23.2, plan.md -> Feature 14, "Data model";
-- docs/ranking-spec.md section 3). One Glicko-1 rating per entry, shared by
-- both modes; every entry starts unranked at 1500 +- 500 with 0 rounds. The
-- rank_* columns are no fields: no field_definition row, no tasks, never sent
-- to the client.
-- ---------------------------------------------------------------------------
ALTER TABLE entry
    ADD COLUMN rank_rating DOUBLE PRECISION NOT NULL DEFAULT 1500,
    ADD COLUMN rank_rd     DOUBLE PRECISION NOT NULL DEFAULT 500,
    ADD COLUMN rank_rounds INTEGER          NOT NULL DEFAULT 0,
    ADD CONSTRAINT entry_rank_rounds_check CHECK (rank_rounds >= 0);

-- ---------------------------------------------------------------------------
-- round_entry: the raw data, one row per entry per submitted round (exactly 5
-- rows per round, written in the same transaction as the rating update). Only
-- submitted rounds exist. No user_id: the app has one person. A permanently
-- deleted entry takes its rows with it; a replay skips rounds missing a row.
-- ---------------------------------------------------------------------------
CREATE TABLE round_entry (
    round_id     UUID        NOT NULL,
    entry_id     UUID        NOT NULL REFERENCES entry (id) ON DELETE CASCADE,
    place        SMALLINT    NOT NULL,
    submitted_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT round_entry_pkey PRIMARY KEY (round_id, entry_id),
    CONSTRAINT round_entry_place_check CHECK (place BETWEEN 1 AND 5)
);
CREATE INDEX round_entry_entry_idx ON round_entry (entry_id);

-- ---------------------------------------------------------------------------
-- round_duel: the 10 duels of a round, derived from the places (never stored).
-- Each pair once (entry_a < entry_b), with the outcome for entry_a.
-- ---------------------------------------------------------------------------
CREATE VIEW round_duel AS
SELECT a.round_id, a.entry_id AS entry_a, b.entry_id AS entry_b,
       CASE WHEN a.place < b.place THEN 'win'
            WHEN a.place = b.place THEN 'draw' ELSE 'loss' END AS outcome_for_a
FROM round_entry a
JOIN round_entry b ON a.round_id = b.round_id AND a.entry_id < b.entry_id;
