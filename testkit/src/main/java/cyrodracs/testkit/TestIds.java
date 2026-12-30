package cyrodracs.testkit;

/**
 * Builds the test IDs of the scheme in testing.md T4.2. The frontend sets
 * them with {@code testId()} (lib/widgets/test_id.dart); both sides must
 * change together.
 */
public final class TestIds {
    private TestIds() {}

    public static String menu(String view) { return "menu." + view; }
    public static String path(int depth) { return "path." + depth; }

    /** Grid of an entity list ({@code view}) or of a GRID element ({@code form.element}). */
    public static String grid(String scope) { return "grid." + scope; }
    public static String total(String view) { return "grid." + view + ".total"; }
    public static String cell(String gridScope, Object pk, String column) {
        return "grid." + gridScope + ".row." + pk + "." + column;
    }
    public static String rowAction(String gridScope, Object pk, String action) {
        return "grid." + gridScope + ".row." + pk + "." + action;
    }
    /** Grid buttons: add, clearFilters, reload, page.first/prev/next/last. */
    public static String gridButton(String gridScope, String button) {
        return "grid." + gridScope + "." + button;
    }
    /**
     * An Action stored in a form table's actions slot (phase 3-8, renderables.md
     * RN15.16 "3-8 built"), by its code; the scope is {@code <form>.<table>}.
     */
    public static String tableAction(String gridScope, String action) {
        return "grid." + gridScope + ".action." + action;
    }
    /** An Action stored in a form table's rowActions slot (phase 3-8), in the row {@code pk}. */
    public static String tableRowAction(String gridScope, Object pk, String action) {
        return "grid." + gridScope + ".row." + pk + ".action." + action;
    }
    /** The clickable column label that cycles the sort order. */
    public static String sort(String gridScope, String column) {
        return "sort." + gridScope + "." + column;
    }
    public static String filter(String gridScope, String column) {
        return "filter." + gridScope + "." + column;
    }
    /** The drag handle on the right border of a column's header. */
    public static String resize(String gridScope, String column) {
        return "resize." + gridScope + "." + column;
    }

