package sciens.cyrodracs.form;

import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.renderer.AbstractPiece;
import sciens.cyrodracs.renderer.Box;
import sciens.cyrodracs.renderer.Group;
import sciens.cyrodracs.renderer.IPiece;
import sciens.cyrodracs.renderer.RendererChecks;
import sciens.cyrodracs.renderer.Text;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.metamodel.ConfigRows;
import sciens.cyrodracs.metamodel.ConfigTreeLoader;
import sciens.cyrodracs.metamodel.LoadedTree;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.MetamodelRegistry;
import sciens.cyrodracs.metamodel.ValueSet;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loads a form with the generic loader (renderables.md RN15.7, metamodel.md
 * MM6; phase 3-1) and builds its <b>derived index</b>: the flat element list
 * {@link DataForm#getElements()} (every {@link Input} and {@link Table} by
 * code, in tree order) with {@link DataFormElement#getType()} (a Table reads
 * {@code GRID}), which the services and the apps' Java tests read (the
 * derived-list contract, RN15.9). Since phase RFLAT it is server-internal:
 * the GraphQL field {@code dataForms.elements} is gone, clients read
 * {@code dataForms.tree}.
 *
 * <p><b>Both shapes are read</b> until every database is converted (V0073,
 * REL080):
 * <ul>
 *   <li><b>tree</b>: the form row has a content slot ({@code FormContent}); the
 *       rows are read as they are. An Input or Table stored directly under the
 *       form is left out (it would not be drawn); the checker reports it
 *       ({@code FIELD_OUTSIDE_CONTENT}, {@link FormChecks#fieldsOutsideContent}).</li>
 *   <li><b>flat</b> (every database before V0073): the elements hang directly
 *       under the form. They are read as V0073 will store them: in a content
 *       slot that is not stored ({@code <form>_content}, no id), an element of
 *       type {@code GRID} as a {@link Table} whose rows {@code Editable},
 *       {@code EntityProviderRef} and {@code ReloadOnChangeOf} count as
 *       {@code TableEditable}, {@code TableEntityProviderRef} and
 *       {@code TableReloadOnChangeOf}, without its {@code GRID} type row
 *       (whose id stays the derived element's {@code typeNodeId}, so the
 *       configuration editor still changes the type by node id). The
 *       generic loader's own issues that the old builder did not know
 *       ({@link #FLAT_NOTES}) are not build problems here, so a change the old
 *       builder accepted is still accepted (old = new); they are kept as
 *       warnings for the checker ({@link DataForm#getFlatShapeIssues()}).
 *       {@code MISSING_POSITION} is no issue in this shape: positions were
 *       never required in flat forms (V0073 numbers them).</li>
 * </ul>
 *
 * <p>The loader reads with {@link MetamodelConfiguration#formRegistry}: the
 * form kinds are in the production descriptors since V0073 (phase 3-2).
 */
public final class FormLoader {

    /** The loader's issues that are kept as checker warnings for a flat form (see the class comment). */
    public static final Set<String> FLAT_NOTES = Set.of("UNKNOWN_CHILD", "INVALID_VALUE", "DUPLICATE_CHILD");

    /** The flat element codes that a Table reads under their new codes (V0073 retypes these rows). */
    static final Map<String, String> FLAT_TABLE_CODES = Map.of(
            "Editable", "TableEditable",
            "EntityProviderRef", "TableEntityProviderRef",
            "ReloadOnChangeOf", "TableReloadOnChangeOf");

    static final String ELEMENT = "DataFormElement";
    static final String ELEMENT_TYPE = "DataFormElementType";
    static final String TABLE = "Table";
    static final String CONTENT = "FormContent";
    static final String FORM_REF = "FormRef";

    private final ConfigTreeLoader loader;

    /** @param production the application's registry; the form kinds are added when it lacks them */
    public FormLoader(MetamodelRegistry production, Map<String, ValueSet> valueSets) {
        this.loader = new ConfigTreeLoader(MetamodelConfiguration.formRegistry(production), valueSets);
    }

    /** A loaded form with its derived index, its shape and the problems met (build issues: they block a change). */
    public record LoadedForm(DataForm form, boolean flat, List<ConfigIssue> issues) {}

    /** Loads the form row {@code formRow} in whichever shape it is stored. */
    public LoadedForm load(AppConfigObjectEntity formRow, ConfigRows rows) {
        boolean tree = rows.childrenOf(formRow.getId()).stream().anyMatch(r -> CONTENT.equals(rows.typeOf(r)));
        return tree ? loadTree(formRow, rows) : loadFlat(formRow, rows);
    }

    /** True when {@code row} (a child of a form row) is an Input or Table, which belongs into the content slot. */
    static boolean isField(String typeCode) {
        return ELEMENT.equals(typeCode) || TABLE.equals(typeCode) || FORM_REF.equals(typeCode);
    }

    private LoadedForm loadTree(AppConfigObjectEntity formRow, ConfigRows rows) {
        Long formId = formRow.getId();
        // fields directly under the form are left out (FIELD_OUTSIDE_CONTENT, reported by the checker)
        ConfigRows view = new ConfigRows() {
            @Override public List<AppConfigObjectEntity> childrenOf(Long parentId) {
                List<AppConfigObjectEntity> children = rows.childrenOf(parentId);
                if (!formId.equals(parentId)) return children;
                return children.stream().filter(r -> !isField(rows.typeOf(r))).toList();
            }
            @Override public String typeOf(AppConfigObjectEntity row) { return rows.typeOf(row); }
        };
        LoadedTree<DataForm> loaded = loader.load(DataForm.class, formRow, view);
        List<ConfigIssue> issues = new ArrayList<>(loaded.issues());
        DataForm form = loaded.root();
        form.setElements(derive(form, Map.of(), issues));
        return new LoadedForm(form, false, List.copyOf(issues));
    }

    private LoadedForm loadFlat(AppConfigObjectEntity formRow, ConfigRows rows) {
        Long formId = formRow.getId();
        List<AppConfigObjectEntity> elements = rows.childrenOf(formId).stream()
                .filter(r -> ELEMENT.equals(rows.typeOf(r))).toList();
        // the GRID elements and their type rows (the last one counts, as in the old builder)
        Map<Long, Long> gridTypeRows = new HashMap<>();
        for (AppConfigObjectEntity element : elements) {
            AppConfigObjectEntity typeRow = null;
            for (AppConfigObjectEntity child : rows.childrenOf(element.getId())) {
                if (ELEMENT_TYPE.equals(rows.typeOf(child)) && child.getEnumValue() != null) typeRow = child;
            }
            if (typeRow != null && DataFormElementType.GRID.name().equals(typeRow.getEnumValue())) {
                gridTypeRows.put(element.getId(), typeRow.getId());
            }
        }
        Set<Long> grids = new HashSet<>(gridTypeRows.keySet());
        ConfigRows view = new ConfigRows() {
            @Override public List<AppConfigObjectEntity> childrenOf(Long parentId) {
                List<AppConfigObjectEntity> children = rows.childrenOf(parentId);
                if (formId.equals(parentId)) {
                    return children.stream().filter(r -> !ELEMENT.equals(rows.typeOf(r))).toList();
                }
                if (grids.contains(parentId)) {
                    return children.stream().filter(r -> !ELEMENT_TYPE.equals(rows.typeOf(r))).toList();
                }
                return children;
            }
            @Override public String typeOf(AppConfigObjectEntity row) {
                String type = rows.typeOf(row);
                if (row.getParentObjectId() != null && grids.contains(row.getParentObjectId())) {
                    return FLAT_TABLE_CODES.getOrDefault(type, type);
                }
                return type;
            }
        };
        List<ConfigIssue> raw = new ArrayList<>();
        LoadedTree<DataForm> loaded = loader.load(DataForm.class, formRow, view);
        raw.addAll(loaded.issues());
        DataForm form = loaded.root();
        FormContent content = new FormContent();
        content.setCode(formRow.getCode() + "_" + content.suffix());
        for (AppConfigObjectEntity element : elements) {
            LoadedTree<?> piece = grids.contains(element.getId())
                    ? loader.load(Table.class, element, view)
                    : loader.load(Input.class, element, view);
            raw.addAll(piece.issues());
            content.getChildren().add(piece.root());
        }
        form.setContent(content);
        List<ConfigIssue> issues = new ArrayList<>();
        List<ConfigIssue> notes = new ArrayList<>();
        for (ConfigIssue issue : raw) {
            if ("MISSING_POSITION".equals(issue.code())) continue;
            (FLAT_NOTES.contains(issue.code()) ? notes : issues).add(issue);
        }
        form.setFlatShapeIssues(notes);
        form.setElements(derive(form, gridTypeRows, issues));
        return new LoadedForm(form, true, List.copyOf(issues));
    }

    /**
     * The derived index (RN15.7): every Input and Table of the content slot by
     * code, in tree order, as a {@link DataFormElement}, at any depth (phase
     * 3-6: in the Groups and Boxes that hold fields, each with the rules of
     * its containers, {@link DataFormElement#getContainerRules()}). A code
     * taken twice is reported as the old builder did ({@code DUPLICATE_CODE};
     * the later one wins). Also fills {@link DataForm#getPieces()}, the pieces
     * the evaluation answers for ({@link FormPiece}), and the reload entries
     * computed from paths (RN3.4, {@link #autoReloads}) and (phase 3-7)
     * {@link DataForm#getStoredActions()}, the stored Actions.
     */
    static Map<String, DataFormElement> derive(DataForm form, Map<Long, Long> gridTypeRows, List<ConfigIssue> issues) {
        Map<String, DataFormElement> elements = new LinkedHashMap<>();
        Map<String, IPiece> pieces = new LinkedHashMap<>();
        Map<String, Action> actions = new LinkedHashMap<>();
        Set<String> containers = new HashSet<>();
        FormContent content = form.getContent();
        if (content != null) {
            walk(form, content.getChildren(), null, List.of(), gridTypeRows, elements, pieces, actions, containers, issues);
        }
        titlePiece(form, pieces);
        form.setStoredActions(actions);
        autoReloads(form, elements, pieces, containers);
        return elements;
    }

    /**
     * The children of a place the form view draws pieces in, with the rules of
     * the containers around it; {@code parent}: the container whose children
     * these are (null: the content slot itself). A Tab is drawn only in a Tabs
     * (phase 3-9), a Step only in a Wizard and a Wizard only directly in the
     * content slot (phase 3-11); elsewhere each is left out with what it holds
     * ({@link #drawnIn}).
     */
    private static void walk(DataForm form, List<?> children, Object parent, List<VisibilityRule> rules, Map<Long, Long> gridTypeRows,
                             Map<String, DataFormElement> elements, Map<String, IPiece> pieces,
                             Map<String, Action> actions, Set<String> containers, List<ConfigIssue> issues) {
        for (Object child : children) {
            DataFormElement element;
            if (child instanceof Action action) {
                // a stored Action (phase 3-7): drawn by the form view as a button, not answered by the evaluation
                if (action.getCode() != null) actions.putIfAbsent(action.getCode(), action);
                continue;
            } else if (child instanceof Input input) {
                element = fromInput(input);
            } else if (child instanceof Table table) {
                element = fromTable(table, gridTypeRows.get(table.getId()));
                slotPieces(table, pieces);
            } else if (child instanceof FormRef ref) {
                // one form inside another (phase 3-10): its children read as a table's rows
                element = fromFormRef(ref);
            } else if (child instanceof IPiece piece) {
                if (!drawnIn(piece, parent)) continue;
                if (piece.getCode() != null) pieces.putIfAbsent(piece.getCode(), piece);
                List<?> inner = containerChildren(piece);
                if (inner != null && drawnByForm(piece)) {
                    if (piece.getCode() != null) containers.add(piece.getCode());
                    List<VisibilityRule> innerRules = rules;
                    if (piece instanceof AbstractPiece a && a.getVisibilityRule() != null) {
                        innerRules = new ArrayList<>(rules);
                        innerRules.add(a.getVisibilityRule());
                    }
                    walk(form, inner, piece, innerRules, gridTypeRows, elements, pieces, actions, containers, issues);
                }
                continue;
            } else {
                continue;
            }
            element.setContainerRules(new ArrayList<>(rules));
            if (elements.containsKey(element.getCode())) {
                issues.add(ConfigIssue.warning("DUPLICATE_CODE", element.getId(),
                        "Two element of form '" + form.getCode() + "'s have the code '" + element.getCode()
                        + "'; row " + element.getId() + " hides the earlier one"));
            }
            elements.put(element.getCode(), element);
        }
    }

    /**
     * The form's stored slot {@code title} (renderables.md RN15.2; drawn by
     * the form view since 0.9.0) as an answered piece, the same way as a
     * Table's title: a Box coded as the slot ({@code <form>_title}) with the
     * slot's layout and its pieces (input fields, tables and actions left
     * out), rendered on the form's record like a display piece; none when the
     * slot is not stored or holds nothing.
     */
    private static void titlePiece(DataForm form, Map<String, IPiece> pieces) {
        FormTitle title = form.getTitle();
        if (title == null) return;
        Box box = new Box();
        box.setCode(title.getCode() != null ? title.getCode() : form.getCode() + "_" + title.suffix());
        box.setLayout(title.layoutOrDefault());
        for (IPiece p : title.getChildren()) if (!(p instanceof IFormPiece)) box.getChildren().add(p);
        if (!box.getChildren().isEmpty()) pieces.putIfAbsent(box.getCode(), box);
    }

    /**
     * A Table's stored slots {@code title}, {@code empty} and {@code footer}
     * (phase 3-8, RN15.16 "3-8 built") as answered pieces: each a Box coded as
     * the slot ({@code <table>_title}), with the slot's layout and its pieces
     * (input fields, tables and actions left out: the checker warns
     * {@code FIELD_OUTSIDE_CONTENT}), so the evaluation renders it on the
     * form's record like a display piece and its paths give reload entries.
     */
    private static void slotPieces(Table table, Map<String, IPiece> pieces) {
        for (sciens.cyrodracs.renderer.Slot slot : table.renderedSlots()) {
            sciens.cyrodracs.renderer.Box box = new sciens.cyrodracs.renderer.Box();
            box.setCode(table.slotCode(slot, slot.suffix()));
            box.setLayout(slot.layoutOrDefault());
            for (IPiece p : slot.getChildren()) if (!(p instanceof IFormPiece)) box.getChildren().add(p);
            if (!box.getChildren().isEmpty()) pieces.putIfAbsent(box.getCode(), box);
        }
    }

    /**
     * The children a container shows in a form, where fields may stand (phase
     * 3-6): a Group's content, a Box's children; since phase 3-9 a Tabs' Tabs
     * and a Tab's content; since phase 3-11 a Wizard's Steps and a Step's
     * content; null for any other piece.
     */
    public static List<?> containerChildren(Object piece) {
        if (piece instanceof Group g) return g.getContent() == null ? List.of() : g.getContent().getChildren();
        if (piece instanceof Box b) return b.getChildren();
        if (piece instanceof Tabs t) return t.getChildren();
        if (piece instanceof Tab t) return t.getContent() == null ? List.of() : t.getContent().getChildren();
        if (piece instanceof Wizard w) return w.getChildren();
        if (piece instanceof Step s) return s.getContent() == null ? List.of() : s.getContent().getChildren();
        return null;
    }

    /**
     * May the form view draw {@code piece} among the children of
     * {@code parent} (null: the content slot itself)? A Tab only in a Tabs
     * (phase 3-9, else {@code TAB_OUTSIDE_TABS}), a Step only in a Wizard and a
     * Wizard only directly in the content slot (phase 3-11, else
     * {@code STEP_OUTSIDE_WIZARD} or {@code WIZARD_NOT_ALONE}); any other
     * piece wherever its parent draws pieces. Since phase D2a the rule reads
     * what the place holds ({@link Places}, formDesigner.md DS3.8): a Tab
     * where the place holds tabs, a Step where it holds steps.
     */
    public static boolean drawnIn(Object piece, Object parent) {
        sciens.cyrodracs.metamodel.Holds holds = parent == null ? sciens.cyrodracs.metamodel.Holds.FIELDS
                : Places.holdsInside(parent);
        if (piece instanceof Tab) return holds == sciens.cyrodracs.metamodel.Holds.TABS;
        if (piece instanceof Step) return holds == sciens.cyrodracs.metamodel.Holds.STEPS;
        if (piece instanceof Wizard) return parent == null;
        return true;
    }

    /**
     * True when the form view draws {@code piece} itself as a container (its
     * frame or bar and its nodes): a Group or Box that holds a form piece
     * ({@link #holdsField}) and, always, a Tabs and a Tab (phase 3-9: a tab
     * without fields still holds the display pieces of its page), a Wizard and
     * a Step (phase 3-11, the same reason).
     */
    public static boolean drawnByForm(Object piece) {
        return piece instanceof Tabs || piece instanceof Tab || piece instanceof Wizard || piece instanceof Step
                || holdsField(piece);
    }

    /**
     * True when a form piece ({@link IFormPiece}: an Input, a Table or, since
     * phase 3-7, an Action) stands somewhere below {@code piece}: the form
     * view draws such a container itself.
     */
    public static boolean holdsField(Object piece) {
        return RendererChecks.nodesBelow(piece).stream().anyMatch(n -> n instanceof IFormPiece);
    }

    /**
     * The reload entries computed at load, never stored (renderables.md RN3.4;
     * phase 3-6): a path rule of an Input or Table adds the fields its path
     * starts with (the Inputs whose binding has the path's first part); a
     * display unit adds the fields of every path it reads (values, Texts'
     * placeholders, rules inside it), a container those of its own path rule.
     * A field never reloads on itself.
     */
    private static void autoReloads(DataForm form, Map<String, DataFormElement> elements,
                                    Map<String, IPiece> pieces, Set<String> containers) {
        Map<String, List<String>> byFirstPart = new LinkedHashMap<>();
        for (DataFormElement e : elements.values()) {
            if (e.getType() == DataFormElementType.GRID) continue;
            byFirstPart.computeIfAbsent(firstPart(e.bindingPath()), k -> new ArrayList<>()).add(e.getCode());
        }
        for (DataFormElement e : elements.values()) {
            List<String> auto = new ArrayList<>();
            if (e.getVisibilityRule() != null && e.getVisibilityRule().getPath() != null) {
                for (String code : byFirstPart.getOrDefault(firstPart(e.getVisibilityRule().getPath()), List.of())) {
                    if (!code.equals(e.getCode()) && !auto.contains(code)) auto.add(code);
                }
            }
            e.setAutoReloadOnChangeOf(auto);
            List<String> all = new ArrayList<>(e.getReloadOnChangeOf() == null ? List.of() : e.getReloadOnChangeOf());
            for (String code : auto) if (!all.contains(code)) all.add(code);
            e.setReloadOnChangeOf(all);
        }
        Map<String, FormPiece> out = new LinkedHashMap<>();
        for (IPiece piece : pieces.values()) {
            boolean container = containers.contains(piece.getCode());
            Set<String> paths = new LinkedHashSet<>();
            if (container) {
                if (piece instanceof AbstractPiece a && a.getVisibilityRule() != null
                        && a.getVisibilityRule().getPath() != null) paths.add(a.getVisibilityRule().getPath());
            } else {
                paths.addAll(pathsOf(piece));
            }
            List<String> auto = new ArrayList<>();
            for (String path : paths) {
                for (String code : byFirstPart.getOrDefault(firstPart(path), List.of())) {
                    if (!auto.contains(code)) auto.add(code);
                }
            }
            out.put(piece.getCode(), new FormPiece(piece, container, auto));
        }
        form.setPieces(out);
    }

    private static String firstPart(String path) {
        if (path == null) return "";
        int dot = path.indexOf('.');
        return dot < 0 ? path : path.substring(0, dot);
    }

    /** The paths a piece reads: its own and those of every node below it (values, placeholders, rules). */
    static Set<String> pathsOf(Object piece) {
        Set<String> paths = new LinkedHashSet<>();
        List<Object> nodes = new ArrayList<>();
        nodes.add(piece);
        nodes.addAll(RendererChecks.nodesBelow(piece));
        for (Object node : nodes) {
            if (node instanceof Text text) {
                for (Text.Placeholder p : text.placeholders()) if (p.path() != null) paths.add(p.path());
            }
            if (node instanceof AbstractPiece a && a.getVisibilityRule() != null && a.getVisibilityRule().getPath() != null) {
                paths.add(a.getVisibilityRule().getPath());
            }
            for (Class<?> c = node.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                    if (f.getType() != String.class) continue;
                    String name = f.getName();
                    if (!name.equals("path") && !name.endsWith("Path")) continue;
                    try {
                        f.setAccessible(true);
                        Object v = f.get(node);
                        if (v instanceof String s && !s.isBlank()) paths.add(s);
                    } catch (ReflectiveOperationException | RuntimeException e) {
                        // not readable: no path
                    }
                }
            }
        }
        return paths;
    }

    static DataFormElement fromInput(Input input) {
        DataFormElement e = new DataFormElement();
        e.setId(input.getId());
        e.setCode(input.getCode());
        e.setType(input.getEditor());
        e.setTypeNodeId(input.getEditorNodeId());
        e.setDataBinding(input.getBinding());
        e.setDataBindingNodeId(input.getBindingNodeId());
        e.setMandatory(Boolean.TRUE.equals(input.getMandatory()));
        e.setMandatoryNodeId(input.getMandatoryNodeId());
        e.setEditable(Boolean.TRUE.equals(input.getEditable()));
        e.setEditableNodeId(input.getEditableNodeId());
        e.setEntityProviderRef(input.getEntityProviderRef());
        e.setEntityProviderRefNodeId(input.getEntityProviderRefNodeId());
        e.setEntityRendererRef(input.getEntityRendererRef());
        e.setEntityRendererRefNodeId(input.getEntityRendererRefNodeId());
        e.setReloadOnChangeOf(new ArrayList<>(input.getReloadOnChangeOf()));
        e.setTone(input.getTone());
        e.setToneNodeId(input.getToneNodeId());
        e.setVisibilityRule(input.getVisibilityRule());
        e.setValidityRule(input.getValidityRule());
        e.setEditabilityRule(input.getEditabilityRule());
        return e;
    }

    /**
     * A FormRef as its derived element (renderables.md RN15.16 "3-10 built";
     * phase 3-10): a GRID whose row form is the embedded form and whose parent
     * reference is the link, editable as the FormRef (then "+ Add" and remove
     * are allowed), with its rule and reload entries; no provider, no columns
     * (its rows are the children by the link, sorted by id).
     */
    static DataFormElement fromFormRef(FormRef ref) {
        DataFormElement e = new DataFormElement();
        e.setId(ref.getId());
        e.setCode(ref.getCode());
        e.setType(DataFormElementType.GRID);
        boolean editable = ref.editableOrDefault();
        e.setEditable(editable);
        e.setEditableNodeId(ref.getEditableNodeId());
        e.setReloadOnChangeOf(new ArrayList<>(ref.getReloadOnChangeOf()));
        e.setDataFormRef(ref.getForm());
        e.setDataFormRefNodeId(ref.getFormNodeId());
        e.setAllowAdd(editable);
        e.setAllowEdit(editable);
        e.setAllowDelete(editable);
        e.setParentReference(ref.getLink());
        e.setParentReferenceNodeId(ref.getLinkNodeId());
        e.setVisibilityRule(ref.getVisibilityRule());
        e.embedForm(ref);
        return e;
    }

    static DataFormElement fromTable(Table table, Long typeNodeId) {
        DataFormElement e = new DataFormElement();
        e.setId(table.getId());
        e.setCode(table.getCode());
        e.setType(DataFormElementType.GRID);
        e.setTypeNodeId(typeNodeId);
        e.setEntityProviderRef(table.getEntityProviderRef());
        e.setEntityProviderRefNodeId(table.getEntityProviderRefNodeId());
        e.setEditable(Boolean.TRUE.equals(table.getEditable()));
        e.setEditableNodeId(table.getEditableNodeId());
        e.setReloadOnChangeOf(new ArrayList<>(table.getReloadOnChangeOf()));
        e.setDataFormRef(table.getDataFormRef());
        e.setDataFormRefNodeId(table.getDataFormRefNodeId());
        e.setAllowAdd(!Boolean.FALSE.equals(table.getAllowAdd()));
        e.setAllowAddNodeId(table.getAllowAddNodeId());
        e.setAllowEdit(!Boolean.FALSE.equals(table.getAllowEdit()));
        e.setAllowDelete(!Boolean.FALSE.equals(table.getAllowDelete()));
        e.setParentReference(table.getParentReference());
        e.setParentReferenceNodeId(table.getParentReferenceNodeId());
        e.setTableColumns(new ArrayList<>(table.getTableColumns()));
        e.setContextBindings(new ArrayList<>(table.getContextBindings()));
        e.setVisibilityRule(table.getVisibilityRule());
        return e;
    }
}
