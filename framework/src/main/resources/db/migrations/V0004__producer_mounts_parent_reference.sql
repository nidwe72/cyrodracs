-- V0004 The producer's mount table by parentReference (framework phase
-- G9b2, 2026-12-14; gridElement.md G9). Before, the same link was stated
-- twice: the filter expression producerMountFilter (rows of the edited
-- producer) and the context binding cameraProducerBinding (sets the
-- producer on "+"). Now the GRID lensMountMappings names it once:
-- ParentReference cameraProducer. The provider mountsForCurrentProducer
-- stays, plain, for its sort by mount name.
-- Idempotent; rows are found by code, never by id.

INSERT INTO app_config_object (code, enum_value, parent_object_id, type_id)
SELECT 'cameraProducer', NULL, e.id, (SELECT id FROM app_config_type WHERE code = 'ParentReference')
FROM app_config_object e
JOIN app_config_type et ON et.id = e.type_id AND et.code = 'DataFormElement'
JOIN app_config_object f ON f.id = e.parent_object_id AND f.code = 'cameraProducer'
WHERE e.code = 'lensMountMappings'
  AND NOT EXISTS (SELECT 1 FROM app_config_object c
                  JOIN app_config_type ct ON ct.id = c.type_id AND ct.code = 'ParentReference'
                  WHERE c.parent_object_id = e.id);

-- The context binding: its two values, then itself
DELETE FROM app_config_object
WHERE parent_object_id IN (SELECT o.id FROM app_config_object o
                           JOIN app_config_type t ON t.id = o.type_id AND t.code = 'ContextBinding'
                           WHERE o.code = 'cameraProducerBinding');
DELETE FROM app_config_object
WHERE code = 'cameraProducerBinding'
  AND type_id = (SELECT id FROM app_config_type WHERE code = 'ContextBinding');

-- The provider's filter expression reference
DELETE FROM app_config_object
WHERE code = 'producerMountFilter'
  AND type_id = (SELECT id FROM app_config_type WHERE code = 'FilterInjectableRef')
  AND parent_object_id IN (SELECT o.id FROM app_config_object o
                           JOIN app_config_type t ON t.id = o.type_id AND t.code = 'EntityProvider'
                           WHERE o.code = 'mountsForCurrentProducer');

-- The expression itself, once nothing names it any more
DELETE FROM app_config_object
WHERE parent_object_id IN (SELECT o.id FROM app_config_object o
                           JOIN app_config_type t ON t.id = o.type_id AND t.code = 'Expression'
                           WHERE o.code = 'producerMountFilter')
  AND NOT EXISTS (SELECT 1 FROM app_config_object r
                  JOIN app_config_type rt ON rt.id = r.type_id
                  WHERE r.code = 'producerMountFilter' AND rt.code <> 'Expression');
DELETE FROM app_config_object
WHERE code = 'producerMountFilter'
  AND type_id = (SELECT id FROM app_config_type WHERE code = 'Expression')
  AND NOT EXISTS (SELECT 1 FROM app_config_object r
                  JOIN app_config_type rt ON rt.id = r.type_id
                  WHERE r.code = 'producerMountFilter' AND rt.code <> 'Expression');
