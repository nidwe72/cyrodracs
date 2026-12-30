package sciens.cyrodracs.form;

/**
 * What an {@link Action} does (renderables.md RN2.8, RN15.16 "3-7 built";
 * parley P20 A, P97 A). Step 3 offers the framework's actions only; a form
 * runs these two. Add, edit, back, next and finish join with the phases that
 * draw them (the Table's slots 3-8, the Wizard 3-11); custom actions with
 * their own Java come with a real case.
 */
public enum ActionType {
    /** Saves the record (the form's Save, P97 A: on by default). */
    SAVE,
    /** Deletes the record after asking, with the list's delete (P97 A: off by default). */
    DELETE
}
