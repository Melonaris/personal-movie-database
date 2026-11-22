-- ---------------------------------------------------------------------------
-- V7: trailer (step 16, plan.md -> Feature 7). One YouTube trailer per entry,
-- stored as the video key (never a URL): the app builds the only embed URL
-- itself (https://www.youtube-nocookie.com/embed/<key>), so a stored value
-- can't point anywhere else. The CHECK is no looser than the API
-- (TrailerLinks: 11 characters of A-Z a-z 0-9 _ -).
--
-- * trailer is a column field without needs_input: an entry without a trailer
--   never creates a task.
-- ---------------------------------------------------------------------------
ALTER TABLE entry ADD COLUMN trailer_key TEXT
    CONSTRAINT entry_trailer_key_check CHECK (trailer_key ~ '^[A-Za-z0-9_-]{11}$');

INSERT INTO field_definition (field_key, applies_to, needs_input, added_in_version)
VALUES ('trailer', 'ALL', false, 7);
