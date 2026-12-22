-- ---------------------------------------------------------------------------
-- V19: the state of the daily episode check (step 35, plan.md -> Feature 26,
-- "The daily job"). One row per series that was checked at least once; no row
-- = its next check is the first one, which corrects the episode counts.
--
-- * complete: the series has ended and no episode with a date is left to come.
-- * Not exported: an imported series starts with its first check again.
-- * Deleting the entry deletes its row; the trash keeps it.
-- ---------------------------------------------------------------------------
CREATE TABLE series_check (
    entry_id   UUID        PRIMARY KEY REFERENCES entry (id) ON DELETE CASCADE,
    checked_at TIMESTAMPTZ NOT NULL,
    complete   BOOLEAN     NOT NULL
);
