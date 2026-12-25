package cyrodracs.testkit;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.WaitForSelectorState;

/** A form field, found by its test ID {@code field.<form>.<element>}. */
public final class Field {
    private final Page page;
    private final Locator root;
    private final String id;
    /** The code of the field's form (its test ID {@code form.<code>}). */
    private final String form;

    Field(Page page, Locator root, String id, String form) {
        this.page = page;
        this.root = root;
        this.id = id;
        this.form = form;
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
            // Flutter fills the input's value in the frames after the focus
            // (its focus change, then the text connection); an empty value
            // is read once more after further frames
            FlutterUi.nextFrames(page);
            String v = input().inputValue();
            if (v.isEmpty()) {
                FlutterUi.nextFrames(page);
                v = input().inputValue();
            }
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
     * that had it, and waits for the check that leaving a changed field
     * starts (validity.md VR7.1), by the form's "checking" marker
     * (widgetLibrary.md WG10.5).
     */
    public void focusAndWaitForCheck() {
        if (form == null) {
            FlutterUi.waitForGraphQl(page, "CheckDataForm", () -> FlutterUi.focusInput(page, root));
            return;
        }
        FlutterUi.waitForChecks(page, form, false, () -> FlutterUi.focusInput(page, root));
    }

    /** Whether the field is shown locked (not editable); {@link #value} reads its text then. */
    public boolean isLocked() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        return root.locator("[flt-semantics-identifier$='.locked']").count() > 0;
    }

    /** Replaces the text of a text field. */
    public void fill(String text) {
        if (!hasInput()) throw new AssertionError("field has no text input: " + root);
        focusOwnInput();
        FlutterUi.replaceText(page, text);
    }

    /**
     * Clicks into this field's text input and checks by effect that the focus arrived there (TK6a): no
     * menu opened, the focus is in a text input, and that input is not another field's. Under load a
     * click right after a select's menu closed can land on a neighbouring field (BCP7: the click into a
     * year field opened the select above it), and typing would then go nowhere. On a miss an opened
     * menu is closed (Escape and its closing animation), the field is wheeled into the window and the
     * click is repeated, at most {@link #FOCUS_ATTEMPTS} times; then the test stops with where the
     * focus went instead of a later timeout.
     */
    private void focusOwnInput() {
        String miss = null;
        for (int attempt = 1; attempt <= FOCUS_ATTEMPTS; attempt++) {
            FlutterUi.focusInput(page, attempt == 1 || form == null ? root : shown());
            miss = focusMiss();
            if (miss == null) return;
            closeStrayMenu();
        }
        throw new AssertionError("field " + id + ": the click did not reach its text input in "
                + FOCUS_ATTEMPTS + " tries; " + miss);
    }

    static final int FOCUS_ATTEMPTS = 3;

    /**
     * Why the focus is not in this field's input, or null when it is (or in Flutter's own editing
     * element). Looks the field up by its ID in the page and never waits for it: an opened menu hides
     * the form, and a wait for the field would only time out (BCP7 run 4).
     */
    private String focusMiss() {
        Object miss = page.evaluate("id => { const items = [...document.querySelectorAll(\"[role='menuitem']\")];"
                + " if (items.length) return 'a menu opened (' + items.slice(0, 4)"
                + ".map(e => (e.textContent || e.getAttribute('aria-label') || '').trim()).join(' | ') + ')';"
                + " const a = document.activeElement;"
                + " if (!a || (a.tagName !== 'INPUT' && a.tagName !== 'TEXTAREA'))"
                + " return 'the focus is on ' + (a ? a.tagName.toLowerCase() : 'nothing');"
                + " const r = document.querySelector('[flt-semantics-identifier=\"' + id + '\"]');"
                + " if (r && r.contains(a)) return null;"
                + " const f = a.closest('[flt-semantics-identifier^=\"field.\"]');"
                + " return f ? 'the focus went to ' + f.getAttribute('flt-semantics-identifier') : null; }",
                id);
        return miss == null ? null : miss.toString();
    }

