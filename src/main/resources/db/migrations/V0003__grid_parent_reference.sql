-- V0003 GRID parentReference type (framework phase G9b1, 2026-12-14;
-- gridElement.md G9). Only the type row; no configuration uses it yet
-- (the producer's mount table is converted in G9b2). Idempotent.

INSERT INTO app_config_type (code, is_collection, is_enum, field_name, java_type, parent_type_id)
SELECT 'ParentReference', 0, 0, 'parentReference', 'java.lang.String', p.id
FROM app_config_type p
WHERE p.code = 'DataFormElement'
  AND NOT EXISTS (SELECT 1 FROM app_config_type WHERE code = 'ParentReference');
