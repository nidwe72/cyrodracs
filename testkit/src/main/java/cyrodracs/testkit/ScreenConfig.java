package cyrodracs.testkit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The screens of the app as its configuration describes them, read through
 * the GraphQL query {@code appConfig}: the view tree (all levels) and the
 * forms with their elements. Used by {@link WalkThrough} to find every
 * list, form and table without naming them (testing.md T10).
 *
 * <p>A form is read from its tree {@code dataForms.tree} (renderables.md
 * RN15.11, phase 3-5; the JSON of RN15.9 with {@code "v": 1}): its Inputs
 * (nodes of kind {@code DataFormElement}, the type is their {@code editor})
 * and Tables (kind {@code Table}, type {@code GRID}) in tree order, each as
 * an {@link Element}. Other nodes (slots, layouts, renderer pieces) are
 * walked through, never an element. The server's flat list
 * {@code dataForms.elements}, which the testkit 0.7.0 read, is gone since
 * framework 0.9.0 (phase RFLAT): an app's browser tests need this testkit
 * (0.8.0 or later) against such a backend.
 */
public final class ScreenConfig {

    /** A column of a list or a GRID element. */
    public record Column(String key) {}

    /**
     * A ViewNode. {@code dataFormRef} may be null (a list without a form);
     * {@code addFormRef} is the form "+" opens when it is not the view's own
     * (phase 3-11, e.g. a wizard), else null.
     */
    public record View(int id, String code, String type, String label, String dataFormRef,
                       boolean allowAdd, List<Column> columns, String addFormRef) {
        public boolean isEntityList() { return "ENTITY_LIST".equals(type); }
        /** The form "+" opens: {@code addFormRef}, else {@code dataFormRef}. */
        public String addForm() { return addFormRef != null ? addFormRef : dataFormRef; }
        @Override public String toString() { return code; }
    }

    /** The display element types (widgetLibrary.md WG8.1, phase WB6). */
    public static final java.util.Set<String> DISPLAY_TYPES = java.util.Set.of("ALERT", "BADGE", "CHIP", "CARD",
            "STATUS_DOT");

    /**
     * An Input or a Table of a form, read from the form's tree: {@code type} is an Input's editor, {@code GRID} for a Table.
     * {@code options}: the values a SELECT or RADIO_GROUP bound to an enum
     * offers (the enum's constants, from the server).
     */
    public record Element(String code, String type, String dataBinding, boolean mandatory,
                          boolean editable, boolean allowAdd, String dataFormRef,
                          String parentReference, boolean hasVisibilityRule,
                          boolean hasEditabilityRule, List<Column> columns, List<String> options) {
        public boolean isGrid() { return "GRID".equals(type); }
        /**
         * A display element (ALERT, BADGE, CHIP, CARD, STATUS_DOT; widgetLibrary.md WG8.1): shows its
         * value, never written, so the walk-through neither fills it nor expects it unlocked.
         */
        public boolean isDisplay() { return DISPLAY_TYPES.contains(type); }
        /** A read-only table: a GRID that is not editable shows no "+", edit or delete (gridElement.md G9.8.4). */
        public boolean readOnly() { return isGrid() && !editable; }
        /** Bound to an attribute of the form's own entity (no dot), so the user is meant to set it. */
        public boolean hasOwnBinding() { return dataBinding != null && !dataBinding.contains("."); }
    }

    /**
     * A DataForm. {@code entity} is null for forms that save nothing.
     * {@code steps}: the Steps of its Wizard in order when the form is a
     * wizard form (its content holds only a Wizard; phase 3-11), else empty;
     * {@code afterFinish} the form the app opens with the new record after
     * Finish (null: back to the list).
     */
    public record Form(String code, String entity, List<Element> elements, List<Step> steps, String afterFinish) {
        public Optional<Element> element(String code) {
            return elements.stream().filter(e -> e.code().equals(code)).findFirst();
        }
        /** A wizard form: one step at a time, Next and Finish (phase 3-11). */
        public boolean isWizard() { return !steps.isEmpty(); }
    }