    /** After a missed click: closes a menu it opened, else waits for the frames of the focus change. */
    private void closeStrayMenu() {
        if (page.getByRole(com.microsoft.playwright.options.AriaRole.MENUITEM).count() > 0) {
            page.keyboard().press("Escape");
            menuClosed();
        } else {
            FlutterUi.nextFrames(page);
        }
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
        page.waitForTimeout(MENU_CLOSE_MS);
        FlutterUi.nextFrames(page);
    }

    /**
     * How long the list of a plain select (Flutter's DropdownButton) takes
     * to close: its route's transition {@code _kDropdownMenuDuration}, 300
     * ms. The menu items leave the semantics tree at its start; the end is
     * not visible in the page, so it is waited for (a Flutter timing rule,
     * kept as a pause), then for the frames that draw the closed list.
     */
    static final int MENU_CLOSE_MS = 300;

    /**
     * After a searchable select loses the focus, EntityRefFilterInput
     * closes its list and resets its text to the committed choice 150 ms
     * later ({@code _onFocusChange}). The list is already gone after a
     * choice (Enter); the reset is waited for (a timer of the app, kept as a
     * pause), then for the frames that draw it.
     */
    static final int SEARCH_LIST_CLOSE_MS = 150;

    /**
     * Waits until the open menu of a plain select shows at least
     * {@code atLeast} items and every item has its label: Flutter can put
     * the items into the page a frame before their texts (an empty option
     * list was read once, BCP4); returns the labels.
     */
    @SuppressWarnings("unchecked")
    private List<String> menuLabels(int atLeast) {
        List<String>[] labels = new List[1];
        page.waitForCondition(() -> {
            List<String> l = (List<String>) page.evaluate("() => Array.from(document.querySelectorAll("
                    + "'flt-semantics[role=\"menuitem\"]')).map(e => {"
                    + " const t = (e.textContent || '').trim() || (e.getAttribute('aria-label') || '').trim();"
                    + " return t.split('\\n')[0].trim(); })");
            labels[0] = l;
            return l.size() >= atLeast && l.stream().noneMatch(String::isEmpty);
        });
        return labels[0];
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
        List<String> labels = menuLabels(2);
        if (!"(none)".equals(labels.get(0))) {
            throw new AssertionError(id + ": the option list does not start with (none): " + labels);
        }
        Locator first = items.nth(1);
        String text = labels.get(1);
        FlutterUi.click(first);
        menuClosed();
        return text;
    }

    private String chooseFirstBySearch(Locator search) {
        // Focus opens the list and searches with the empty term at once
        FlutterUi.waitForGraphQlContaining(page, "Candidates", () -> FlutterUi.focusInput(page, search));
        FlutterUi.nextFrames(page); // the list draws the answer
        Locator options = page.getByTestId(id + ".option");
        // the first candidate with its label (the row can come a frame before its text)
        page.waitForCondition(() -> options.count() > 0 && !options.first().textContent().isBlank());
        String text = options.first().textContent().strip();
        page.keyboard().press("Enter"); // the first candidate is highlighted
        Locator input = search.locator("input").first();
        page.waitForCondition(() -> text.equals(input.inputValue()));
        searchListClosed(input, text);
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

    // ── CHECKBOX, TOGGLE, SLIDER, RATING, the picker dialogs (TK4, from the
    // demo's browser tests; library basic/form_renderer_view.dart). What they
    // show on the web, read from the semantics tree:
    //  - CHECKBOX / TOGGLE: a node with role checkbox / switch and aria-checked;
    //  - SLIDER: an input type=range whose group is labelled "<label>: <value>";
    //    Flutter's slider leaves 24 px at both ends of the input before its
    //    track starts;
    //  - RATING: one button per star without a text (which stars are filled is
    //    not in the semantics tree: check the saved value instead);
    //  - DATE_PICKER, TIME_PICKER, DATE_TIME_PICKER: a read-only text input that
    //    opens a dialog on a tap, and a clear button (✕) while it holds a value.
    //    DATE_PICKER opens the calendar of date_picker_plus (a tap on a day
    //    closes it), DATE_TIME_PICKER Material's date dialog (day, then OK) and
    //    then its time dialog, as TIME_PICKER does. The day buttons are labelled
    //    "15, Saturday, December 15, 1990"; the time dialog is filled in its
    //    text mode. ─────────────────────────────────────────────────────────

    /** The field's node, wheeled into the window first (a click outside it misses). */
    private Locator shown() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        FlutterUi.scrollIntoWindow(root, page.getByTestId(TestIds.form(form)));
        return root;
    }

