package cyrodracs.testkit;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;

import java.util.List;

/** A GRID element inside a form; scope is {@code <form>.<element>}. */
public final class FormGrid {
    private final Page page;
    private final String scope;

    FormGrid(Page page, String scope) {
        this.page = page;
        this.scope = scope;
    }

    public Locator grid() { return page.getByTestId(TestIds.grid(scope)); }

    public Locator cell(Object pk, String column) {
        return page.getByTestId(TestIds.cell(scope, pk, column));
    }

    public String cellText(Object pk, String column) {
        Locator c = cell(pk, column);
        c.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        return FlutterUi.text(c);
    }

    /**
     * Clicks "+" of this GRID and returns the child form it opens. A saved
     * parent: the child's save is a normal save ({@link EntityForm#save}).
     * An unsaved parent: the child becomes a pending row
     * ({@link EntityForm#keepAsPending}).
     */
    public EntityForm add(String childForm) {
        FlutterUi.click(addButton());
        return EntityForm.current(page, childForm);
    }

    /**
     * The "+" button. Until 2026-12-17 the clear-filters button next to it
     * could carry the same ID (an unkeyed header button reused by Flutter;
     * testing.md T10.4); the header buttons are keyed now.
     */
    private Locator addButton() {
        return page.getByTestId(TestIds.gridButton(scope, "add"));
    }

    /**
     * Opens a saved row in the GRID's row form (edit icon) and waits until
     * it is open with its data and its first evaluation has answered (the
     * form's "checking" marker, widgetLibrary.md WG10.5).
     */
    public EntityForm edit(Object pk, String childForm) {
        Locator edit = page.getByTestId(TestIds.rowAction(scope, pk, "edit"));
        FlutterUi.waitForChecks(page, childForm, false, () -> FlutterUi.click(edit));
        return EntityForm.current(page, childForm);
    }

    /**
     * Clicks "+" of this GRID and returns the code of the form that opens,
     * whichever it is (to check that it is the expected one).
     */
    public String clickAdd() {
        FlutterUi.click(addButton());
        return EntityForm.waitForForm(page, scope.substring(0, scope.indexOf('.')));
    }

    /** Whether this GRID shows "+". */
    public boolean hasAdd() {
        grid().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        return addButton().count() > 0;
    }

    /**
     * Deletes a saved row (delete icon + confirm) and waits for the
     * backend's answer; returns the body of the response.
     */
    public String deleteRow(Object pk) {
        Locator delete = page.getByTestId(TestIds.rowAction(scope, pk, "delete"));
        FlutterUi.scrollIntoWindow(delete, grid());
        FlutterUi.click(delete);
        Locator confirm = page.getByTestId(TestIds.DIALOG_CONFIRM);
        return FlutterUi.waitForGraphQl(page, "DeleteGridEntity", () -> FlutterUi.click(confirm));
    }

    /** Clicks into a column filter, so that keys typed next go there. */
    public void focusFilter(String column) {
        FlutterUi.focusInput(page, page.getByTestId(TestIds.filter(scope, column)));
    }

    /**
     * Types into the focused column filter one key at a time, waiting for
     * the filtered data after each key (slower than the 300 ms debounce);
     * fails when the filter loses the focus, its text or its cursor.
     */
    public void typeSlowly(String column, String text) {
        GridColumns.typeSlowly(page, scope, column, text, "GridData");
    }

    /** Width of a column in pixels. */
    public double columnWidth(String column) {
        return GridColumns.width(page, scope, column);
    }

    /** Drags the right border of a column by {@code dx} pixels (positive = wider). */
    public void dragColumnBorder(String column, double dx) {
        GridColumns.dragBorder(page, scope, column, dx);
    }

    /** Clicks the reload button of this GRID and waits for its data. */
    public void reload() {
        Locator b = page.getByTestId(TestIds.gridButton(scope, "reload"));
        FlutterUi.waitForGraphQl(page, "GridData", () -> FlutterUi.click(b));
    }

    /** Indexes of the pending (unsaved) rows, from the cells of {@code column}. */
    public List<String> pendingIds(String column) {
        return FlutterUi.idsMatching(page, "grid." + scope + ".pending.", "." + column);
    }

    /** Rows shown: saved plus pending, counted by the cells of {@code column}. */
    public int rowCount(String column) {
        grid().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        return rowIds(column).size() + pendingIds(column).size();
    }

    /** Primary keys of the rendered (saved) rows, from the cells of {@code column}. */
    public List<String> rowIds(String column) {
        return FlutterUi.idsMatching(page, "grid." + scope + ".row.", "." + column);
    }
}
