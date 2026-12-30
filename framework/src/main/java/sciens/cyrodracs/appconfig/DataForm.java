package sciens.cyrodracs.appconfig;

import sciens.cyrodracs.form.FormActions;
import sciens.cyrodracs.form.FormContent;
import sciens.cyrodracs.form.FormMessage;
import sciens.cyrodracs.form.FormTitle;
import sciens.cyrodracs.graphql.GraphQLInternal;
import sciens.cyrodracs.metamodel.ConfigChild;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;
import sciens.cyrodracs.metamodel.ConfigTreeJson;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.MetamodelRegistry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A data form: the kind {@code Form} of a form tree (renderables.md RN15.2,
 * since phase 3-0), annotated in place: its type rows are the existing ones
 * ({@code DataForm}, {@code DataFormEntityType}, {@code DataFormLabel}); the
 * slots {@code title}, {@code content}, {@code message} and {@code actions}
 * are new (V0072). Since phase 3-1 every form is loaded by the generic loader
 * ({@code sciens.cyrodracs.form.FormLoader}, RN15.7), in both stored shapes
 * (a flat form gets a content slot that is not stored), which also fills the
 * <b>derived index</b> {@link #getElements()}: the flat list of its Inputs
 * and Tables that the services read (RN15.9). Since phase RFLAT the index
 * is server-internal: GraphQL sends a form only as its tree
 * ({@code dataForms.tree}); {@code dataForms.elements} is gone.
 * In the production descriptors since V0073 (phase 3-2,
 * {@code MetamodelConfiguration.STEP_3_KINDS}); the slots are not part of
 * the GraphQL schema.
 */
@ConfigKind(value = "DataForm", legacyParent = "AppConfig", fieldName = "dataForms", collection = true)
public class DataForm implements Coded {

    private Long id;
    private String code;
    /** The entity type the form edits; optional (some test forms have none). */
    @ConfigProperty(typeCode = "DataFormEntityType", valueSet = "entityType")
    private String entity;
    private Long entityNodeId;
    /**
     * Title of the form for people, e.g. "Author Assignment": the "+"
     * tooltip of tables and list views that open it, and breadcrumbs
     * (`gridElement.md` G9.6). Null: the form's code is shown.
     */
    @ConfigProperty
    private String label;
    private Long labelNodeId;
    /**
     * The flag Save (renderables.md RN10, P97 A; phase 3-7, V0077): the
     * framework puts a Save action into the actions slot; on by default, so
     * every form keeps its Save ({@link sciens.cyrodracs.form.FrameworkActions}).
     * Server-internal: the clients read it from the tree.
     */
    @ConfigProperty(defaultValue = "true")
    @GraphQLInternal
    private Boolean save;
    private Long saveNodeId;
    /**
     * The flag Delete (P97 A; phase 3-7, V0077): a Delete action in the
     * actions slot, which asks first and uses the list's delete; off by
     * default. Server-internal, as {@link #save}.
     */
    @ConfigProperty(defaultValue = "false")
    @GraphQLInternal
    private Boolean delete;
    private Long deleteNodeId;
    /**
     * The height setting (renderables.md RN4, P12 A, P134 A; phase 3-9, V0079):
     * scroll (the default, as before) or fill window
     * ({@link sciens.cyrodracs.form.FormHeight}). Server-internal: the clients
     * read it from the tree.
     */
    @ConfigProperty(defaultValue = "scroll")
    @GraphQLInternal
    private sciens.cyrodracs.form.FormHeight height;
    private Long heightNodeId;
    /** The title slot (empty by default, P104 A); form trees only. */
    @ConfigChild
    @GraphQLInternal
    private FormTitle title;
    /** The content slot with the Inputs and Tables; form trees only. */
    @ConfigChild
    @GraphQLInternal
    private FormContent content;
    /** The message slot, filled by the framework; form trees only. */
    @ConfigChild
    @GraphQLInternal
    private FormMessage message;
    /**
     * The actions slot, filled by the framework from the flags
     * ({@link sciens.cyrodracs.form.FrameworkActions}, phase 3-7); never
     * stored (P141 A); the tree carries the filled slot.
     */
    @ConfigChild
    @GraphQLInternal
    private FormActions actions;

    public FormTitle getTitle() { return title; }
    public void setTitle(FormTitle title) { this.title = title; }
    public FormContent getContent() { return content; }
    public void setContent(FormContent content) { this.content = content; }
    public FormMessage getMessage() { return message; }
    public void setMessage(FormMessage message) { this.message = message; }
    public FormActions getActions() { return actions; }
    public void setActions(FormActions actions) { this.actions = actions; }

    public Boolean getSave() { return save; }
    public void setSave(Boolean save) { this.save = save; }
    public Long getSaveNodeId() { return saveNodeId; }
    public Boolean getDelete() { return delete; }
    public void setDelete(Boolean delete) { this.delete = delete; }
    public Long getDeleteNodeId() { return deleteNodeId; }
    public sciens.cyrodracs.form.FormHeight getHeight() { return height; }
    public void setHeight(sciens.cyrodracs.form.FormHeight height) { this.height = height; }
    public Long getHeightNodeId() { return heightNodeId; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    public Long getLabelNodeId() { return labelNodeId; }
    public void setLabelNodeId(Long labelNodeId) { this.labelNodeId = labelNodeId; }
    /**
     * The derived index (RN15.7): Inputs and Tables by code, in tree order;
     * filled by the form loader, read by the services only. Not in the
     * GraphQL schema since phase RFLAT (the clients read {@link #getTree()}).
     */
    @GraphQLInternal
    private Map<String, DataFormElement> elements = new LinkedHashMap<>();
    /**
     * The pieces the form's evaluation answers for (renderables.md RN15.4;
     * phase 3-6): display units and the containers that hold fields, by
     * code, in tree order ({@link sciens.cyrodracs.form.FormPiece}); filled by
     * the form loader. Server-internal.
     */
    @GraphQLInternal
    private Map<String, sciens.cyrodracs.form.FormPiece> pieces = new LinkedHashMap<>();
    /**
     * The Actions stored in the form (phase 3-7): where the form view draws
     * fields, by code, in tree order; filled by the form loader beside the
     * derived index (an Action is neither an element nor an answered piece).
     * Server-internal.
     */
    @GraphQLInternal
    private Map<String, sciens.cyrodracs.form.Action> storedActions = new LinkedHashMap<>();
    /**
     * A flat form only: the generic loader's issues that the old builder did
     * not know ({@code FormLoader.FLAT_NOTES}); the checker lists them as
     * warnings, they never block a change.
     */
    @GraphQLInternal
    private List<ConfigIssue> flatShapeIssues = new ArrayList<>();

    public List<ConfigIssue> getFlatShapeIssues() { return flatShapeIssues; }
    public void setFlatShapeIssues(List<ConfigIssue> flatShapeIssues) { this.flatShapeIssues = flatShapeIssues; }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    @Override
    public void setCode(String code) { this.code = code; }

    public String getEntity() { return entity; }
    public void setEntity(String entity) { this.entity = entity; }

    public Long getEntityNodeId() { return entityNodeId; }
    public void setEntityNodeId(Long entityNodeId) { this.entityNodeId = entityNodeId; }

    public Map<String, DataFormElement> getElements() { return elements; }
    public Map<String, sciens.cyrodracs.form.FormPiece> getPieces() { return pieces; }
    public void setPieces(Map<String, sciens.cyrodracs.form.FormPiece> pieces) { this.pieces = pieces; }
    public void setElements(Map<String, DataFormElement> elements) { this.elements = elements; }
    public Map<String, sciens.cyrodracs.form.Action> getStoredActions() { return storedActions; }
    public void setStoredActions(Map<String, sciens.cyrodracs.form.Action> storedActions) { this.storedActions = storedActions; }

    /** The registry of the form kinds, read once (the form kinds are framework kinds). */
    private static final class Kinds {
        static final MetamodelRegistry REGISTRY = MetamodelConfiguration.frameworkRegistry();
    }

    /**
     * The form as one JSON tree (GraphQL {@code dataForms.tree},
     * renderables.md RN15.9, P93 A; phase 3-3): the Form, its slots and the
     * pieces of the content slot in the shape of the descriptors, with node
     * ids and the version {@code "v": 1} ({@link ConfigTreeJson}). A row form
     * is named by its code ({@code dataFormRef}), never inlined. An Input
     * also carries what the checker computes on the derived index: {@code options} (the enum options, left out when empty) and
     * {@code bindingProblem} (a broken binding, left out when none). A flat
     * form gives the content slot it is read with (no {@code id}). Since
     * phase 3-7 the tree also carries the flags {@code save} and
     * {@code delete} and the actions slot the framework fills from them
     * ({@code actions}: kind {@code FormActions}, its Actions without ids).
     * Since 0.9.0 a stored title slot carries its computed reload entries
     * ({@code autoReloadOnChangeOf}), as a Table's slots do.
     */
    public Map<String, Object> getTree() {
        Map<String, Object> tree = ConfigTreeJson.of(Kinds.REGISTRY, this);
        if (tree.get("content") instanceof Map<?, ?> content) annotate(content);
        // the title slot carries the reload entries computed for it (answered by its code, 0.9.0)
        if (tree.get("title") instanceof Map<?, ?> raw) {
            @SuppressWarnings("unchecked") Map<String, Object> titleNode = (Map<String, Object>) raw;
            sciens.cyrodracs.form.FormPiece piece = pieces.get(String.valueOf(titleNode.get("code")));
            if (piece != null && !piece.autoReloadOnChangeOf().isEmpty()) {
                titleNode.put("autoReloadOnChangeOf", List.copyOf(piece.autoReloadOnChangeOf()));
            }
        }
        // the actions slot as the framework fills it from the flags (phase 3-7, P97 A; never stored, P141 A)
        tree.put("actions", sciens.cyrodracs.form.FrameworkActions.slotJson(this));
        return tree;
    }

    /**
     * Adds what the loader computes to the nodes of the content slot, at any
     * depth: an Input's {@code options} and {@code bindingProblem}; an Input's,
     * a Table's and an answered piece's {@code autoReloadOnChangeOf} (the
     * reload entries computed from paths, RN3.4, phase 3-6; left out when
     * empty); a container that holds fields {@code holdsFields: true}.
     */
    private void annotate(Object json) {
        if (json instanceof List<?> list) {
            for (Object item : list) annotate(item);
            return;
        }
        if (!(json instanceof Map<?, ?> raw)) return;
        @SuppressWarnings("unchecked") Map<String, Object> node = (Map<String, Object>) raw;
        String code = String.valueOf(node.get("code"));
        Object kind = node.get("kind");
        if ("DataFormElement".equals(kind) || "Table".equals(kind) || "FormRef".equals(kind)) {
            DataFormElement element = elements.get(code);
            if (element != null && java.util.Objects.equals(element.getId(), node.get("id"))) {
                if ("DataFormElement".equals(kind)) {
                    if (element.getOptions() != null && !element.getOptions().isEmpty()) {
                        node.put("options", List.copyOf(element.getOptions()));
                    }
                    if (element.getBindingProblem() != null) node.put("bindingProblem", element.getBindingProblem());
                }
                if (!element.getAutoReloadOnChangeOf().isEmpty()) {
                    node.put("autoReloadOnChangeOf", List.copyOf(element.getAutoReloadOnChangeOf()));
                }
            }
            if ("Table".equals(kind)) annotateTable(node);
            return;
        }
        sciens.cyrodracs.form.FormPiece piece = pieces.get(code);
        if (piece != null && piece.piece() instanceof sciens.cyrodracs.renderer.AbstractPiece a
                && java.util.Objects.equals(a.getId(), node.get("id"))) {
            if (!piece.autoReloadOnChangeOf().isEmpty()) {
                node.put("autoReloadOnChangeOf", List.copyOf(piece.autoReloadOnChangeOf()));
            }
            if (piece.holdsFields()) node.put("holdsFields", true);
        }
        for (Map.Entry<String, Object> e : node.entrySet()) {
            if (e.getValue() instanceof Map<?, ?> || e.getValue() instanceof List<?>) annotate(e.getValue());
        }
    }

    /**
     * A Table's slots (phase 3-8, RN15.16 "3-8 built"): {@code actions} and
     * {@code rowActions} as the framework fills them from the Table's flags,
     * the stored extra Actions after them (both always present, as the form's
     * {@code actions}); a stored {@code title}, {@code empty} or
     * {@code footer} carries the reload entries computed for it (the
     * evaluation answers it by its code like a display piece).
     */
    private void annotateTable(Map<String, Object> node) {
        sciens.cyrodracs.form.Table table = tableWithId(node.get("id"), node.get("code"));
        if (table == null) return;
        node.put("actions", sciens.cyrodracs.form.FrameworkActions.tableSlotJson(table, true, node.get("actions")));
        node.put("rowActions", sciens.cyrodracs.form.FrameworkActions.tableSlotJson(table, false, node.get("rowActions")));
        for (String slot : List.of("title", "empty", "footer")) {
            if (!(node.get(slot) instanceof Map<?, ?> raw)) continue;
            @SuppressWarnings("unchecked") Map<String, Object> slotNode = (Map<String, Object>) raw;
            sciens.cyrodracs.form.FormPiece piece = pieces.get(String.valueOf(slotNode.get("code")));
            if (piece != null && !piece.autoReloadOnChangeOf().isEmpty()) {
                slotNode.put("autoReloadOnChangeOf", List.copyOf(piece.autoReloadOnChangeOf()));
            }
        }
    }

    /** The Table of the content slot with this row id and code (any depth), or null. */
    private sciens.cyrodracs.form.Table tableWithId(Object id, Object code) {
        if (content == null) return null;
        for (Object n : sciens.cyrodracs.renderer.RendererChecks.nodesBelow(content)) {
            if (n instanceof sciens.cyrodracs.form.Table t && java.util.Objects.equals(t.getId(), id)
                    && java.util.Objects.equals(t.getCode(), code)) return t;
        }
        return null;
    }
}
