package cyrodracs.testkit;

import java.util.List;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;

/** A form field, found by its test ID {@code field.<form>.<element>}. */
public final class Field {
    private final Page page;
    private final Locator root;
    private final String id;

    Field(Page page, Locator root, String id) {
        this.page = page;
        this.root = root;
        this.id = id;
    }

    public Locator locator() { return root; }

    private Locator input() { return root.locator("input, textarea").first(); }

    private boolean hasInput() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        return root.locator("input, textarea").count() > 0;
    }

    /**
     * The value shown. Text fields: the input's value, which Flutter fills
     * only while the field has focus (testing.md T4.3), so the field is
     * focused first. Selects show "label + value" as two lines; the value
     * line is returned. Read-only fields (dotted bindings) show the value as
     * text under the test ID {@code field.<form>.<element>.value}. A
     * RADIO_GROUP: the text of its checked radio button ("" if none).
     */
    public String value() {
        // Read-only fields show their value as text with its own test ID
        // (recognised by the lock; after a rebuild the value node may still
        // be on its way, so it is awaited)
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        if (root.locator("[flt-semantics-identifier$='.locked']").count() > 0) {
            Locator readOnly = root.locator("[flt-semantics-identifier$='.value']").first();
            readOnly.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
            return FlutterUi.text(readOnly);
        }
        // A RADIO_GROUP: the text of the checked radio button, "" if none
        Locator radios = radios();
        if (radios.count() > 0) {
            Locator checked = root.locator("[role='radio'][aria-checked='true']");
            return checked.count() == 0 ? "" : FlutterUi.text(checked.first());
        }
        if (hasInput()) {
            input().focus();
            page.waitForTimeout(100); // Flutter syncs the value on focus
            String v = input().inputValue();
            // A searchable select opens its list on focus: close it again
            if (page.getByTestId(id + ".search").count() > 0) {
                page.keyboard().press("Escape");
                page.waitForCondition(() -> page.getByTestId(id + ".option").count() == 0);
            }
            return v;
        }
        String t = root.textContent();
        if (t == null) return "";
        java.util.List<String> lines = t.strip().lines().map(String::strip)
                .filter(l -> !l.isEmpty()).toList();
        return lines.isEmpty() ? "" : lines.get(lines.size() - 1);
    }

    /**
     * The message under the field (validity.md VR7.2: the message place
     * {@code <field>.invalid} is always there, but the web page drops its
     * node while it is empty), "" when there is none.
     */
    public String message() {
        // An empty message place has no semantics node on the web
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        FlutterUi.nextFrames(page);
        Locator place = page.getByTestId(id + ".invalid");
        return place.count() == 0 ? "" : FlutterUi.text(place.first());
    }

    /**
     * Clicks into this field's text input, so the focus leaves the field
     * that had it, and waits for the check call that leaving a changed
     * field starts (validity.md VR7.1).
     */
    public void focusAndWaitForCheck() {
        FlutterUi.waitForGraphQl(page, "CheckDataForm", () -> FlutterUi.focusInput(page, root));
    }

    /** Whether the field is shown locked (not editable); {@link #value} reads its text then. */
    public boolean isLocked() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        return root.locator("[flt-semantics-identifier$='.locked']").count() > 0;
    }

    /** Replaces the text of a text field. */
    public void fill(String text) {
        if (!hasInput()) throw new AssertionError("field has no text input: " + root);
        FlutterUi.focusInput(page, root);
        FlutterUi.replaceText(page, text);
    }

    /**
     * Picks the option with this exact text in a select field. A plain
     * select is opened and the option clicked; a select that still loads
     * shows only its label and ignores clicks, so the click waits until it
     * shows a value line too ("(none)" or the current choice). A searchable
     * select (more than 50 candidates, filteredEntitySelect.md F9) gets the
     * option text up to its first " (" typed as search term, e.g. "F-Mount"
     * for "F-Mount (Nikon)"; see {@link #choose(String, String)}.
     */
    public void choose(String optionText) {
        int bracket = optionText.indexOf(" (");
        choose(optionText, bracket > 0 ? optionText.substring(0, bracket) : optionText);
    }

    /**
     * Picks the option with this exact text; in a searchable select the
     * {@code searchTerm} is typed first (it must match the renderer's search
     * fields), in a plain select it is not used.
     */
    public void choose(String optionText, String searchTerm) {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        // A RADIO_GROUP: click the radio button with this text
        Locator radios = radios();
        if (radios.count() > 0) {
            for (int i = 0; i < radios.count(); i++) {
                if (optionText.equals(FlutterUi.text(radios.nth(i)))) {
                    clickRadio(radios.nth(i));
                    return;
                }
            }
            throw new AssertionError(id + ": no radio button '" + optionText + "' among " + radioTexts());
        }
        Locator search = page.getByTestId(id + ".search");
        page.waitForCondition(() -> search.count() > 0 || valueLines() >= 2);
        if (search.count() > 0) {
            chooseBySearch(search, optionText, searchTerm);
            return;
        }
        FlutterUi.click(root);
        Locator option = page.getByRole(com.microsoft.playwright.options.AriaRole.MENUITEM,
                        new Page.GetByRoleOptions().setName(optionText).setExact(true))
                .or(page.getByText(optionText, new Page.GetByTextOptions().setExact(true)))
                .last();
        option.waitFor();
        FlutterUi.click(option);
        menuClosed();
    }

    /**
     * Waits until the plain select's list is gone and its closing animation
     * is over: while it runs the form ignores a scroll, so the next click on
     * a field below the window would land at a position the form never
     * scrolled to (seen in a walk-through of a long form).
     */
    private void menuClosed() {
        Locator items = page.getByRole(com.microsoft.playwright.options.AriaRole.MENUITEM);
        page.waitForCondition(() -> items.count() == 0);
        page.waitForTimeout(350);
    }

    /**
     * Clicks a radio button until it is checked (at most three times). A
     * forced click lands at the button's position at that moment; when the
     * form's layout is still settling (a select above it just reloaded) it
     * can hit a neighbour (seen in a walk-through of a row form).
     */
    private void clickRadio(Locator radio) {
        for (int attempt = 1; ; attempt++) {
            FlutterUi.click(radio);
            try {
                page.waitForCondition(() -> "true".equals(radio.getAttribute("aria-checked")),
                        new Page.WaitForConditionOptions().setTimeout(attempt < 3 ? 2000 : 15000));
                return;
            } catch (com.microsoft.playwright.TimeoutError e) {
                if (attempt >= 3) throw e;
            }
        }
    }

    /**
     * Picks the first option of a choice field and returns its text, for
     * tests that need any valid value (the walk-through, testing.md T10).
     * Plain select and entity select: the first entry after "(none)". A
     * searchable select: the first candidate of the list that opens on
     * focus (empty search term), taken with Enter. A RADIO_GROUP: its first
     * radio button.
     */
    public String chooseFirst() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        Locator radios = radios();
        if (radios.count() > 0) {
            Locator first = radios.first();
            String text = FlutterUi.text(first);
            clickRadio(first);
            return text;
        }
        Locator search = page.getByTestId(id + ".search");
        page.waitForCondition(() -> search.count() > 0 || valueLines() >= 2);
        if (search.count() > 0) {
            return chooseFirstBySearch(search);
        }
        FlutterUi.click(root);
        Locator items = page.getByRole(com.microsoft.playwright.options.AriaRole.MENUITEM);
        page.waitForCondition(() -> items.count() >= 2);
        if (!"(none)".equals(FlutterUi.text(items.first()))) {
            throw new AssertionError(id + ": the option list does not start with (none): " + items.allTextContents());
        }
        Locator first = items.nth(1);
        String text = FlutterUi.text(first);
        FlutterUi.click(first);
        menuClosed();
        return text;
    }

    private String chooseFirstBySearch(Locator search) {
        // Focus opens the list and searches with the empty term at once
        FlutterUi.waitForGraphQlContaining(page, "Candidates", () -> FlutterUi.focusInput(page, search));
        Locator options = page.getByTestId(id + ".option");
        page.waitForCondition(() -> options.count() > 0);
        String text = options.first().textContent().strip();
        page.keyboard().press("Enter"); // the first candidate is highlighted
        Locator input = search.locator("input").first();
        page.waitForCondition(() -> text.equals(input.inputValue()));
        page.waitForCondition(() -> page.getByTestId(id + ".option").count() == 0);
        page.waitForTimeout(200); // see chooseBySearch: the list closes 150 ms after the focus leaves
        return text;
    }

    // ── YEAR_PICKER (dataForms.md; test IDs <field>.up/.down/.pick, grid
    // <field>.years with .prev, .next, .decade and .year.<yyyy>) ──────────

    /**
     * Clicks ▲ ({@code clicks > 0}) or ▼ of a year picker that many times,
     * one right after the other with the mouse at the arrow's place (a
     * locator click takes 100 ms and more, too close to the 300 ms after
     * which the picker reports its value for the check).
     */
    public void stepYear(int clicks) {
        Locator arrow = page.getByTestId(id + (clicks > 0 ? ".up" : ".down"));
        arrow.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        FlutterUi.showClick(page, arrow);
        var box = arrow.boundingBox();
        double x = box.x + box.width / 2, y = box.y + box.height / 2;
        for (int i = 0; i < Math.abs(clicks); i++) page.mouse().click(x, y);
        FlutterUi.watchPause(page);
    }

    /** Opens the grid of years of a year picker (📅) and returns its decade header, e.g. "2010 – 2019". */
    public String openYearGrid() {
        if (page.getByTestId(id + ".years").count() == 0) {
            FlutterUi.click(page.getByTestId(id + ".pick"));
            page.getByTestId(id + ".years").waitFor(
                    new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        }
        return yearGridDecade();
    }

    /** The decade header of the open year grid, e.g. "2010 – 2019". */
    public String yearGridDecade() {
        return FlutterUi.text(page.getByTestId(id + ".decade").first());
    }

    /** Whether the grid of years of a year picker is open. */
    public boolean isYearGridOpen() {
        FlutterUi.nextFrames(page);
        return page.getByTestId(id + ".years").count() > 0;
    }

    /** In the open year grid: ◀ ({@code decades < 0}) or ▶, that many decades. */
    public String moveYearGrid(int decades) {
        Locator button = page.getByTestId(id + (decades < 0 ? ".prev" : ".next"));
        for (int i = 0; i < Math.abs(decades); i++) {
            String before = yearGridDecade();
            FlutterUi.click(button);
            page.waitForCondition(() -> !before.equals(yearGridDecade()));
        }
        return yearGridDecade();
    }

    /**
     * Picks a year in a year picker's grid: opens the grid, moves to the
     * year's decade and clicks the year (the grid closes).
     */
    public void pickYear(int year) {
        openYearGrid();
        int shown = Integer.parseInt(yearGridDecade().substring(0, 4));
        int target = year - Math.floorMod(year, 10);
        if (target != shown) moveYearGrid((target - shown) / 10);
        FlutterUi.click(page.getByTestId(id + ".year." + year));
        page.waitForCondition(() -> page.getByTestId(id + ".years").count() == 0);
    }

    /** The radio buttons of a RADIO_GROUP (none for other fields). */
    private Locator radios() {
        return root.getByRole(com.microsoft.playwright.options.AriaRole.RADIO);
    }

    /** The texts of the radio buttons of a RADIO_GROUP, in order. */
    public List<String> radioTexts() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        Locator radios = radios();
        List<String> out = new java.util.ArrayList<>();
        for (int i = 0; i < radios.count(); i++) out.add(FlutterUi.text(radios.nth(i)));
        return out;
    }

    /**
     * The entries of a plain select's list, in order, without "(none)": the
     * list is opened and closed again with Escape.
     */
    public List<String> optionTexts() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        page.waitForCondition(() -> valueLines() >= 2);
        FlutterUi.click(root);
        Locator items = page.getByRole(com.microsoft.playwright.options.AriaRole.MENUITEM);
        page.waitForCondition(() -> items.count() >= 1);
        List<String> out = new java.util.ArrayList<>();
        for (int i = 0; i < items.count(); i++) out.add(FlutterUi.text(items.nth(i)));
        page.keyboard().press("Escape");
        page.waitForCondition(() -> items.count() == 0);
        return out.stream().filter(t -> !"(none)".equals(t)).toList();
    }

    /** Whether this select is a searchable one (filteredEntitySelect.md F9). */
    public boolean isSearchable() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        Locator search = page.getByTestId(id + ".search");
        page.waitForCondition(() -> search.count() > 0 || valueLines() >= 2);
        return search.count() > 0;
    }

    private long valueLines() {
        String t = root.textContent();
        return t == null ? 0 : t.strip().lines().map(String::strip).filter(l -> !l.isEmpty()).count();
    }

    private void chooseBySearch(Locator search, String optionText, String searchTerm) {
        FlutterUi.focusInput(page, search);
        // Wait for the answer to the typed term: until then the list may
        // still show the candidates of the empty term, and a click could land
        // on a row that is replaced a moment later
        String term = "\"term\":\"" + searchTerm.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        FlutterUi.waitForGraphQlContaining(page, term, () -> FlutterUi.replaceText(page, searchTerm));
        page.waitForTimeout(100); // Flutter renders the new list
        // Choose with the keyboard (arrow keys, Enter) like a keyboard user.
        // A click on the option's semantics node gives the browser focus back
        // to the text field, which then opens its list again (web only;
        // EntityRefFilterInput widget tests stay closed).
        Locator options = page.getByTestId(id + ".option");
        int[] index = {-1};
        page.waitForCondition(() -> {
            List<String> texts = options.allTextContents();
            for (int k = 0; k < texts.size(); k++) {
                if (optionText.equals(texts.get(k).strip())) { index[0] = k; return true; }
            }
            return false;
        });
        for (int k = 0; k < index[0]; k++) page.keyboard().press("ArrowDown");
        page.keyboard().press("Enter");
        Locator input = search.locator("input").first();
        page.waitForCondition(() -> optionText.equals(input.inputValue()));
        // The field closes its list 150 ms after it loses the focus
        // (EntityRefFilterInput); a click before that may land in the list
        page.waitForCondition(() -> page.getByTestId(id + ".option").count() == 0);
        page.waitForTimeout(200);
    }
}