    private Locator box() {
        Locator box = shown().locator("flt-semantics[role='checkbox'], flt-semantics[role='switch']").first();
        box.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        return box;
    }

    /** Whether a CHECKBOX or TOGGLE is ticked. */
    public boolean isChecked() {
        return "true".equals(box().getAttribute("aria-checked"));
    }

    /** The role of a CHECKBOX's or TOGGLE's box: {@code checkbox} or {@code switch}. */
    public String boxRole() {
        return box().getAttribute("role");
    }

    /** Clicks a CHECKBOX or TOGGLE and waits until it shows the other state; returns the new state. */
    public boolean toggle() {
        Locator box = box();
        String before = box.getAttribute("aria-checked");
        FlutterUi.click(box);
        page.waitForCondition(() -> !before.equals(box.getAttribute("aria-checked")));
        return "true".equals(box.getAttribute("aria-checked"));
    }

    /** Flutter's slider: the track starts and ends this far inside the input (the thumb's overlay). */
    static final double SLIDER_INSET = 24;

    private static final Pattern SLIDER_LABEL = Pattern.compile(":\\s*(-?\\d+)\\s*$");

    /** The value in a slider's label ("workload: 25" gives 25), null when it has none. */
    static Integer sliderValueOf(String label) {
        Matcher m = SLIDER_LABEL.matcher(label == null ? "" : label);
        return m.find() ? Integer.parseInt(m.group(1)) : null;
    }

    /** Where on a slider's input of this position and width {@code percent} of its track lies. */
    static double sliderX(double inputX, double inputWidth, int percent) {
        return inputX + SLIDER_INSET + (inputWidth - 2 * SLIDER_INSET) * percent / 100.0;
    }

    /** The value a SLIDER shows in its label ("workload: 25" gives 25). */
    public int sliderValue() {
        Locator group = shown().locator("flt-semantics[role='group']").first();
        group.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        String label = group.getAttribute("aria-label");
        Integer v = sliderValueOf(label);
        if (v == null) throw new AssertionError(id + ": no value in the slider's label '" + label + "'");
        return v;
    }

    /**
     * Clicks a SLIDER's track at {@code percent} of its length (slider 0-100:
     * the value {@code percent}) and waits until its label shows that value;
     * returns the value shown.
     */
    public int slideTo(int percent) {
        Locator input = shown().locator("input[type='range']").first();
        input.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        var box = input.boundingBox();
        page.mouse().click(sliderX(box.x, box.width, percent), box.y + box.height / 2);
        page.waitForCondition(() -> sliderValue() == percent);
        FlutterUi.watchPause(page);
        return sliderValue();
    }

    /** The star buttons of a RATING. */
    public Locator stars() {
        Locator stars = shown().locator("flt-semantics[role='button']");
        stars.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        return stars;
    }

    /** Clicks the {@code n}-th star of a RATING (1-based; the current star again clears it). */
    public void rate(int n) {
        FlutterUi.click(stars().nth(n - 1));
    }

    /**
     * The text a picker field shows: "yyyy-MM-dd", "HH:mm" or "yyyy-MM-dd
     * HH:mm", "" when empty. Read like a text field ({@link #value}): a focus
     * is no tap, so the dialog stays closed.
     */
    public String pickerText() {
        shown();
        return value();
    }

    private Locator dialog() {
        return page.locator("flt-semantics[role='dialog']");
    }

