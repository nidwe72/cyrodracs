package cyrodracs.testkit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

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
 */
public final class ScreenConfig {

    /** A column of a list or a GRID element. */
    public record Column(String key) {}

    /** A ViewNode. {@code dataFormRef} may be null (a list without a form). */
    public record View(int id, String code, String type, String label, String dataFormRef,
                       boolean allowAdd, List<Column> columns) {
        public boolean isEntityList() { return "ENTITY_LIST".equals(type); }
        @Override public String toString() { return code; }
    }

    /**
     * A DataFormElement. {@code options}: the values a SELECT or RADIO_GROUP
     * bound to an enum offers (the enum's constants, from the server).
     */
    /** The display element types (widgetLibrary.md WG8.1, phase WB6). */
    public static final java.util.Set<String> DISPLAY_TYPES = java.util.Set.of("ALERT", "BADGE", "CHIP", "CARD",
            "STATUS_DOT");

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

    /** A DataForm. {@code entity} is null for forms that save nothing. */
    public record Form(String code, String entity, List<Element> elements) {
        public Optional<Element> element(String code) {
            return elements.stream().filter(e -> e.code().equals(code)).findFirst();
        }
    }

    /** A GRID element together with its form. */
    public record Grid(Form form, Element element) {
        public String scope() { return form.code() + "." + element.code(); }
        @Override public String toString() { return scope(); }
    }

    private static final String VIEW_FIELDS =
            "id code type label dataFormRef allowAdd tableColumns { key }";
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
                + "dataForms { code entity elements { code type dataBinding mandatory editable allowAdd "
                + "dataFormRef parentReference visibilityRule { __typename } editabilityRule { __typename } "
                + "tableColumns { key } options } } } }", Map.of()).getAsJsonObject("appConfig");
        List<View> views = new ArrayList<>();
        collectViews(config.getAsJsonArray("viewTree"), views);
        Map<String, Form> forms = new LinkedHashMap<>();
        for (JsonElement f : config.getAsJsonArray("dataForms")) {
            JsonObject o = f.getAsJsonObject();
            List<Element> elements = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("elements")) {
                JsonObject x = e.getAsJsonObject();
                elements.add(new Element(str(x, "code"), str(x, "type"), str(x, "dataBinding"),
                        bool(x, "mandatory"), bool(x, "editable"), bool(x, "allowAdd"),
                        str(x, "dataFormRef"), str(x, "parentReference"),
                        present(x, "visibilityRule"), present(x, "editabilityRule"),
                        columns(x.getAsJsonArray("tableColumns")), strings(x.getAsJsonArray("options"))));
            }
            forms.put(str(o, "code"), new Form(str(o, "code"), str(o, "entity"), List.copyOf(elements)));
        }
        return new ScreenConfig(List.copyOf(views), forms);
    }

    private static void collectViews(JsonArray nodes, List<View> out) {
        if (nodes == null) return;
        for (JsonElement n : nodes) {
            JsonObject o = n.getAsJsonObject();
            out.add(new View(o.get("id").getAsInt(), str(o, "code"), str(o, "type"), str(o, "label"),
                    str(o, "dataFormRef"), bool(o, "allowAdd"), columns(o.getAsJsonArray("tableColumns"))));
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
