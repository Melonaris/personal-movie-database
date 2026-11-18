-- ---------------------------------------------------------------------------
-- V3: the rating field (step 7's demo of "adding a field"; see docs/architecture.md,
-- "Checklist: adding a new field").
-- Every existing entry gets rating = null without an unknown marker, so each one
-- now has an open task asking for its rating (tasks are computed, nothing else to do).
-- ---------------------------------------------------------------------------
ALTER TABLE entry ADD COLUMN rating INTEGER;
-- the database must not be looser than the API (@EntryField min = 1, max = 10)
ALTER TABLE entry ADD CONSTRAINT entry_rating_check CHECK (rating BETWEEN 1 AND 10);

INSERT INTO field_definition (field_key, applies_to, needs_input, added_in_version) VALUES
    ('rating', 'ALL', true, 3);