    public static String form(String form) { return "form." + form; }
    public static String formSave(String form) { return "form." + form + ".save"; }
    /** The form's title, drawn above its content when its title slot shows something (0.9.0). */
    public static String formTitle(String form) { return "form." + form + ".title"; }
    /** The form's Delete (its flag on; renderables.md RN10, P97 A, phase 3-7); it asks first ({@code dialog.confirm}). */
    public static String formDelete(String form) { return "form." + form + ".delete"; }
    /** An Action stored in the form's content (phase 3-7), by its code. */
    public static String formAction(String form, String action) { return "form." + form + ".action." + action; }
    /**
     * A Tabs piece of the form (renderables.md RN2.8, phase 3-9), by its code:
     * the tab row, or on a compact container (below 600 px) the dropdown that
     * stands for it.
     */
    public static String formTabs(String form, String tabs) { return "form." + form + ".tabs." + tabs; }
    /** One tab of the form by its code (phase 3-9): its button in the tab row, or its entry in the dropdown. */
    public static String formTab(String form, String tab) { return "form." + form + ".tab." + tab; }
    /** The red mark of a tab that holds an error (phase 3-9, P134 A). */
    public static String formTabError(String form, String tab) { return "form." + form + ".tab." + tab + ".error"; }
    /** The page of a tab while it is open (phase 3-9). */
    public static String formTabContent(String form, String tab) { return "form." + form + ".tab." + tab + ".content"; }
    /**
     * A FormRef of the form (renderables.md RN15.16 "3-10 built", phase 3-10),
     * by its code: its title, the children's cards and "+ Add".
     */
    public static String formRef(String form, String ref) { return "form." + form + ".formRef." + ref; }
    /** The FormRef's "+ Add" button (phase 3-10); off at the limit max. */
    public static String formRefAdd(String form, String ref) { return formRef(form, ref) + ".add"; }
    /** The FormRef's limits message after a blocked Save (phase 3-10). */
    public static String formRefMessage(String form, String ref) { return formRef(form, ref) + ".message"; }
    /** The card of the FormRef's child {@code n} (from 0, in the order shown; phase 3-10). */
    public static String formRefChild(String form, String ref, int n) { return formRef(form, ref) + ".child." + n; }
    /** The remove mark of child {@code n} (a new child goes, a stored one is deleted with Save; phase 3-10). */
    public static String formRefRemove(String form, String ref, int n) { return formRefChild(form, ref, n) + ".remove"; }
    /** "Undo" of a stored child marked for deletion (phase 3-10). */
    public static String formRefUndo(String form, String ref, int n) { return formRefChild(form, ref, n) + ".undo"; }
    /**
     * The test scope of the FormRef's child {@code n} (phase 3-10): its fields
     * are {@code field(formRefScope(form, ref, n), element)}.
     */
    public static String formRefScope(String form, String ref, int n) { return form + "." + ref + "." + n; }
    /**
     * The Wizard of a wizard form (renderables.md RN15.16 "3-11 built", phase
     * 3-11; a wizard form holds one Wizard): its step bar, or on a compact
     * container (below 600 px) the line "Step n of m · label".
     */
    public static String formWizard(String form) { return "form." + form + ".wizard"; }
    /** The wizard's Next (checks the current step; phase 3-11). */
    public static String wizardNext(String form) { return formWizard(form) + ".next"; }
    /** The wizard's Back (keeps what was typed; phase 3-11). */
    public static String wizardBack(String form) { return formWizard(form) + ".back"; }
    /** The wizard's Finish on its last step (saves everything in one transaction; phase 3-11). */
    public static String wizardFinish(String form) { return formWizard(form) + ".finish"; }
    /** The wizard's Cancel (asks once a field changed: {@code dialog.confirm}; phase 3-11). */
    public static String wizardCancel(String form) { return formWizard(form) + ".cancel"; }
    /** The summary of the earlier steps on the last step (phase 3-11, P136 A). */
    public static String wizardSummary(String form) { return formWizard(form) + ".summary"; }
    /** The red line on top of a step after a refused Finish (phase 3-11, P136 A). */
    public static String wizardNotSaved(String form) { return formWizard(form) + ".notSaved"; }
    /** One step of the wizard by its code (phase 3-11): its entry in the step bar; a visited one can be clicked. */
    public static String formStep(String form, String step) { return "form." + form + ".step." + step; }
    /** The "!" of a step that holds an error (phase 3-11, P136 A). */
    public static String formStepError(String form, String step) { return formStep(form, step) + ".error"; }
    /** The ✓ of a step already passed with Next (phase 3-11). */
    public static String formStepDone(String form, String step) { return formStep(form, step) + ".done"; }
    /** The page of a step while it is current (phase 3-11). */
    public static String formStepContent(String form, String step) { return formStep(form, step) + ".content"; }
    /** The "Edit" link of a step in the summary (opens that step; phase 3-11). */
    public static String formStepEdit(String form, String step) { return formStep(form, step) + ".edit"; }
    public static String field(String form, String element) { return "field." + form + "." + element; }
    /**
     * The form's marker while it checks (widgetLibrary.md WG10.5): a check,
     * an evaluation, a load or a save in flight, or the first evaluation
     * not answered yet.
     */
    public static String checking(String form) { return "form." + form + ".checking"; }
    /** The form's marker when it does not check: this prefix and the number of checks ended so far. */
    public static String checkedPrefix(String form) { return "form." + form + ".checked."; }

    /** Admin tab, "Config issues": one entry, the "no issues" text, the reload button. */
    public static String configIssue(int index) { return "configIssues.item." + index; }
    public static final String CONFIG_ISSUES_NONE = "configIssues.none";
    public static final String CONFIG_ISSUES_RELOAD = "configIssues.reload";

    /** Admin tab, "Config editor": a tree row by its node's code (collections: their name, e.g. dataForms); not unique. */
    public static String configTreeNode(String code) { return "configTree.node." + code; }
    /** Admin tab, "Config editor": the Entity drop-down of the open node. */
    public static final String CONFIG_EDITOR_ENTITY = "configEditor.entity";
    /** Expression editor dialog: the import block above the code (served by the backend). */
    public static final String EXPRESSION_EDITOR_IMPORTS = "expressionEditor.imports";

    /** Notice above open forms after a configuration change, and its "Reload form" button. */
    public static final String NOTICE_CONFIG_CHANGED = "notice.configChanged";
    public static final String NOTICE_CONFIG_CHANGED_RELOAD = "notice.configChanged.reload";

    /** Message after a failed delete of a grid row. */
    public static final String GRID_DELETE_ERROR = "grid.deleteError";
    /** Dialog after a refused delete in an entity list (row still referenced). */
    public static final String LIST_DELETE_ERROR = "list.deleteError";
    /** OK button of a message dialog. */
    public static final String DIALOG_CLOSE = "dialog.close";

    /** A form field whose data binding names no attribute. */
    public static String brokenBinding(String form, String element) { return field(form, element) + ".brokenBinding"; }

    public static final String DIALOG_CONFIRM = "dialog.confirm";
    public static final String DIALOG_CANCEL = "dialog.cancel";
}
