-- ---------------------------------------------------------------------------
-- V15: trailers from Dailymotion (step 29, plan.md -> Feature 21). The trailer
-- stays one column, now holding the stored form of either site: the bare
-- YouTube video key (as since V7) or "dailymotion:<id>" for a Dailymotion
-- video. The app builds the only embed URLs itself, so a stored value can't
-- point anywhere else. The CHECK is no looser than the API (TrailerLinks:
-- 11 characters of A-Z a-z 0-9 _ -, or "dailymotion:" and an id of 4 to 20
-- characters starting with x or k).
--
-- * Existing values are YouTube keys and match the new pattern: no data change.
-- ---------------------------------------------------------------------------
ALTER TABLE entry DROP CONSTRAINT entry_trailer_key_check;
ALTER TABLE entry ADD CONSTRAINT entry_trailer_key_check
    CHECK (trailer_key ~ '^([A-Za-z0-9_-]{11}|dailymotion:[xk][A-Za-z0-9]{3,19})$');
