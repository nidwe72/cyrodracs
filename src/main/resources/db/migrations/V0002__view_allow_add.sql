-- V0002 "+" switch on list views (framework phase V5, 2026-12-14;
-- viewIntegration.md V5). Adds the type ViewNodeAllowAdd and hides "+" on
-- the three filtered camera views, where "+" opened an empty camera form
-- whose new camera did not belong to the view's filter.
-- Idempotent; rows are found by code, never by id.

INSERT INTO app_config_type (code, is_collection, is_enum, field_name, java_type, parent_type_id)
SELECT 'ViewNodeAllowAdd', 0, 0, 'allowAdd', 'java.lang.Boolean', p.id
FROM app_config_type p
WHERE p.code = 'ViewNode'
  AND NOT EXISTS (SELECT 1 FROM app_config_type WHERE code = 'ViewNodeAllowAdd');

INSERT INTO app_config_object (code, enum_value, parent_object_id, type_id)
SELECT 'false', NULL, v.id, (SELECT id FROM app_config_type WHERE code = 'ViewNodeAllowAdd')
FROM app_config_object v
JOIN app_config_type vt ON vt.id = v.type_id AND vt.code = 'ViewNode'
WHERE v.code IN ('Nikon', 'Minolta', 'chinonCameras')
  AND NOT EXISTS (SELECT 1 FROM app_config_object c
                  JOIN app_config_type ct ON ct.id = c.type_id AND ct.code = 'ViewNodeAllowAdd'
                  WHERE c.parent_object_id = v.id);
