package cyrodracs.testkit;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** An entity list (ViewNode of type ENTITY_LIST): grid, filters, paging, row actions. */
public final class EntityList {
    private static final Locator.WaitForOptions ATTACHED =
            new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED);

    private final Page page;
    private final String view;

    private EntityList(Page page, String view) {
        this.page = page;
        this.view = view;
    }

    /** Opens the list from the navigation tree and waits for its data. */
    public static EntityList open(Page page, String view) {
        Locator node = FlutterUi.menuNode(page, view);
        FlutterUi.scrollMenuIntoWindow(node);
        FlutterUi.waitForGraphQl(page, "ViewData", () -> FlutterUi.doubleTap(page, node));
        EntityList list = new EntityList(page, view);
        list.grid().waitFor(ATTACHED);
        return list;
    }

    /** The list that is currently shown, e.g. after returning from a form. */
    public static EntityList current(Page page, String view) {
        EntityList list = new EntityList(page, view);
        list.grid().waitFor(ATTACHED);
        return list;
    }

    public Locator grid() { return page.getByTestId(TestIds.grid(view)); }

    /** The number in "(N total)". */
    public int total() {
        String text = FlutterUi.text(page.getByTestId(TestIds.total(view)));
        Matcher m = Pattern.compile("(\\d+)").matcher(text);
        if (!m.find()) throw new AssertionError("no number in total text '" + text + "'");
        return Integer.parseInt(m.group(1));
    }

    public Locator cell(Object pk, String column) {
        return page.getByTestId(TestIds.cell(view, pk, column));
    }

    public String cellText(Object pk, String column) {
        Locator c = cell(pk, column);
        c.waitFor(ATTACHED);
        return FlutterUi.text(c);
    }

    /** Primary keys of the rendered rows, top to bottom (from the cells of {@code column}). */
    public List<String> rowIds(String column) {
        return FlutterUi.idsMatching(page, "grid." + view + ".row.", "." + column);
    }

    /** Types into a column filter and waits for the filtered data. Empty text clears it. */
    public void filter(String column, String text) {
        FlutterUi.typeInto(page, page.getByTestId(TestIds.filter(view, column)), text, "ViewData");
    }

    /** Clicks the column label (cycles none → ascending → descending) and waits for the data. */
    public void toggleSort(String column) {
        Locator label = page.getByTestId(TestIds.sort(view, column));
        FlutterUi.waitForGraphQl(page, "ViewData", () -> FlutterUi.click(label));
    }

    /** Clicks into a column filter, so that keys typed next go there. */
    public void focusFilter(String column) {
        FlutterUi.focusInput(page, page.getByTestId(TestIds.filter(view, column)));
    }

    /**
     * Types into the focused column filter one key at a time, waiting for
     * the filtered data after each key (slower than the 300 ms debounce);
     * fails when the filter loses the focus, its text or its cursor.
     */
    public void typeSlowly(String column, String text) {
        GridColumns.typeSlowly(page, view, column, text, "ViewData");
    }

    /** Width of a column in pixels. */
    public double columnWidth(String column) {
        return GridColumns.width(page, view, column);
    }

    /** Drags the right border of a column by {@code dx} pixels (positive = wider). */
    public void dragColumnBorder(String column, double dx) {
        GridColumns.dragBorder(page, view, column, dx);
    }

    public void clearFilters() {
        clickButton("clearFilters", "ViewData");
    }

    /** Clicks the reload button and waits for the data. */
    public void reload() { clickButton("reload", "ViewData"); }

    public void nextPage() { clickButton("page.next", "ViewData"); }
    public void previousPage() { clickButton("page.prev", "ViewData"); }
    public void firstPage() { clickButton("page.first", "ViewData"); }
    public void lastPage() { clickButton("page.last", "ViewData"); }

    /** Whether the list shows "+" (the view allows adding). */
    public boolean hasAdd() {
        return page.getByTestId(TestIds.gridButton(view, "add")).count() > 0;
    }

    /**
     * Clicks "+" and returns the code of the form that opens, whichever it
     * is (to check that it is the expected one).
     */
    public String clickAdd() {
        FlutterUi.click(page.getByTestId(TestIds.gridButton(view, "add")));
        return EntityForm.waitForForm(page, null);
    }

    /** Opens the record in its form (edit icon) and waits for its data. */
    public EntityForm edit(Object pk, String formCode) {
        Locator edit = page.getByTestId(TestIds.rowAction(view, pk, "edit"));
        FlutterUi.waitForGraphQl(page, "LoadFormData", () -> FlutterUi.click(edit));
        return EntityForm.current(page, formCode);
    }

    /** Opens an empty form for a new record. */
    public EntityForm add(String formCode) {
        FlutterUi.click(page.getByTestId(TestIds.gridButton(view, "add")));
        return EntityForm.current(page, formCode);
    }

    /**
     * Deletes a record (delete icon + confirm) and waits until the list is
     * reloaded; returns the body of the delete mutation's response.
     */
    public String delete(Object pk) {
        FlutterUi.click(page.getByTestId(TestIds.rowAction(view, pk, "delete")));
        Locator confirm = page.getByTestId(TestIds.DIALOG_CONFIRM);
        String[] body = new String[1];
        FlutterUi.waitForGraphQl(page, "ViewData",
                () -> body[0] = FlutterUi.waitForGraphQl(page, "DeleteViewEntity", () -> FlutterUi.click(confirm)));
        return body[0];
    }

    /**
     * Tries to delete a record that the backend refuses (it is still
     * referenced): waits for the refusal dialog, returns its message and
     * closes it. The list is not reloaded.
     */
    public String deleteRefused(Object pk) {
        FlutterUi.click(page.getByTestId(TestIds.rowAction(view, pk, "delete")));
        Locator confirm = page.getByTestId(TestIds.DIALOG_CONFIRM);
        FlutterUi.waitForGraphQl(page, "DeleteViewEntity", () -> FlutterUi.click(confirm));
        Locator message = page.getByTestId(TestIds.LIST_DELETE_ERROR);
        message.waitFor(new Locator.WaitForOptions().setState(com.microsoft.playwright.options.WaitForSelectorState.ATTACHED));
        String text = FlutterUi.text(message);
        FlutterUi.click(page.getByTestId(TestIds.DIALOG_CLOSE));
        return text;
    }

    private void clickButton(String button, String operation) {
        Locator b = page.getByTestId(TestIds.gridButton(view, button));
        FlutterUi.waitForGraphQl(page, operation, () -> FlutterUi.click(b));
    }
}
