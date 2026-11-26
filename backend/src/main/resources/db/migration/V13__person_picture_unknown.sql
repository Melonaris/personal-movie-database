-- ---------------------------------------------------------------------------
-- V13: the actor picture's unknown mark (step 25, plan.md -> Feature 16,
-- "Data model"). "Leave empty" on an actor picture task sets it; the actor
-- then leaves the task list. Like entry_unknown_field it may only exist while
-- the value is null: setting a picture clears it in the same update
-- (PersonService), and the CHECK is the backstop. One mark per actor for both
-- modes (residual risk 9).
-- ---------------------------------------------------------------------------
ALTER TABLE person
    ADD COLUMN picture_unknown BOOLEAN NOT NULL DEFAULT false,
    ADD CONSTRAINT person_picture_unknown_check CHECK (picture_unknown = false OR picture_url IS NULL);
