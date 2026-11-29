-- ---------------------------------------------------------------------------
-- V17: shorts are YouTube only (step 30.10, plan.md -> Feature 22). Instagram
-- Reels are removed from the app (the user's decision, 2026-11-29: most Reels
-- only show "Watch on Instagram" in an embed, and Instagram's player can't be
-- started, advanced or controlled from the app).
--
-- * Deletes the saved Reels (video_key "instagram:<code>"); the user agreed.
--   The other shorts of an entry keep their order (position, then id; gaps
--   in position are fine).
-- * Narrows the CHECK to the bare 11-character YouTube key.
-- ---------------------------------------------------------------------------
DELETE FROM entry_short WHERE video_key LIKE 'instagram:%';

ALTER TABLE entry_short DROP CONSTRAINT entry_short_video_key_check;
ALTER TABLE entry_short ADD CONSTRAINT entry_short_video_key_check
    CHECK (video_key ~ '^[A-Za-z0-9_-]{11}$');
