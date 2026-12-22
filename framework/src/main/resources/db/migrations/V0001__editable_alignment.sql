-- V0001 Editable alignment (framework phase A1, 2026-12-14).
--
-- The editability types (F1) and one Editable row per form element were
-- created by the type seeder's one-time step in dev, but never in the
-- UI-test snapshot (there the seeder recreated them on every test start).
-- From A1 on the seeder only makes sure the types exist; the rows are data
-- and come from this script. Idempotent: a no-op on dev.
-- Rows are found by code (form code + element code), never by id.

INSERT INTO app_config_type (code, is_collection, is_enum, field_name, java_type, parent_type_id)
SELECT 'Editable', 0, 0, 'editable', 'java.lang.Boolean', p.id
FROM app_config_type p
WHERE p.code = 'DataFormElement'
  AND NOT EXISTS (SELECT 1 FROM app_config_type WHERE code = 'Editable');

INSERT INTO app_config_type (code, is_collection, is_enum, field_name, java_type, parent_type_id)
SELECT 'EditabilityRule', 0, 0, 'editabilityRule', 'sciens.cyrodracs.appconfig.EditabilityRule', p.id
FROM app_config_type p
WHERE p.code = 'DataFormElement'
  AND NOT EXISTS (SELECT 1 FROM app_config_type WHERE code = 'EditabilityRule');

INSERT INTO app_config_type (code, is_collection, is_enum, field_name, java_type, parent_type_id)
SELECT 'EditabilityExpressionRef', 0, 0, 'expressionRef', 'java.lang.String', p.id
FROM app_config_type p
WHERE p.code = 'EditabilityRule'
  AND NOT EXISTS (SELECT 1 FROM app_config_type WHERE code = 'EditabilityExpressionRef');

-- The 16 Editable rows of dev (form, element, value). They equal the
-- seeder's former rule: editable, except dotted bindings.
WITH wanted(form, element, value) AS (VALUES
  ('camera', 'cameraLensMount2CameraProducer', 'true'),
  ('camera', 'cameraProducer', 'true'),
  ('camera', 'name', 'true'),
  ('camera', 'releaseYear', 'true'),
  ('cameraLensMount', 'name', 'true'),
  ('cameraLensMount', 'producer', 'true'),
  ('cameraProducer', 'foundationYear', 'true'),
  ('cameraProducer', 'lensMountMappings', 'true'),
  ('cameraProducer', 'name', 'true'),
  ('cameraProducer', 'shutdownYear', 'true'),
  ('lensMountMappingForm', 'cameraLensMount', 'true'),
  ('lensMountMappingForm', 'cameraProducer', 'true'),
  ('testForm', 'date', 'true'),
  ('testForm', 'firstName', 'true'),
  ('testForm2', 'apply', 'true'),
  ('testForm2', 'greeting', 'true')
)
INSERT INTO app_config_object (code, enum_value, parent_object_id, type_id)
SELECT w.value, NULL, e.id, te.id
FROM wanted w
JOIN app_config_type tf ON tf.code = 'DataForm'
JOIN app_config_type tl ON tl.code = 'DataFormElement'
JOIN app_config_type te ON te.code = 'Editable'
JOIN app_config_object f ON f.code = w.form AND f.type_id = tf.id
JOIN app_config_object e ON e.code = w.element AND e.type_id = tl.id AND e.parent_object_id = f.id
WHERE NOT EXISTS (SELECT 1 FROM app_config_object x WHERE x.parent_object_id = e.id AND x.type_id = te.id);
