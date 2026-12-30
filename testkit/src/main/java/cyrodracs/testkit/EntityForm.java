package cyrodracs.testkit;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;

import java.util.List;

/** An open DataForm editor. */
public final class EntityForm {
    private final Page page;
    private final String form;

    private EntityForm(Page page, String form) {
        this.page = page;
        this.form = form;
    }

    /** The form that is currently open (waits until it is in the page). */
    public static EntityForm current(Page page, String form) {
        page.getByTestId(TestIds.form(form))
                .waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        return new EntityForm(page, form);
    }

    /**
     * Waits until a form other than {@code previous} (null: any form) is
     * open and returns its code, read from its test ID {@code form.<code>}.
     * Only the top form of a stack is in the page; {@code previous} is the
     * form that was on top before the click, which can stay a moment.
     */
    public static String waitForForm(Page page, String previous) {
        String[] code = new String[1];
        page.waitForCondition(() -> {
            List<String> forms = FlutterUi.idsMatching(page, "form.", "").stream()
                    .filter(f -> !f.contains(".")).toList();
            if (forms.isEmpty()) return false;
            code[0] = forms.get(forms.size() - 1);
            return !code[0].equals(previous);
        });
        return code[0];
    }

    public String code() { return form; }

    public Field field(String element) {
        reveal(page, form, TestIds.field(form, element));
        return new Field(page, page.getByTestId(TestIds.field(form, element)), TestIds.field(form, element), form);
    }

    /** A GRID element of this form. */
    public FormGrid grid(String element) {
        reveal(page, form, TestIds.field(form, element));
        return new FormGrid(page, form + "." + element);
    }

    /**
     * Child {@code n} (from 0) of the FormRef {@code ref} (renderables.md
     * RN15.16 "3-10 built", phase 3-10): opens the tab that holds the FormRef
     * (as {@link #reveal}) and returns the child's fields as a form scoped
     * {@code <form>.<ref>.<n>} (its fields are
     * {@code field.<form>.<ref>.<n>.<element>}). Save stays on this form.
     */
    public EntityForm embedded(String ref, int n) {
        reveal(page, form, TestIds.field(form, ref));
        page.getByTestId(TestIds.formRefChild(form, ref, n))
                .waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        return new EntityForm(page, TestIds.formRefScope(form, ref, n));
    }

    /** Clicks "+ Add" of the FormRef {@code ref} (phase 3-10); returns this form. */
    public EntityForm addEmbedded(String ref) {
        reveal(page, form, TestIds.field(form, ref));
        FlutterUi.click(page.getByTestId(TestIds.formRefAdd(form, ref)));
        FlutterUi.nextFrames(page);
        return this;
    }

    /**
     * Opens the tab that holds the element with test id {@code id} when the
     * form has tabs and the element is not on the page (renderables.md
     * RN15.16 "3-9 built": the fields of tabs that are not open are not on
     * the page): clicks the form's tabs one after the other until it shows.
     * Returns whether it is on the page now; a form without tabs, or an
     * element no tab shows (hidden by its rule, not drawn yet), is left as it
     * is.
     */
    public static boolean reveal(Page page, String form, String id) {
        if (page.getByTestId(id).count() > 0) return true;
        // a wizard (phase 3-11): the steps already visited can be opened from the step bar; a later step
        // is reached only with Next (next())
        String stepPrefix = TestIds.formStep(form, "");
        for (String step : FlutterUi.idsMatching(page, stepPrefix, "")) {
            if (step.isEmpty() || step.contains(".")) continue; // .error, .done, .content, .edit
            FlutterUi.click(page.getByTestId(stepPrefix + step));
            FlutterUi.nextFrames(page);
            if (page.getByTestId(id).count() > 0) return true;
        }
        String prefix = TestIds.formTab(form, "");
        for (String tab : FlutterUi.idsMatching(page, prefix, "")) {
            if (tab.isEmpty() || tab.contains(".")) continue; // .error, .content
            FlutterUi.click(page.getByTestId(prefix + tab));
            FlutterUi.nextFrames(page);
            if (page.getByTestId(id).count() > 0) return true;
        }
        return false;
    }

