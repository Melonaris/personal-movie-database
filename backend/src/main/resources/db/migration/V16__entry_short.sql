-- ---------------------------------------------------------------------------
-- V16: shorts on an entry (step 30, plan.md -> Feature 22). An entry can have
-- up to 20 short videos (YouTube Shorts and Instagram Reels), in an order of
-- the user's. Entry data like the roles, not a field.
--
-- * video_key is the stored form, never a URL: the bare 11-character YouTube
--   key or "instagram:<code>" (ShortLinks); the app builds every URL itself.
-- * The same short may be on several entries (a uniqueness across entries
--   would let normal mode learn of a hidden one); once per entry.
-- * The order is position, then id; no unique constraint on position.
-- * title: YouTube's title, read once while adding (nullable; Reels have none).
-- * Deleting the entry deletes its shorts; the trash keeps them.
-- ---------------------------------------------------------------------------
CREATE TABLE entry_short (
    id        UUID PRIMARY KEY,
    entry_id  UUID    NOT NULL REFERENCES entry (id) ON DELETE CASCADE,
    video_key TEXT    NOT NULL,
    title     TEXT,
    position  INTEGER NOT NULL,
    CONSTRAINT entry_short_entry_video_key_unique UNIQUE (entry_id, video_key),
    CONSTRAINT entry_short_video_key_check
        CHECK (video_key ~ '^([A-Za-z0-9_-]{11}|instagram:[A-Za-z0-9_-]{5,64})$'),
    CONSTRAINT entry_short_title_check CHECK (char_length(title) BETWEEN 1 AND 300),
    CONSTRAINT entry_short_position_check CHECK (position >= 0)
);
