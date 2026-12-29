package sciens.cyrodracs.appconfig.service;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import sciens.cyrodracs.appconfig.ConfigIssue;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * The safety net of live editing (renderables.md RN7.3, formDesigner.md
 * DS5.3, DS5.4, DS5.8; parley P115 A, FD23 A, FD24 A; phase 1b-6), kept in
 * the tables of V0074. Every method runs inside the transaction of a change
 * ({@link AppConfigChangeService#apply(Runnable, ConfigEdit)}), so a refused
 * change keeps nothing of it.
 *
 * <ul>
 *   <li><b>Session</b> (DS5.8): an id the browser makes when the
 *       configuration editor opens. It ends when the editor is closed
 *       ({@link #end}); a session without an edit for {@link #IDLE_HOURS}
 *       hours counts as ended. A backend restart does not end it: the log is
 *       in the database (the version check still asks for a reload).</li>
 *   <li><b>Session copy</b> (FD23 A): before the first change of a session,
 *       every row of {@code app_config_object} (not the type rows, not the
 *       data). {@link #restore} puts all of them back, all or nothing. The
 *       copies of the newest {@link #KEPT_COPIES} sessions are kept; an
 *       ended session keeps its copy until it falls out of them.</li>
 *   <li><b>Undo log</b> (FD24 A): one step per saved change, with the rows it
 *       changed before and after (by row id; a row on one side only was added
 *       or deleted). Undo writes the "before" rows only while the "after" rows
 *       are still as written, redo the "after" rows only while the "before"
 *       rows are; otherwise "changed since" and nothing is written. A new step
 *       drops the steps undone before it. Rows come back with their old ids
 *       (SQLite may have given a deleted row's id to a new row: then the rows
 *       are not as written, and undo refuses).</li>
 * </ul>
 */
@Service
public class ConfigEditLog {

    /** Hours without an edit after which a session counts as ended (its log is dropped). */
    public static final int IDLE_HOURS = 12;

    /** How many sessions keep their copy (the newest by copy time). */
    public static final int KEPT_COPIES = 5;

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final EntityManager em;

    public ConfigEditLog(EntityManager em) {
        this.em = em;
    }

    /** One configuration object row, as stored. */
    public record Row(long id, Long typeId, String code, Long parentId, String enumValue, Integer position) {}

    /** The state of a session for the editor (GraphQL {@code ConfigEditSession}). */
    public record ConfigEditSession(String session, String copyTakenAt, List<String> undoSteps, List<String> redoSteps) {}

    // ---- reading the rows ----

    /** Every configuration object row by id. */
    public Map<Long, Row> rows() {
        @SuppressWarnings("unchecked")
        List<Object[]> raw = em.createNativeQuery(
                "SELECT id, type_id, code, parent_object_id, enum_value, position FROM app_config_object").getResultList();
        Map<Long, Row> out = new HashMap<>(raw.size() * 2);
        for (Object[] r : raw) {
            Row row = row(r, 0);
            out.put(row.id(), row);
        }
        return out;
    }

    private static Row row(Object[] r, int from) {
        return new Row(((Number) r[from]).longValue(), toLong(r[from + 1]), (String) r[from + 2],
                toLong(r[from + 3]), (String) r[from + 4], r[from + 5] == null ? null : ((Number) r[from + 5]).intValue());
    }

    private static Long toLong(Object o) {
        return o == null ? null : ((Number) o).longValue();
    }

    private static String now() {
        return LocalDateTime.now().format(TIME);
    }

    // ---- sessions ----

    /**
     * Makes sure {@code session} exists and has its copy, taken from the
     * rows as they are now (called before the session's change, so the copy
     * holds the rows before its first change); notes the edit time. On a session's first change, the logs of ended sessions
     * and the copies beyond the newest {@link #KEPT_COPIES} are dropped.
     */
    public void touch(String session) {
        String now = now();
        Number exists = (Number) em.createNativeQuery(
                "SELECT COUNT(*) FROM app_config_edit_session WHERE session_id = ?1").setParameter(1, session)
                .getSingleResult();
        if (exists.intValue() == 0) {
            em.createNativeQuery("INSERT INTO app_config_edit_session (session_id, started_at, last_edit_at,"
                    + " copy_taken_at) VALUES (?1, ?2, ?2, ?2)").setParameter(1, session).setParameter(2, now)
                    .executeUpdate();
            em.createNativeQuery("INSERT INTO app_config_session_copy (session_id, id, type_id, code,"
                    + " parent_object_id, enum_value, position) SELECT ?1, id, type_id, code, parent_object_id,"
                    + " enum_value, position FROM app_config_object").setParameter(1, session).executeUpdate();
            prune(session);
        } else {
            em.createNativeQuery("UPDATE app_config_edit_session SET last_edit_at = ?2 WHERE session_id = ?1")
                    .setParameter(1, session).setParameter(2, now).executeUpdate();
        }
    }

    /** Drops the logs of ended sessions and the copies beyond the newest ones (never of {@code keep}). */
    private void prune(String keep) {
        String idleSince = LocalDateTime.now().minusHours(IDLE_HOURS).format(TIME);
        @SuppressWarnings("unchecked")
        List<Object> idle = em.createNativeQuery("SELECT session_id FROM app_config_edit_session"
                + " WHERE last_edit_at < ?1 AND session_id <> ?2").setParameter(1, idleSince).setParameter(2, keep)
                .getResultList();
        for (Object s : idle) dropSteps((String) s);
        @SuppressWarnings("unchecked")
        List<Object> byAge = em.createNativeQuery("SELECT session_id FROM app_config_edit_session"
                + " WHERE copy_taken_at IS NOT NULL ORDER BY copy_taken_at DESC, started_at DESC").getResultList();
        for (int i = KEPT_COPIES; i < byAge.size(); i++) {
            String s = (String) byAge.get(i);
            if (s.equals(keep)) continue;
            dropSteps(s);
            em.createNativeQuery("DELETE FROM app_config_session_copy WHERE session_id = ?1").setParameter(1, s)
                    .executeUpdate();
            em.createNativeQuery("DELETE FROM app_config_edit_session WHERE session_id = ?1").setParameter(1, s)
                    .executeUpdate();
        }
    }

    private void dropSteps(String session) {
        em.createNativeQuery("DELETE FROM app_config_edit_step_row WHERE step_id IN"
                + " (SELECT step_id FROM app_config_edit_step WHERE session_id = ?1)").setParameter(1, session)
                .executeUpdate();
        em.createNativeQuery("DELETE FROM app_config_edit_step WHERE session_id = ?1").setParameter(1, session)
                .executeUpdate();
    }

    /** The editor was closed (DS5.4): the session's undo log goes; its copy stays (see {@link #prune}). */
    @org.springframework.transaction.annotation.Transactional
    public void end(String session) {
        dropSteps(session);
    }

    /** The session's copy time and the names of its undo and redo steps (newest undo first, next redo first). */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public ConfigEditSession info(String session) {
        @SuppressWarnings("unchecked")
        List<Object> copy = em.createNativeQuery("SELECT copy_taken_at FROM app_config_edit_session"
                + " WHERE session_id = ?1").setParameter(1, session).getResultList();
        @SuppressWarnings("unchecked")
        List<Object[]> steps = em.createNativeQuery("SELECT label, undone FROM app_config_edit_step"
                + " WHERE session_id = ?1 ORDER BY seq").setParameter(1, session).getResultList();
        List<String> undo = new ArrayList<>();
        List<String> redo = new ArrayList<>();
        for (Object[] s : steps) {
            if (((Number) s[1]).intValue() == 0) undo.add(0, (String) s[0]);
            else redo.add((String) s[0]);
        }
        return new ConfigEditSession(session, copy.isEmpty() ? null : (String) copy.get(0), undo, redo);
    }

    // ---- recording ----

    /**
     * Writes one undo step of {@code session} from the rows before and after
     * a change: only the rows that differ. A change that changed no row
     * writes no step. The steps undone before are dropped (no redo after a
     * new step).
     */
    public void record(String session, String label, Map<Long, Row> before, Map<Long, Row> after) {
        Set<Long> changed = new TreeSet<>();
        for (Map.Entry<Long, Row> e : before.entrySet()) {
            if (!Objects.equals(e.getValue(), after.get(e.getKey()))) changed.add(e.getKey());
        }
        for (Long id : after.keySet()) if (!before.containsKey(id)) changed.add(id);
        if (changed.isEmpty()) return;
        em.createNativeQuery("DELETE FROM app_config_edit_step_row WHERE step_id IN (SELECT step_id FROM"
                + " app_config_edit_step WHERE session_id = ?1 AND undone = 1)").setParameter(1, session).executeUpdate();
        em.createNativeQuery("DELETE FROM app_config_edit_step WHERE session_id = ?1 AND undone = 1")
                .setParameter(1, session).executeUpdate();
        Number seq = (Number) em.createNativeQuery("SELECT COALESCE(MAX(seq), 0) + 1 FROM app_config_edit_step"
                + " WHERE session_id = ?1").setParameter(1, session).getSingleResult();
        em.createNativeQuery("INSERT INTO app_config_edit_step (session_id, seq, label, undone, made_at)"
                + " VALUES (?1, ?2, ?3, 0, ?4)").setParameter(1, session).setParameter(2, seq.intValue())
                .setParameter(3, label).setParameter(4, now()).executeUpdate();
        Number stepId = (Number) em.createNativeQuery("SELECT last_insert_rowid()").getSingleResult();
        for (Long id : changed) {
            if (before.containsKey(id)) insertStepRow(stepId.longValue(), "before", before.get(id));
            if (after.containsKey(id)) insertStepRow(stepId.longValue(), "after", after.get(id));
        }
    }

    private void insertStepRow(long stepId, String side, Row r) {
        em.createNativeQuery("INSERT INTO app_config_edit_step_row (step_id, side, id, type_id, code,"
                        + " parent_object_id, enum_value, position) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)")
                .setParameter(1, stepId).setParameter(2, side).setParameter(3, r.id()).setParameter(4, r.typeId())
                .setParameter(5, r.code()).setParameter(6, r.parentId()).setParameter(7, r.enumValue())
                .setParameter(8, r.position()).executeUpdate();
    }

    // ---- undo, redo, restore ----

    /** A step of the log: its id, name and its rows before and after (by row id). */
    private record Step(long id, String label, Map<Long, Row> before, Map<Long, Row> after) {
        Set<Long> ids() {
            Set<Long> all = new LinkedHashSet<>(before.keySet());
            all.addAll(after.keySet());
            return all;
        }
    }

    private Step step(long stepId, String label) {
        @SuppressWarnings("unchecked")
        List<Object[]> raw = em.createNativeQuery("SELECT side, id, type_id, code, parent_object_id, enum_value,"
                + " position FROM app_config_edit_step_row WHERE step_id = ?1").setParameter(1, stepId).getResultList();
        Map<Long, Row> before = new LinkedHashMap<>();
        Map<Long, Row> after = new LinkedHashMap<>();
        for (Object[] r : raw) {
            Row row = row(r, 1);
            ("before".equals(r[0]) ? before : after).put(row.id(), row);
        }
        return new Step(stepId, label, before, after);
    }

    /** The step undo or redo takes: the newest done one, or the oldest undone one. */
    private Step next(String session, boolean undo) {
        @SuppressWarnings("unchecked")
        List<Object[]> raw = em.createNativeQuery("SELECT step_id, label FROM app_config_edit_step"
                + " WHERE session_id = ?1 AND undone = ?2 ORDER BY seq " + (undo ? "DESC" : "ASC") + " LIMIT 1")
                .setParameter(1, session).setParameter(2, undo ? 0 : 1).getResultList();
        if (raw.isEmpty()) return null;
        return step(((Number) raw.get(0)[0]).longValue(), (String) raw.get(0)[1]);
    }

    /**
     * Undoes ({@code undo}) or redoes the next step of {@code session}:
     * returns its name. Refused (nothing written) when there is no step or
     * the rows changed since.
     */
    public String undoOrRedo(String session, boolean undo) {
        Step step = next(session, undo);
        if (step == null) {
            throw refused("NOTHING_TO_" + (undo ? "UNDO" : "REDO"), "There is nothing to " + (undo ? "undo" : "redo")
                    + " in this session.");
        }
        Map<Long, Row> expected = undo ? step.after() : step.before();
        Map<Long, Row> target = undo ? step.before() : step.after();
        Map<Long, Row> now = rows();
        for (Long id : step.ids()) {
            if (!Objects.equals(expected.get(id), now.get(id))) {
                throw refused("CHANGED_SINCE", "Changed since: '" + step.label() + "' cannot be "
                        + (undo ? "undone" : "redone") + ", the rows it wrote were changed after it (row " + id
                        + "); nothing was changed.");
            }
        }
        for (Long id : step.ids()) write(id, target.get(id));
        em.createNativeQuery("UPDATE app_config_edit_step SET undone = ?2 WHERE step_id = ?1")
                .setParameter(1, step.id()).setParameter(2, undo ? 1 : 0).executeUpdate();
        return step.label();
    }

    /** Puts row {@code id} into the state {@code row} (null: absent). */
    private void write(long id, Row row) {
        em.createNativeQuery("DELETE FROM app_config_object WHERE id = ?1").setParameter(1, id).executeUpdate();
        if (row != null) {
            em.createNativeQuery("INSERT INTO app_config_object (id, type_id, code, parent_object_id, enum_value,"
                    + " position) VALUES (?1, ?2, ?3, ?4, ?5, ?6)").setParameter(1, id).setParameter(2, row.typeId())
                    .setParameter(3, row.code()).setParameter(4, row.parentId()).setParameter(5, row.enumValue())
                    .setParameter(6, row.position()).executeUpdate();
        }
    }

    /**
     * Puts the configuration back to the session's copy, all or nothing
     * (FD23 A); the session's undo log goes with it (its steps no longer fit).
     */
    public void restore(String session) {
        Number copies = (Number) em.createNativeQuery("SELECT COUNT(*) FROM app_config_session_copy"
                + " WHERE session_id = ?1").setParameter(1, session).getSingleResult();
        if (copies.intValue() == 0) {
            throw refused("NO_SESSION_COPY", "This session has no copy yet: nothing was changed in it.");
        }
        em.createNativeQuery("DELETE FROM app_config_object").executeUpdate();
        em.createNativeQuery("INSERT INTO app_config_object (id, type_id, code, parent_object_id, enum_value,"
                + " position) SELECT id, type_id, code, parent_object_id, enum_value, position"
                + " FROM app_config_session_copy WHERE session_id = ?1").setParameter(1, session).executeUpdate();
        dropSteps(session);
    }

    private static AppConfigChangeService.ConfigChangeRejectedException refused(String code, String message) {
        return new AppConfigChangeService.ConfigChangeRejectedException(List.of(ConfigIssue.warning(code, null, message)));
    }
}
