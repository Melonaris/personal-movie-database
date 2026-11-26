-- ---------------------------------------------------------------------------
-- V12: drop field_definition (plan.md -> Feature 1, "Adding a field" and
-- "Startup check"). Whether a field needs input is configured in the code
-- (@EntryField.needsInput, and FieldMetadataService.handRegistered for the
-- hand-registered fields), so the table has no job left. Its rows are the
-- annotations; V1, V3 and V6-V9 stay untouched (they ran on the real database).
-- The foreign key from entry_unknown_field goes with it: the code checks the
-- field keys, and the markers of removed fields were deleted before (V10).
-- ---------------------------------------------------------------------------
ALTER TABLE entry_unknown_field DROP CONSTRAINT entry_unknown_field_field_key_fkey;
DROP TABLE field_definition;
