-- side: framework
-- V0074 Config edit sessions (renderables.md phase 1b-6, 2026-12-29;
-- RN7.3, formDesigner.md DS5.3, DS5.4, DS5.8; parley P115 A, FD23 A,
-- FD24 A).
--
-- The safety net of live editing keeps, per editor session (an id the
-- browser makes when the configuration editor opens, DS5.8):
--
--   app_config_edit_session   one row per session: when it started, its
--                             last edit, when its copy was taken
--   app_config_session_copy   the session copy (FD23 A): every row of
--                             app_config_object as it was before the
--                             session's first change, restored all or
--                             nothing
--   app_config_edit_step      the session's undo log (FD24 A): one row per
--                             saved step, in order (seq), undone or not
--   app_config_edit_step_row  the rows a step changed, before and after
--                             (side 'before' / 'after'); a row id listed
--                             on one side only was added or deleted by the
--                             step
--
-- Only the configuration objects are copied, not the type rows (the
-- editor never writes those) and not the entity data. The tables hold no
-- configuration, so the configuration loader and the config-diff tool do
-- not read them. Idempotent: tables that exist are left alone.

CREATE TABLE IF NOT EXISTS app_config_edit_session (
    session_id    TEXT PRIMARY KEY,
    started_at    TEXT NOT NULL,
    last_edit_at  TEXT NOT NULL,
    copy_taken_at TEXT
);

CREATE TABLE IF NOT EXISTS app_config_session_copy (
    session_id       TEXT NOT NULL,
    id               INTEGER NOT NULL,
    type_id          INTEGER,
    code             TEXT,
    parent_object_id INTEGER,
    enum_value       TEXT,
    position         INTEGER,
    PRIMARY KEY (session_id, id)
);

CREATE TABLE IF NOT EXISTS app_config_edit_step (
    step_id    INTEGER PRIMARY KEY AUTOINCREMENT,
    session_id TEXT NOT NULL,
    seq        INTEGER NOT NULL,
    label      TEXT,
    undone     INTEGER NOT NULL DEFAULT 0,
    made_at    TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS app_config_edit_step_session ON app_config_edit_step (session_id, seq);

CREATE TABLE IF NOT EXISTS app_config_edit_step_row (
    step_id          INTEGER NOT NULL,
    side             TEXT NOT NULL,
    id               INTEGER NOT NULL,
    type_id          INTEGER,
    code             TEXT,
    parent_object_id INTEGER,
    enum_value       TEXT,
    position         INTEGER,
    PRIMARY KEY (step_id, side, id)
);
