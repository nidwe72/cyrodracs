package cyrodracs.testkit;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import cyrodracs.testkit.ScreenConfig.Element;
import cyrodracs.testkit.ScreenConfig.Form;
import cyrodracs.testkit.ScreenConfig.Grid;
import cyrodracs.testkit.ScreenConfig.View;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The generic walk-through (testing.md T10): visits every list, form and
 * form table of an application as a person checking it by hand would,
 * using only the configuration to know what is there. Each method is one
 * test step; problems that are known gaps of the application end the step
 * as skipped ({@link KnownGaps}), others fail it.
 */
public final class WalkThrough {
    private static final Locator.WaitForOptions ATTACHED =
            new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED);

    private final Page page;
    private final ScreenConfig config;
    private final FieldValues values;
    private final KnownGaps gaps;

    public WalkThrough(Page page, ScreenConfig config, FieldValues values, KnownGaps gaps) {
        this.page = page;
        this.config = config;
        this.values = values;
        this.gaps = gaps;
    }

    /**
     * Opens the list, checks its grid, total and "+" (shown exactly when
     * the view allows adding), then opens its first record: the view's form
     * opens with a field for every element, and no field bound to an
     * attribute of the form's own entity is locked.
     */
    public void openListAndFirstRecord(View view) {
        KnownGaps.Outcome outcome = gaps.outcome();
        EntityList list = EntityList.open(page, view.code());
        int total = list.total();
        assertEquals(totalFromBackend(view), total, view.code() + ": total");
        boolean addable = view.allowAdd() && view.addForm() != null;
        assertEquals(addable, list.hasAdd(), view.code() + ": '+' shown");
        if (view.dataFormRef() == null || total == 0) {
            outcome.finish();
            return;
        }
        String firstColumn = view.columns().get(0).key();
        List<String> rows = list.rowIds(firstColumn);
        assertFalse(rows.isEmpty(), view.code() + ": no rows rendered although total is " + total);
        String opened = openRow(view.code(), rows.get(0));
        outcome.require("editForm:" + view.code(), view.dataFormRef().equals(opened),
                "the edit icon opens form " + opened + ", expected " + view.dataFormRef());
        Form form = form(opened);
        checkFields(outcome, form, Set.of());
        EntityForm.current(page, opened).back(0);
        outcome.finish();
    }

    /**
     * Creates a record with "+", filling only the mandatory fields (and the
     * hinted ones and the enum choice fields), saves it, finds it in the list, reopens it and checks
     * the entered values, then deletes it. The total is the same as before.
     * A view whose "+" opens a wizard form (its {@code addFormRef}, phase
     * 3-11) is filled step by step with Next and saved with Finish; the form
     * the app opens after Finish is closed, and the record reopens in the
     * view's own form, where the values are found by their bindings.
     */
    public void createReopenDelete(View view) {
        KnownGaps.Outcome outcome = gaps.outcome();
        EntityList list = EntityList.open(page, view.code());
        int before = list.total();
        String opened = evaluated(list::clickAdd);
        outcome.require("addForm:" + view.code(), view.addForm().equals(opened),
                "'+' opens form " + opened + ", expected " + view.addForm());
        Form form = form(opened);
        EntityForm editor = EntityForm.current(page, opened);
        Map<String, String> entered;
        int id;
        if (form.isWizard()) {
            entered = new LinkedHashMap<>();
            for (int i = 0; i < form.steps().size(); i++) {
                Set<String> step = new HashSet<>(form.steps().get(i).elements());
                Set<String> others = new HashSet<>();
                for (Element e : form.elements()) if (!step.contains(e.code())) others.add(e.code());
                entered.putAll(fill(editor, form, others));
                if (i < form.steps().size() - 1) editor.next();
            }
            id = savedId(outcome, "save:" + view.code(), editor.finish());
            if (form.afterFinish() != null) EntityForm.current(page, form.afterFinish()).back(0);
        } else {
            entered = fill(editor, form, Set.of());
            id = savedId(outcome, "save:" + view.code(), editor.save());
        }

        list = EntityList.current(page, view.code());
        page.waitForCondition(() -> totalFromBackend(view) == before + 1);
        assertEquals(before + 1, EntityList.current(page, view.code()).total(), view.code() + ": total after save");
        find(list, view, form, entered, id);

        String reopened = openRow(view.code(), String.valueOf(id));
        assertEquals(form.isWizard() ? view.dataFormRef() : opened, reopened, view.code() + ": form of the new record");
        EntityForm again = EntityForm.current(page, reopened);
        Form reopenedForm = form(reopened);
        for (Map.Entry<String, String> e : entered.entrySet()) {
            String code = e.getKey();
            if (form.isWizard()) {
                // the same attribute in the view's own form
                String binding = form.element(code).orElseThrow().dataBinding();
                code = reopenedForm.elements().stream().filter(x -> binding != null && binding.equals(x.dataBinding()))
                        .map(Element::code).findFirst().orElse(null);
                if (code == null) continue;
            }
            assertEquals(e.getValue(), again.field(code).value(),
                    view.code() + ": value of " + code + " after reopening record " + id);
        }
        again.back(0);

        list = EntityList.current(page, view.code());
        String body = list.delete(id);
        assertFalse(body.contains("\"errors\""), view.code() + ": delete of " + id + " refused: " + body);
        assertFalse(list.rowIds(view.columns().get(0).key()).contains(String.valueOf(id)),
                view.code() + ": record " + id + " still shown after delete");
        assertEquals(before, totalFromBackend(view), view.code() + ": total after delete");
        outcome.finish();
    }

    /**
     * In the first record of a list that opens the GRID's form: "+" of the
     * GRID opens its row form, which has a field for each column of the
     * GRID; a row with only the mandatory fields is saved, shown in the
     * GRID, and deleted again. The parent's reference field (set by the
     * server) is left alone.
     */
    public void addAndDeleteGridRow(Grid grid) {
        KnownGaps.Outcome outcome = gaps.outcome();
        View view = config.listOpening(grid.form().code()).orElseThrow(
                () -> new AssertionError("no list opens form " + grid.form().code()));
        EntityList list = EntityList.open(page, view.code());
        List<String> parents = list.rowIds(view.columns().get(0).key());
        assertFalse(parents.isEmpty(), view.code() + ": no record to open");
        String parentForm = openRow(view.code(), parents.get(0));
        assertEquals(grid.form().code(), parentForm, view.code() + ": form of the first record");
        FormGrid table = EntityForm.current(page, parentForm).grid(grid.element().code());
        String column = grid.element().columns().get(0).key();
        table.grid().waitFor(ATTACHED);
        Set<String> before = new HashSet<>(table.rowIds(column));

        String opened = evaluated(table::clickAdd);
        outcome.require("addForm:" + grid.scope(), opened.equals(grid.element().dataFormRef()),
                "'+' opens form " + opened + ", expected " + grid.element().dataFormRef());
        Form rowForm = form(opened);
        Set<String> parentFields = parentFields(rowForm, grid.element());
        checkFields(outcome, rowForm, parentFields);
        List<String> missing = new ArrayList<>();
        for (ScreenConfig.Column c : grid.element().columns()) {
            boolean shown = rowForm.elements().stream().anyMatch(e -> e.dataBinding() != null
                    && (c.key().equals(e.dataBinding()) || c.key().startsWith(e.dataBinding() + ".")));
            if (!shown) missing.add(c.key());
        }
        outcome.check("columns:" + grid.scope(), !missing.isEmpty(),
                "the row form " + opened + " has no field for the columns " + missing);

        EntityForm editor = EntityForm.current(page, opened);
        fill(editor, rowForm, parentFields);
        int id = savedId(outcome, "save:" + grid.scope(), editor.save());

        FormGrid after = EntityForm.current(page, parentForm).grid(grid.element().code());
        page.waitForCondition(() -> after.rowIds(column).contains(String.valueOf(id)));
        assertEquals(before.size() + 1, after.rowIds(column).size(), grid.scope() + ": rows after save");
        String body = after.deleteRow(id);
        assertFalse(body.contains("\"errors\""), grid.scope() + ": delete of row " + id + " refused: " + body);
        page.waitForCondition(() -> !after.rowIds(column).contains(String.valueOf(id)));
        assertEquals(before, new HashSet<>(after.rowIds(column)), grid.scope() + ": rows after delete");
        EntityForm.current(page, parentForm).back(0);
        outcome.finish();
    }

    /**
     * A read-only table (gridElement.md G9.8.4), in the first record of a
     * list that opens its form: no "+", and none of the rows it shows has
     * an edit or delete icon. The rows are awaited for a moment; a first
     * record without rows checks "+" only.
     */
    public void readOnlyGridHasNoActions(Grid grid) {
        KnownGaps.Outcome outcome = gaps.outcome();
        View view = config.listOpening(grid.form().code()).orElseThrow(
                () -> new AssertionError("no list opens form " + grid.form().code()));
        EntityList list = EntityList.open(page, view.code());
        List<String> parents = list.rowIds(view.columns().get(0).key());
        assertFalse(parents.isEmpty(), view.code() + ": no record to open");
        String parentForm = openRow(view.code(), parents.get(0));
        assertEquals(grid.form().code(), parentForm, view.code() + ": form of the first record");
        FormGrid table = EntityForm.current(page, parentForm).grid(grid.element().code());
        String column = grid.element().columns().get(0).key();
        table.grid().waitFor(ATTACHED);
        try {
            page.waitForCondition(() -> !table.rowIds(column).isEmpty(),
                    new Page.WaitForConditionOptions().setTimeout(3000));
        } catch (RuntimeException noRows) {
            // a record without rows: only "+" can be checked
        }
        assertFalse(table.hasAdd(), grid.scope() + ": a read-only table shows '+'");
        String prefix = "grid." + grid.scope() + ".row.";
        assertEquals(List.of(), FlutterUi.idsMatching(page, prefix, ".edit"), grid.scope() + ": edit icons");
        assertEquals(List.of(), FlutterUi.idsMatching(page, prefix, ".delete"), grid.scope() + ": delete icons");
        EntityForm.current(page, parentForm).back(0);
        outcome.finish();
    }

    // --- steps ------------------------------------------------------------

    /** Clicks a row's edit icon, waits for the form's data and first evaluation and returns the code of the form that opened. */
    private String openRow(String view, String pk) {
        Locator edit = page.getByTestId(TestIds.rowAction(view, pk, "edit"));
        edit.waitFor(ATTACHED);
        return evaluated(() -> {
            FlutterUi.click(edit);
            return EntityForm.waitForForm(page, null);
        });
    }

    /**
     * Opens a form and waits for its first evaluation (sent by every form
     * once it is built; the form's "checking" marker, widgetLibrary.md
     * WG10.5, shows it until it has answered): until then a field with a
     * visibility rule is shown whatever its rule says. Returns the code of
     * the form that opened.
     */
    private String evaluated(java.util.function.Supplier<String> open) {
        String opened = open.get();
        FlutterUi.waitForFormChecked(page, opened);
        return opened;
    }

    /**
     * Every element without a visibility rule has its field, and so has
     * every element with one that its rule shows once the form's evaluation
     * has answered; no binding is broken, no element type unknown, and no
     * field bound to an own attribute is locked, unless it is locked on
     * purpose: Editable false, an editability rule, or in {@code skip} (the
     * parent reference of a row form).
     */
    private void checkFields(KnownGaps.Outcome outcome, Form form, Set<String> skip) {
        EntityForm editor = EntityForm.current(page, form.code());
        for (Element e : form.elements()) {
            if (e.hasVisibilityRule() || skip.contains(e.code())) continue;
            EntityForm.reveal(page, form.code(), TestIds.field(form.code(), e.code()));
            page.getByTestId(TestIds.field(form.code(), e.code())).waitFor(ATTACHED);
            checkField(outcome, editor, form, e);
        }
        settle();
        for (Element e : form.elements()) {
            if (!e.hasVisibilityRule() || skip.contains(e.code()) || !shown(form, e)) continue;
            checkField(outcome, editor, form, e);
        }
    }

    private void checkField(KnownGaps.Outcome outcome, EntityForm editor, Form form, Element e) {
        String id = TestIds.field(form.code(), e.code());
        assertEquals(0, page.getByTestId(id + ".brokenBinding").count(), id + ": broken data binding");
        assertEquals(0, page.getByTestId(id + ".unknownType").count(), id + ": unknown element type");
        if (e.isGrid() || e.isDisplay() || !e.hasOwnBinding() || !e.editable() || e.hasEditabilityRule()) return;
        outcome.check("locked:" + form.code() + "." + e.code(), editor.field(e.code()).isLocked(),
                "the field is locked although it is bound to the form's own attribute " + e.dataBinding());
    }

    /** Whether the form shows the element's field now (a field its visibility rule hides is not on the page). */
    private boolean shown(Form form, Element e) {
        // on a tab that is not open it is not on the page either (phase 3-9)
        return EntityForm.reveal(page, form.code(), TestIds.field(form.code(), e.code()));
    }

    /**
     * Waits until no form checks (its "checking" marker, widgetLibrary.md
     * WG10.5) and the frames that draw the answers are drawn: after a
     * choice the form's evaluation decides which fields a visibility rule
     * shows.
     */
    private void settle() {
        FlutterUi.waitForNoChecks(page);
    }

    /**
     * Fills the mandatory and hinted fields of an open form, and every
     * choice field bound to an enum (it has options from the server), so
     * enum dropdowns and radio groups are saved and checked after
     * reopening; returns element → value shown. A field with a visibility
     * rule is filled when the form shows it: after each round of filling
     * the form's evaluation is awaited, and the next round fills the fields
     * it has shown, until a round finds nothing new. A filled field that a
     * later choice hid again is not in the result (it is not saved).
     */
    private Map<String, String> fill(EntityForm editor, Form form, Set<String> skip) {
        Map<String, String> entered = new LinkedHashMap<>();
        Set<String> done = new HashSet<>();
        boolean filled = true;
        while (filled) {
            filled = false;
            for (Element e : form.elements()) {
                if (done.contains(e.code())) continue;
                if (e.isGrid() || e.isDisplay() || !e.editable() || skip.contains(e.code())) continue;
                if (!e.mandatory() && !values.hasHint(form.code(), e.code()) && e.options().isEmpty()) continue;
                if (e.hasVisibilityRule() && !shown(form, e)) continue;
                done.add(e.code());
                filled = true;
                String v = values.fill(editor, e);
                if (v != null) entered.put(e.code(), v);
            }
            settle();
        }
        entered.keySet().removeIf(code -> form.element(code).orElseThrow().hasVisibilityRule()
                && !shown(form, form.element(code).orElseThrow()));
        return entered;
    }

    /** The elements of a row form bound to the GRID's parent reference (set by the server, shown locked). */
    private static Set<String> parentFields(Form rowForm, Element grid) {
        Set<String> out = new HashSet<>();
        for (Element e : rowForm.elements()) {
            if (grid.parentReference() != null && grid.parentReference().equals(e.dataBinding())) out.add(e.code());
        }
        return out;
    }

    /** The id of a saved record, from the save mutation's response. */
    private static int savedId(KnownGaps.Outcome outcome, String key, String body) {
        JsonObject json = JsonParser.parseString(body).getAsJsonObject();
        JsonElement data = json.get("data");
        JsonObject result = data == null || data.isJsonNull() ? null
                : data.getAsJsonObject().getAsJsonObject("saveDataFormData");
        boolean ok = result != null && result.get("success").getAsBoolean();
        outcome.require(key, ok, "save refused: " + body);
        return result.getAsJsonObject("data").get("entityId").getAsInt();
    }

    /**
     * Brings the new record onto the screen: by the filter of a column that
     * shows an entered text (not a number), else on the first or last page.
     */
    private void find(EntityList list, View view, Form form, Map<String, String> entered, int id) {
        String pk = String.valueOf(id);
        String firstColumn = view.columns().get(0).key();
        for (Map.Entry<String, String> e : entered.entrySet()) {
            Element el = form.element(e.getKey()).orElseThrow();
            // not a number: its column filter is a range "from .. to", and "from" alone matches
            // every larger value too (in a large list that is thousands of rows)
            boolean text = (el.type().startsWith("INPUT_") && !el.type().equals("INPUT_NUMBER"))
                    || el.type().equals("TEXTAREA");
            if (!text || el.dataBinding() == null) continue;
            if (view.columns().stream().noneMatch(c -> c.key().equals(el.dataBinding()))) continue;
            list.filter(el.dataBinding(), e.getValue());
            assertTrue(list.rowIds(firstColumn).contains(pk),
                    view.code() + ": new record " + id + " not found by the filter " + el.dataBinding() + " = " + e.getValue());
            return;
        }
        // A chosen reference: the list's column of the reference itself, by
        // the candidate of its filter with the option's text; else a column
        // of the referenced record (e.g. model.name for the reference model)
        // by the option's text up to its first " (" (the renderer's
        // additions), shortest key first. A column that is a reference itself
        // filters by candidates, not by text, and is left out there.
        Map<String, String> filterTypes = filterTypes(view);
        for (Map.Entry<String, String> e : entered.entrySet()) {
            Element el = form.element(e.getKey()).orElseThrow();
            if (!el.type().equals("ENTITY_SELECT") || el.dataBinding() == null) continue;
            if ("ENTITY_REF".equals(filterTypes.get(el.dataBinding()))) {
                if (list.chooseFilter(el.dataBinding(), e.getValue())) {
                    if (list.rowIds(firstColumn).contains(pk)) return;
                    list.clearFilters();
                }
            }
            String term = e.getValue().contains(" (") ? e.getValue().substring(0, e.getValue().indexOf(" (")) : e.getValue();
            List<String> keys = view.columns().stream().map(ScreenConfig.Column::key)
                    .filter(k -> k.startsWith(el.dataBinding() + "."))
                    .filter(k -> !"ENTITY_REF".equals(filterTypes.get(k)))
                    .sorted(java.util.Comparator.comparingInt(String::length)).toList();
            for (String key : keys) {
                list.filter(key, term);
                if (list.rowIds(firstColumn).contains(pk)) return;
                list.filter(key, "");
            }
        }
        if (list.rowIds(firstColumn).contains(pk)) return;
        if (list.total() > list.rowIds(firstColumn).size()) list.lastPage();
        page.waitForCondition(() -> list.rowIds(firstColumn).contains(pk));
    }

    private Form form(String code) {
        return config.form(code).orElseThrow(() -> new AssertionError("form not in the configuration: " + code));
    }

    /** The filter type of each column of the list (query columnFilterMetadata), e.g. ENTITY_REF or STRING. */
    private static Map<String, String> filterTypes(View view) {
        Map<String, String> out = new LinkedHashMap<>();
        JsonObject data = GraphQl.query("""
                query ($code: String) { columnFilterMetadata(scope: { viewNodeCode: $code }) { columnKey filterType } }""",
                Map.of("code", view.code()));
        for (JsonElement m : data.getAsJsonArray("columnFilterMetadata")) {
            JsonObject o = m.getAsJsonObject();
            out.put(o.get("columnKey").getAsString(), o.get("filterType").getAsString());
        }
        return out;
    }

    /** The list's total from the backend (expected value, testing.md T6). */
    private static int totalFromBackend(View view) {
        return GraphQl.query("""
                query ($code: String!) { viewData(viewNodeCode: $code, page: 0, size: 1) { totalCount } }""",
                Map.of("code", view.code())).getAsJsonObject("viewData").get("totalCount").getAsInt();
    }
}
