-- side: framework
-- V0068 Display tone type (widget library T0, phase WB6, 2026-12-26;
-- widgetLibrary.md WG8.1, WG8.2).
--
-- The display element types ALERT, BADGE, CHIP, CARD and STATUS_DOT
-- (DataFormElementType) take a colour role, the enum DisplayTone (NEUTRAL,
-- PRIMARY, SUCCESS, WARNING, ERROR), stored like the element's type: a
-- child row of the element with the value in enum_value. The type seeder
-- makes sure the type exists; this script gives the databases the
-- identical row (SeederTypesMatchSnapshotTest). Framework only: no
-- configuration rows (the new element types are values of the existing
-- DataFormElementType, they need no row). Idempotent: a type that exists
-- already is left alone.

INSERT INTO app_config_type (code, is_collection, is_enum, field_name, java_type, parent_type_id)
SELECT 'DisplayTone', 0, 1, 'tone', 'sciens.cyrodracs.appconfig.DisplayTone', p.id
FROM app_config_type p
WHERE p.code = 'DataFormElement'
  AND NOT EXISTS (SELECT 1 FROM app_config_type WHERE code = 'DisplayTone');
