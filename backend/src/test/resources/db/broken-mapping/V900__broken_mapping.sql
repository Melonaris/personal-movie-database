-- Test-only migration (FieldMetadataStartupTest): deliberately breaks the field mapping.
-- A row without an @EntryField in code ...
INSERT INTO field_definition (field_key, applies_to, needs_input, added_in_version) VALUES ('favorite', 'ALL', true, 900);
-- ... and an @EntryField in code without its row.
DELETE FROM field_definition WHERE field_key = 'description';