    /** A Step of a wizard form with the codes of its Inputs and Tables in order (phase 3-11). */
    public record Step(String code, List<String> elements) {}

    /** A GRID element together with its form. */
    public record Grid(Form form, Element element) {
        public String scope() { return form.code() + "." + element.code(); }
        @Override public String toString() { return scope(); }
    }

    private static final String VIEW_FIELDS =
            "id code type label dataFormRef addFormRef allowAdd tableColumns { key }";
    private static final int VIEW_DEPTH = 8;

    private final List<View> views;
    private final Map<String, Form> forms;

    private ScreenConfig(List<View> views, Map<String, Form> forms) {
        this.views = views;
        this.forms = forms;
    }

    /** Reads the configuration from the backend under test. */
    public static ScreenConfig load() {
        String children = VIEW_FIELDS;
        for (int i = 0; i < VIEW_DEPTH; i++) children = VIEW_FIELDS + " children { " + children + " }";
        JsonObject config = GraphQl.query("{ appConfig { viewTree { " + children + " } "
                + "dataForms { code entity tree } } }", Map.of()).getAsJsonObject("appConfig");
        List<View> views = new ArrayList<>();
        collectViews(config.getAsJsonArray("viewTree"), views);
        Map<String, Form> forms = new LinkedHashMap<>();
        for (JsonElement f : config.getAsJsonArray("dataForms")) {
            JsonObject o = f.getAsJsonObject();
            List<Element> elements = new ArrayList<>();
            JsonObject tree = tree(o);
            collectElements(tree, elements);
            JsonObject wizard = wizard(tree);
            List<Step> steps = new ArrayList<>();
            if (wizard != null && wizard.get("children") instanceof JsonArray stepNodes) {
                for (JsonElement s : stepNodes) {
                    if (!s.isJsonObject() || !"Step".equals(str(s.getAsJsonObject(), "kind"))) continue;
                    List<Element> in = new ArrayList<>();
                    collectElements(s.getAsJsonObject(), in);
                    steps.add(new Step(str(s.getAsJsonObject(), "code"), in.stream().map(Element::code).toList()));
                }
            }
            forms.put(str(o, "code"), new Form(str(o, "code"), str(o, "entity"), List.copyOf(elements),
                    List.copyOf(steps), wizard == null ? null : str(wizard, "afterFinish")));
        }
        return new ScreenConfig(List.copyOf(views), forms);
    }

    /** The form's Wizard when it is the only node of the content slot (phase 3-11), else null. */
    private static JsonObject wizard(JsonObject tree) {
        if (!(tree.get("content") instanceof JsonObject content)) return null;
        if (!(content.get("children") instanceof JsonArray children) || children.size() != 1) return null;
        JsonElement only = children.get(0);
        return only.isJsonObject() && "Wizard".equals(str(only.getAsJsonObject(), "kind")) ? only.getAsJsonObject() : null;
    }

    /** The kind of an Input in the form tree (its type code; renderables.md RN15.2). */
    static final String INPUT = "DataFormElement";
    /** The kind of a Table in the form tree. */
    static final String TABLE = "Table";

    /** The form's tree ({@code dataForms.tree}, version 1); fails clearly when the backend sends none. */
    private static JsonObject tree(JsonObject form) {
        JsonElement t = form.get("tree");
        if (t != null && t.isJsonPrimitive()) t = JsonParser.parseString(t.getAsString());
        if (t == null || !t.isJsonObject()) {
            throw new AssertionError("form " + str(form, "code") + ": the backend sends no dataForms.tree"
                    + " (a framework before 0.8.0? this testkit reads the form tree, renderables.md RN15.11)");
        }
        JsonObject tree = t.getAsJsonObject();
        JsonElement v = tree.get("v");
        if (v == null || v.isJsonNull() || v.getAsInt() != 1) {
            throw new AssertionError("form " + str(form, "code") + ": form tree version " + v + ", expected 1");
        }
        return tree;
    }

