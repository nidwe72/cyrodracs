-- side: framework
-- V0075 Input label type (form designer, phase D1a, 2026-12-29;
-- formDesigner.md DS4.5, DS6.2; parley FD31 B).
--
-- An Input (kind DataFormElement) gets the label people read: the property
-- label of the kind Input (sciens.cyrodracs.form.Input), stored as a child
-- row of the Input with the text in code, type DataFormElementLabel. The web
-- app shows the label, else the code as before. New Inputs get it from the
-- field name when they are inserted (foundedYear -> "Founded year");
-- existing Inputs keep none: the script writes no configuration rows, so
-- every form looks as it did. The type seeder checks the row against the
-- descriptors (TypeRowCheck); this script gives the databases the identical
-- row (SeederTypesMatchSnapshotTest). Idempotent: a type that exists
-- already is left alone.

INSERT INTO app_config_type (code, is_collection, is_enum, field_name, java_type, parent_type_id)
SELECT 'DataFormElementLabel', 0, 0, 'label', 'java.lang.String', p.id
FROM app_config_type p
WHERE p.code = 'DataFormElement'
  AND NOT EXISTS (SELECT 1 FROM app_config_type WHERE code = 'DataFormElementLabel');
