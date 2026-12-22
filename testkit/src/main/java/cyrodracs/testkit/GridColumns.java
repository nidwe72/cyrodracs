package cyrodracs.testkit;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.BoundingBox;
import com.microsoft.playwright.options.WaitForSelectorState;


/**
 * Column filters and column widths of a grid (an entity list or a GRID
 * element), shared by {@link EntityList} and {@link FormGrid}. The grid
 * scope is the view code or {@code <form>.<element>} (testing.md T4.2).
 */
final class GridColumns {
    private GridColumns() {}

    /**
     * Types {@code text} into a column filter one key at a time, like a
     * slow typist: after each key it waits for the query the debounced
     * filter sends ({@code operation}, i.e. more than the 300 ms debounce
     * between keys) and for the grid to be rebuilt. Fails as soon as the
     * filter has lost the focus or its text differs from what was typed.
     */
    static void typeSlowly(Page page, String scope, String column, String text, String operation) {
        String id = TestIds.filter(scope, column);
        for (char c : text.toCharArray()) {
            FlutterUi.FocusedInput before = FlutterUi.focusedInput(page);
            if (before == null || !id.equals(before.testId())) {
                throw new AssertionError("before typing '" + c + "' the filter " + id
                        + " has no focus; focused: " + before);
            }
            String expected = before.value().substring(0, before.selectionStart()) + c
                    + before.value().substring(before.selectionEnd());
            int cursor = before.selectionStart() + 1;
            FlutterUi.waitForGraphQl(page, operation, () -> page.keyboard().type(String.valueOf(c)));
            FlutterUi.FocusedInput after = FlutterUi.waitForFocusedInput(page, id);
            if (after == null || !id.equals(after.testId()) || !expected.equals(after.value())
                    || after.selectionStart() != cursor || after.selectionEnd() != cursor) {
                throw new AssertionError("after typing '" + c + "' and the reload of the grid the filter "
                        + id + " should have the focus with text '" + expected + "' and the cursor at "
                        + cursor + "; focused: " + after);
            }
        }
    }

    /** Width of a column in pixels, from its header label (sort.<grid>.<column>). */
    static double width(Page page, String scope, String column) {
        Locator label = page.getByTestId(TestIds.sort(scope, column));
        label.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        BoundingBox box = label.boundingBox();
        if (box == null) throw new AssertionError("column " + scope + "." + column + " is not shown");
        return box.width;
    }

    /**
     * Drags the right border of a column by {@code dx} pixels (positive =
     * wider), with the mouse, in small steps like a person.
     */
    static void dragBorder(Page page, String scope, String column, double dx) {
        Locator handle = page.getByTestId(TestIds.resize(scope, column));
        handle.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        BoundingBox box = handle.boundingBox();
        if (box == null) throw new AssertionError("no resize handle for " + scope + "." + column);
        double x = box.x + box.width / 2;
        double y = box.y + box.height / 2;
        page.mouse().move(x, y);
        page.mouse().down();
        page.mouse().move(x + dx, y, new com.microsoft.playwright.Mouse.MoveOptions().setSteps(10));
        page.mouse().up();
        FlutterUi.nextFrames(page);
        FlutterUi.watchPause(page);
    }

}
