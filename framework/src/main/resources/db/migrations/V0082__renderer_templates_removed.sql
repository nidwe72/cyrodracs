-- side: framework
-- V0082 Renderer templates removed (renderables.md RN11 "a later V script
-- removes the templates", RN15.16 "1b-9 built"; phase 1b-9, 2026-12-30;
-- parley R6 A, O7 B, P117 A).
--
-- Since the switch (phase 1b-8, release 0.9.0) every place draws a renderer
-- by its tree; the Mustache template beside it (type EntityRendererTemplate,
-- written by V0071's converter next to each tree) was read only as a
-- fallback for a renderer without a tree and by the old = new gate. Every
-- renderer of the demo's dump and photracs' databases has a tree, so the
-- templates go, and with them their engine (LabelRenderer) and the gate
-- (TreeTemplateCheck). A renderer without a tree draws nothing from now on.
--
-- Removed, by kind (never by an application's code):
--   - every configuration row of type EntityRendererTemplate (a leaf: it
--     has no child rows);
--   - the same rows in the editor's safety net (V0074): the session copies
--     and the before/after rows of the undo log, so neither a restore nor an
--     undo brings a row of a removed type back;
--   - the type row EntityRendererTemplate itself, once no row uses it (the
--     descriptors no longer name it: EntityRenderer has no template
--     property any more).
-- Idempotent: on a database without the type nothing happens.

DELETE FROM app_config_object
WHERE type_id = (SELECT id FROM app_config_type WHERE code = 'EntityRendererTemplate');

DELETE FROM app_config_session_copy
WHERE type_id = (SELECT id FROM app_config_type WHERE code = 'EntityRendererTemplate');

DELETE FROM app_config_edit_step_row
WHERE type_id = (SELECT id FROM app_config_type WHERE code = 'EntityRendererTemplate');

DELETE FROM app_config_type
WHERE code = 'EntityRendererTemplate'
  AND NOT EXISTS (SELECT 1 FROM app_config_object o WHERE o.type_id = app_config_type.id)
  AND NOT EXISTS (SELECT 1 FROM app_config_type c WHERE c.parent_type_id = app_config_type.id);
