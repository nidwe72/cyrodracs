-- V0006 AddAction removed (framework phase G9c2, 2026-12-14;
-- gridElement.md G9.6). A table names its row form (dataFormRef, V0005)
-- and the parent link (parentReference, V0003/V0004); the AddAction with
-- its target and label has no job left. Context bindings hang on the
-- GRID element from now on (kept for pre-filling other fields later).
-- Idempotent; rows and types are found by code, never by id.

-- Bindings still under an AddAction move up to its GRID element
UPDATE app_config_object
SET parent_object_id = (SELECT a.parent_object_id FROM app_config_object a WHERE a.id = app_config_object.parent_object_id)
WHERE type_id = (SELECT id FROM app_config_type WHERE code = 'ContextBinding')
  AND parent_object_id IN (SELECT o.id FROM app_config_object o
                           JOIN app_config_type t ON t.id = o.type_id AND t.code = 'AddAction');

UPDATE app_config_type
SET parent_type_id = (SELECT id FROM app_config_type WHERE code = 'DataFormElement')
WHERE code = 'ContextBinding'
  AND parent_type_id = (SELECT id FROM app_config_type WHERE code = 'AddAction');

-- The AddAction rows: their target and label, then themselves
DELETE FROM app_config_object
WHERE parent_object_id IN (SELECT o.id FROM app_config_object o
                           JOIN app_config_type t ON t.id = o.type_id AND t.code = 'AddAction');
DELETE FROM app_config_object
WHERE type_id = (SELECT id FROM app_config_type WHERE code = 'AddAction');

-- The types, once no row uses them
DELETE FROM app_config_type
WHERE code IN ('AddActionTarget', 'AddActionLabel')
  AND NOT EXISTS (SELECT 1 FROM app_config_object o WHERE o.type_id = app_config_type.id);
DELETE FROM app_config_type
WHERE code = 'AddAction'
  AND NOT EXISTS (SELECT 1 FROM app_config_object o WHERE o.type_id = app_config_type.id)
  AND NOT EXISTS (SELECT 1 FROM app_config_type c WHERE c.parent_type_id = app_config_type.id);
