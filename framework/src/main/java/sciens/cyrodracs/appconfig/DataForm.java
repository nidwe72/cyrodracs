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
    /** The actions slot, filled by the framework; form trees only. */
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
     * form gives the content slot it is read with (no {@code id}).
     */
    public Map<String, Object> getTree() {
        Map<String, Object> tree = ConfigTreeJson.of(Kinds.REGISTRY, this);
        if (tree.get("content") instanceof Map<?, ?> content) annotate(content);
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
        if ("DataFormElement".equals(kind) || "Table".equals(kind)) {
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
}