    private Locator dialogButton(String name) {
        return dialog().last().getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName(name).setExact(true));
    }

    /** Taps a picker field: its dialog opens. */
    public void openPicker() {
        Locator input = shown().locator("input").first();
        FlutterUi.click(input);
        dialog().first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        FlutterUi.nextFrames(page);
    }

    /** In an open calendar: taps the day {@code day} of the month it shows. */
    private void tapDay(int day) {
        Locator button = dialog().last().locator("flt-semantics[role='button']")
                .filter(new Locator.FilterOptions().setHasText(Pattern.compile("^\\s*" + day + ", ")));
        button.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        FlutterUi.click(button.first());
    }

    /** Clicks OK in the open dialog. */
    private void ok() {
        Locator ok = dialogButton("OK");
        ok.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        FlutterUi.click(ok);
    }

    /** Waits until no dialog is open. */
    private void dialogClosed() {
        page.waitForCondition(() -> dialog().count() == 0);
        FlutterUi.nextFrames(page);
    }

    /** The hour as a 12-hour dial shows it (0 and 12 as 12). */
    static int twelveHour(int hour) {
        return hour % 12 == 0 ? 12 : hour % 12;
    }

    /**
     * In an open time dialog: switches to its text mode, types hour and
     * minute and, when the dialog has AM/PM (a 12-hour locale), picks the
     * half of the day; then OK. The text mode shows hour and minute as two
     * boxes in a fixed layout that are not in the semantics tree: they are
     * clicked at their place inside the dialog's picker (280 x 216 px).
     */
    private void enterTime(int hour, int minute) {
        Locator textMode = dialogButton("Switch to text input mode");
        textMode.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        FlutterUi.click(textMode);
        dialogButton("Switch to dial picker mode").waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        FlutterUi.nextFrames(page);
        Locator am = dialog().last().getByRole(AriaRole.RADIO,
                new Locator.GetByRoleOptions().setName("AM").setExact(true));
        boolean twelveHours = am.count() > 0;
        int shownHour = twelveHours ? twelveHour(hour) : hour;
        var picker = dialog().last().locator("flt-semantics[role='group']").first().boundingBox();
        typeAt(picker.x + 48, picker.y + 72, String.valueOf(shownHour));
        typeAt(picker.x + 168, picker.y + 72, String.format("%02d", minute));
        if (twelveHours) {
            FlutterUi.click(dialog().last().getByRole(AriaRole.RADIO,
                    new Locator.GetByRoleOptions().setName(hour < 12 ? "AM" : "PM").setExact(true)));
        }
        ok();
    }

    private void typeAt(double x, double y, String text) {
        FlutterUi.focusMoved(page, null, () -> page.mouse().click(x, y));
        FlutterUi.replaceText(page, text);
    }

    /** DATE_PICKER: picks the day {@code day} of the month the calendar opens on (the field's date). */
    public void pickDay(int day) {
        openPicker();
        tapDay(day);
        dialogClosed();
    }

    /** TIME_PICKER: sets the time through its dialog. */
    public void pickTime(int hour, int minute) {
        openPicker();
        enterTime(hour, minute);
        dialogClosed();
    }

    /** DATE_TIME_PICKER: the day of the month the calendar opens on (OK), then the time. */
    public void pickDayAndTime(int day, int hour, int minute) {
        openPicker();
        tapDay(day);
        ok();
        // the time dialog follows the date dialog
        dialogButton("Switch to text input mode").waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        enterTime(hour, minute);
        dialogClosed();
    }

    /** Clicks a picker's clear button (✕, shown while the field holds a value) and waits until it is empty. */
    public void clearPicker() {
        Locator clear = shown().locator("flt-semantics[role='button']").first();
        clear.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        FlutterUi.click(clear);
        page.waitForCondition(() -> pickerText().isEmpty());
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
        List<String> out = menuLabels(1);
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
        FlutterUi.nextFrames(page); // Flutter draws the new list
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
        searchListClosed(input, optionText);
    }

    /**
     * After a choice in a searchable select: waits until its list is gone,
     * then past the reset 150 ms after the focus left
     * ({@link #SEARCH_LIST_CLOSE_MS}), until its frames are drawn and the
     * field still shows the choice (a click before that may land in the
     * list, and the reset could still change the text).
     */
    private void searchListClosed(Locator input, String choice) {
        page.waitForCondition(() -> page.getByTestId(id + ".option").count() == 0);
        page.waitForTimeout(SEARCH_LIST_CLOSE_MS);
        FlutterUi.nextFrames(page);
        page.waitForCondition(() -> choice.equals(input.inputValue()));
    }
}
