-- V0005 A table names the form of its rows (framework phase G9c1,
-- 2026-12-14; gridElement.md G9.6): GRID settings dataFormRef and
-- allowAdd, and a label on DataForm. Every AddAction is converted: its
-- target becomes the GRID's dataFormRef, its label the target form's
-- label. The AddAction rows stay until G9c2 removes them.
-- Idempotent; rows are found by code, never by id.

INSERT INTO app_config_type (code, is_collection, is_enum, field_name, java_type, parent_type_id)
SELECT 'GridDataFormRef', 0, 0, 'dataFormRef', 'java.lang.String', p.id
FROM app_config_type p
WHERE p.code = 'DataFormElement'
  AND NOT EXISTS (SELECT 1 FROM app_config_type WHERE code = 'GridDataFormRef');

INSERT INTO app_config_type (code, is_collection, is_enum, field_name, java_type, parent_type_id)
SELECT 'GridAllowAdd', 0, 0, 'allowAdd', 'java.lang.Boolean', p.id
FROM app_config_type p
WHERE p.code = 'DataFormElement'
  AND NOT EXISTS (SELECT 1 FROM app_config_type WHERE code = 'GridAllowAdd');

INSERT INTO app_config_type (code, is_collection, is_enum, field_name, java_type, parent_type_id)
SELECT 'DataFormLabel', 0, 0, 'label', 'java.lang.String', p.id
FROM app_config_type p
WHERE p.code = 'DataForm'
  AND NOT EXISTS (SELECT 1 FROM app_config_type WHERE code = 'DataFormLabel');

-- The GRID that owns an AddAction opens its target form
INSERT INTO app_config_object (code, enum_value, parent_object_id, type_id)
SELECT target.code, NULL, action.parent_object_id, (SELECT id FROM app_config_type WHERE code = 'GridDataFormRef')
FROM app_config_object action
JOIN app_config_type at ON at.id = action.type_id AND at.code = 'AddAction'
JOIN app_config_object target ON target.parent_object_id = action.id
JOIN app_config_type tt ON tt.id = target.type_id AND tt.code = 'AddActionTarget'
WHERE NOT EXISTS (SELECT 1 FROM app_config_object c
                  JOIN app_config_type ct ON ct.id = c.type_id AND ct.code = 'GridDataFormRef'
                  WHERE c.parent_object_id = action.parent_object_id);

-- The target form takes the action's label as its title
INSERT INTO app_config_object (code, enum_value, parent_object_id, type_id)
SELECT label.code, NULL, form.id, (SELECT id FROM app_config_type WHERE code = 'DataFormLabel')
FROM app_config_object action
JOIN app_config_type at ON at.id = action.type_id AND at.code = 'AddAction'
JOIN app_config_object target ON target.parent_object_id = action.id
JOIN app_config_type tt ON tt.id = target.type_id AND tt.code = 'AddActionTarget'
JOIN app_config_object label ON label.parent_object_id = action.id
JOIN app_config_type lt ON lt.id = label.type_id AND lt.code = 'AddActionLabel'
JOIN app_config_object form ON form.code = target.code
JOIN app_config_type ft ON ft.id = form.type_id AND ft.code = 'DataForm'
WHERE NOT EXISTS (SELECT 1 FROM app_config_object c
                  JOIN app_config_type ct ON ct.id = c.type_id AND ct.code = 'DataFormLabel'
                  WHERE c.parent_object_id = form.id);