    /**
     * Walks a node of the form tree depth first in its order (relations in
     * the order the JSON names them, list members in list order) and adds
     * every Input and Table as an {@link Element}. An Input or Table is not
     * walked into (its rules and columns are its own); {@code ids} holds row
     * ids only.
     */
    private static void collectElements(JsonObject node, List<Element> out) {
        String kind = str(node, "kind");
        if (INPUT.equals(kind)) {
            out.add(new Element(str(node, "code"), str(node, "editor"), str(node, "binding"),
                    bool(node, "mandatory"), bool(node, "editable"), true, null, null,
                    present(node, "visibilityRule"), present(node, "editabilityRule"),
                    List.of(), strings(node.getAsJsonArray("options"))));
            return;
        }
        if (TABLE.equals(kind)) {
            JsonElement allowAdd = node.get("allowAdd");
            out.add(new Element(str(node, "code"), "GRID", null, false, bool(node, "editable"),
                    allowAdd == null || allowAdd.isJsonNull() || allowAdd.getAsBoolean(),
                    str(node, "dataFormRef"), str(node, "parentReference"),
                    present(node, "visibilityRule"), false,
                    columns(node.getAsJsonArray("tableColumns")), List.of()));
            return;
        }
        for (Map.Entry<String, JsonElement> e : node.entrySet()) {
            if (e.getKey().equals("ids")) continue;
            JsonElement value = e.getValue();
            if (value.isJsonObject()) {
                collectElements(value.getAsJsonObject(), out);
            } else if (value.isJsonArray()) {
                for (JsonElement member : value.getAsJsonArray()) {
                    if (member.isJsonObject()) collectElements(member.getAsJsonObject(), out);
                }
            }
        }
    }

    private static void collectViews(JsonArray nodes, List<View> out) {
        if (nodes == null) return;
        for (JsonElement n : nodes) {
            JsonObject o = n.getAsJsonObject();
            out.add(new View(o.get("id").getAsInt(), str(o, "code"), str(o, "type"), str(o, "label"),
                    str(o, "dataFormRef"), bool(o, "allowAdd"), columns(o.getAsJsonArray("tableColumns")),
                    str(o, "addFormRef")));
            collectViews(o.getAsJsonArray("children"), out);
        }
    }

    private static List<Column> columns(JsonArray a) {
        List<Column> out = new ArrayList<>();
        if (a != null) a.forEach(c -> out.add(new Column(str(c.getAsJsonObject(), "key"))));
        return List.copyOf(out);
    }

    private static List<String> strings(JsonArray a) {
        List<String> out = new ArrayList<>();
        if (a != null) a.forEach(v -> out.add(v.getAsString()));
        return List.copyOf(out);
    }

    private static String str(JsonObject o, String name) {
        JsonElement e = o.get(name);
        return e == null || e.isJsonNull() ? null : e.getAsString();
    }

    private static boolean bool(JsonObject o, String name) {
        JsonElement e = o.get(name);
        return e != null && !e.isJsonNull() && e.getAsBoolean();
    }

    private static boolean present(JsonObject o, String name) {
        JsonElement e = o.get(name);
        return e != null && !e.isJsonNull();
    }

    /** All view nodes, depth first in menu order. */
    public List<View> views() { return views; }

    /** The ENTITY_LIST views. */
    public List<View> entityLists() {
        return views.stream().filter(View::isEntityList).toList();
    }

    public Optional<Form> form(String code) {
        return Optional.ofNullable(code == null ? null : forms.get(code));
    }

    /** Every GRID element of every form. */
    public List<Grid> grids() {
        List<Grid> out = new ArrayList<>();
        for (Form f : forms.values()) {
            for (Element e : f.elements()) if (e.isGrid()) out.add(new Grid(f, e));
        }
        return out;
    }

    /** The first ENTITY_LIST view that opens {@code formCode} for its rows. */
    public Optional<View> listOpening(String formCode) {
        return entityLists().stream().filter(v -> formCode.equals(v.dataFormRef())).findFirst();
    }
}