    /** Chooses an option of a select field; returns this form (for chaining). */
    public EntityForm pick(String element, String optionText) {
        field(element).choose(optionText);
        return this;
    }

    /**
     * Clicks the save button and waits until the form has checked and
     * saved, by its "checking" marker (widgetLibrary.md WG10.5: Save's
     * check and save are one check of the marker; the form closes after a
     * save); returns the body of the save's response (it holds the
     * record's id). Fails when no save was sent (a message blocked it).
     */
    public String save() {
        return saveWith(saveButton());
    }

    /**
     * Clicks the wizard's Finish (renderables.md RN15.16 "3-11 built", phase
     * 3-11) and waits as {@link #save()} does; returns the save's answer.
     * Fails when no save was sent (Finish was refused: see
     * {@link #finishBlocked()}).
     */
    public String finish() {
        Locator finish = page.getByTestId(TestIds.wizardFinish(form));
        finish.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        return saveWith(finish);
    }

    /** Clicks Finish when a field or the server is expected to refuse it; fails if a save was sent (phase 3-11). */
    public void finishBlocked() {
        blockedWith(page.getByTestId(TestIds.wizardFinish(form)));
    }

    /**
     * Clicks the wizard's Next (phase 3-11) and waits for its check by the
     * form's "checking" marker (a refused Next stays on the step and shows the
     * messages); returns this form.
     */
    public EntityForm next() {
        Locator next = page.getByTestId(TestIds.wizardNext(form));
        next.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        FlutterUi.waitForChecks(page, form, true, () -> FlutterUi.click(next));
        FlutterUi.nextFrames(page);
        return this;
    }

    /** Clicks the wizard's Back (phase 3-11); returns this form. */
    public EntityForm previous() {
        FlutterUi.click(page.getByTestId(TestIds.wizardBack(form)));
        FlutterUi.nextFrames(page);
        return this;
    }

    /** Opens step {@code step} by its entry in the step bar (a step already visited; phase 3-11); returns this form. */
    public EntityForm step(String step) {
        FlutterUi.click(page.getByTestId(TestIds.formStep(form, step)));
        FlutterUi.nextFrames(page);
        return this;
    }

    /** Is step {@code step} the current one (its page is on the page; phase 3-11)? */
    public boolean onStep(String step) {
        return page.getByTestId(TestIds.formStepContent(form, step)).count() > 0;
    }

    private String saveWith(Locator save) {
        List<com.microsoft.playwright.Response> saves = new java.util.ArrayList<>();
        java.util.function.Consumer<com.microsoft.playwright.Response> watch = r -> {
            if (isSave(r.request())) saves.add(r);
        };
        page.onResponse(watch);
        try {
            FlutterUi.waitForChecks(page, form, true, () -> FlutterUi.click(save));
            if (saves.isEmpty()) {
                try {
                    // the answer reached the app, its event may still be on its way here
                    page.waitForCondition(() -> !saves.isEmpty(), new Page.WaitForConditionOptions().setTimeout(5000));
                } catch (com.microsoft.playwright.TimeoutError none) {
                    throw new AssertionError(form + ": Save sent no save; under the button: '" + result() + "'");
                }
            }
            return saves.get(saves.size() - 1).text();
        } finally {
            page.offResponse(watch);
        }
    }

    private static boolean isSave(com.microsoft.playwright.Request r) {
        String body = r.postData();
        return r.url().endsWith("/graphql") && body != null && body.contains("SaveFormData");
    }

    /**
     * Clicks the save button when the check is expected to block it
     * (validity.md VR7.3): waits for Save's check by the form's "checking"
     * marker (widgetLibrary.md WG10.5; a save would be part of the same
     * check) and fails if a save request was sent.
     */
    public void saveBlocked() {
        blockedWith(saveButton());
    }

