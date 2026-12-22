-- V0016 Validity rule types (framework concept FC1, topic CW51A, phase W5a,
-- 2026-12-15; validity.md VR1).
--
-- A form element can have one ValidityRule, which names a BOOLEAN_VALUE
-- expression (ValidityExpressionRef), the same shape as VisibilityRule and
-- EditabilityRule. The type seeder makes sure the two types exist; this
-- script gives both databases the identical rows
-- (SeederTypesMatchSnapshotTest). Framework only: no configuration rows.
-- Idempotent: a type that exists already is left alone.

INSERT INTO app_config_type (code, is_collection, is_enum, field_name, java_type, parent_type_id)
SELECT 'ValidityRule', 0, 0, 'validityRule', 'sciens.cyrodracs.appconfig.ValidityRule', p.id
FROM app_config_type p
WHERE p.code = 'DataFormElement'
  AND NOT EXISTS (SELECT 1 FROM app_config_type WHERE code = 'ValidityRule');

INSERT INTO app_config_type (code, is_collection, is_enum, field_name, java_type, parent_type_id)
SELECT 'ValidityExpressionRef', 0, 0, 'expressionRef', 'java.lang.String', p.id
FROM app_config_type p
WHERE p.code = 'ValidityRule'
  AND NOT EXISTS (SELECT 1 FROM app_config_type WHERE code = 'ValidityExpressionRef');
