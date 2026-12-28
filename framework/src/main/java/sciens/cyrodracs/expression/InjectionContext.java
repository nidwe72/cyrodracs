package sciens.cyrodracs.expression;

import java.util.Map;

/**
 * Read-only API available to injectable expressions.
 * This is the ONLY object injected into snippet/class execution —
 * injectables cannot access EntityManager, Spring beans, or anything else.
 */
public interface InjectionContext {

    /**
     * The entity currently in the editor, as a typed instance.
     * Built from form state (reflects unsaved edits) with @ManyToOne
     * relationships loaded from DB for full navigation.
     *
     * The returned entity is TRANSIENT — not JPA-managed, not attached to
     * any persistence context. Calling setters has no effect on the database.
     *
     * Returns null in "create new" mode before any data exists.
     */
    <T> T getEditorEntity(Class<T> entityClass);

    /** Non-generic overload for Janino compatibility. Returns the raw editor entity. */
    Object getEditorEntity();

    /**
     * The record being rendered or evaluated (renderables.md RN6.2, parley
     * P25 A). In a renderer injectable or a rule on a renderer piece it is an
     * <b>isolated copy</b> of the row's record with its loaded references: a
     * setter changes only that copy. In a form it is the editor entity
     * ({@link #getEditorEntity()}), so an expression reads the record the
     * same way in a form and in a list.
     */
    default Object getRecord() {
        return getEditorEntity();
    }

    /**
     * Only in the visibility rule of a GRID element: how many rows the table
     * holds for the record as stored (0 for a record not saved yet), so a
     * rule can keep a table visible while it has rows (`lenses.md` L18.33).
     * {@code null} in every other expression.
     * Counted before the expression runs: expressions have no database.
     */
    Long getGridRowCount();

    /** Current form field values as a read-only map. */
    Map<String, String> getFormState();

    /** Get a single form field value by its dataBinding path. */
    String getFormValue(String dataBindingPath);

    /** Route parameters (e.g., viewNodeCode, URL query params). */
    Map<String, String> getRouteParams();

    String getRouteParam(String name);

    /** Session-level data (current user, locale, etc.). */
    Map<String, String> getSessionData();

    String getSessionValue(String key);
}
