package sciens.cyrodracs.form;

/**
 * What an {@link Action} does (renderables.md RN2.8, RN15.16 "3-7 built";
 * parley P20 A, P97 A). Step 3 offers the framework's actions only: a form
 * runs Save and Delete, a Table (phase 3-8, RN15.16 "3-8 built") Add in its
 * actions slot and Edit and Delete in its row actions slot. Back, next and
 * finish join with the Wizard (3-11); custom actions with their own Java come
 * with a real case.
 */
public enum ActionType {
    /** Saves the record (the form's Save, P97 A: on by default). */
    SAVE,
    /** Deletes the record after asking, with the list's delete (P97 A: off by default); in a Table's row actions the row (flag {@code allowDelete}). */
    DELETE,
    /** Opens the table's row form for a new row (a Table's actions slot, phase 3-8; flag {@code allowAdd}). */
    ADD,
    /** Opens the table's row form for this row (a Table's row actions slot, phase 3-8; flag {@code allowEdit}). */
    EDIT
}