    private void blockedWith(Locator save) {
        java.util.List<String> saves = new java.util.ArrayList<>();
        java.util.function.Consumer<com.microsoft.playwright.Request> watch = r -> {
            if (isSave(r)) saves.add(r.postData());
        };
        page.onRequest(watch);
        try {
            FlutterUi.waitForChecks(page, form, true, () -> FlutterUi.click(save));
            if (!saves.isEmpty()) throw new AssertionError(form + ": saved although the check gave a message: " + saves);
        } finally {
            page.offRequest(watch);
        }
    }

    /** The text under the save button (a save error, or why Save was refused), "" when none. */
    public String result() {
        Locator r = page.getByTestId(TestIds.form(form) + ".result");
        if (r.count() == 0) return "";
        // Selectable text: its text is in the aria-label on the web
        String t = r.first().textContent();
        if (t == null || t.isBlank()) t = r.first().getAttribute("aria-label");
        Locator labelled = r.first().locator("[aria-label]");
        if ((t == null || t.isBlank()) && labelled.count() > 0) t = labelled.first().getAttribute("aria-label");
        return t == null ? "" : t.strip();
    }

    /** Goes back to the list and discards the unsaved changes (confirm dialog). */
    public void discard() {
        back(0);
        FlutterUi.click(page.getByTestId(TestIds.DIALOG_CONFIRM));
    }

    /**
     * Saves a child form whose parent has no id yet: nothing reaches the
     * backend, the row is kept as pending in the parent's GRID, and the
     * parent form comes back.
     */
    public EntityForm keepAsPending(String parentForm) {
        FlutterUi.click(page.getByTestId(TestIds.formSave(form)));
        page.getByTestId(TestIds.form(form))
                .waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.DETACHED));
        return current(page, parentForm);
    }

    /**
     * The save button, wheeled into the window first: on a long form the
     * button at its end lies below the window, and a forced click there
     * misses. The wheel turns beside the form, not over it (a table in the
     * form takes the wheel for itself), until the button is inside the
     * window or stops moving (the form's end; the form builds what comes
     * near the window, so one big turn is not enough). Wheeling over the
     * form's middle up to 60 px above the window's edge, which the last
     * button of a long form never reaches, took about 15 s (TK5).
     */
    private Locator saveButton() {
        Locator save = page.getByTestId(TestIds.formSave(form));
        save.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        var at = page.getByTestId(TestIds.form(form)).boundingBox();
        var size = page.viewportSize();
        if (at == null || size == null) return save;
        page.mouse().move(Math.min(at.x + at.width + 40, size.width - 30), size.height / 2.0);
        double last = Double.NaN;
        for (int i = 0; i < 30; i++) {
            var box = save.boundingBox();
            if (box == null || box.y + box.height <= size.height) break;
            if (box.y == last) {
                // stopped moving: the form's end, unless the last turn is
                // not drawn yet (a busy machine); one more look after frames
                FlutterUi.nextFrames(page);
                box = save.boundingBox();
                if (box == null || box.y == last) break;
                if (box.y + box.height <= size.height) break;
            }
            last = box.y;
            FlutterUi.wheel(page, 800);
        }
        return save;
    }

    /**
     * Goes back along the editor path (0 = the list) and waits until this
     * form has left the page (the screen before it is back) or the
     * "Unsaved changes" dialog asks, then for the frames that draw it
     * (BF1c: the next action must not land on a screen still being built).
     */
    public void back(int depth) {
        Locator self = page.getByTestId(TestIds.form(form));
        Locator dialog = page.getByTestId(TestIds.DIALOG_CONFIRM);
        FlutterUi.click(page.getByTestId(TestIds.path(depth)));
        page.waitForCondition(() -> self.count() == 0 || dialog.count() > 0);
        FlutterUi.nextFrames(page);
    }
}
