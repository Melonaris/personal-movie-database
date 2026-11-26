-- ---------------------------------------------------------------------------
-- V10: drop the manual rating (step 23.1, plan.md -> Feature 14, "Removing the
-- manual rating"). The entry ranking replaces it; the old values are dropped,
-- not used as starting ratings. Removing a field (Feature 1): its unknown
-- markers, then its field_definition row, then the column with its CHECK.
-- Its tasks were computed, so nothing else is left. V3 stays untouched.
-- ---------------------------------------------------------------------------
DELETE FROM entry_unknown_field WHERE field_key = 'rating';
DELETE FROM field_definition WHERE field_key = 'rating';

ALTER TABLE entry DROP CONSTRAINT entry_rating_check;
ALTER TABLE entry DROP COLUMN rating;
