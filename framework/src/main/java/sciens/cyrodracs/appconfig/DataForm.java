package sciens.cyrodracs.appconfig;

import sciens.cyrodracs.form.FormActions;
import sciens.cyrodracs.form.FormContent;
import sciens.cyrodracs.form.FormMessage;
import sciens.cyrodracs.form.FormTitle;
import sciens.cyrodracs.graphql.GraphQLInternal;
import sciens.cyrodracs.metamodel.ConfigChild;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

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
 * and Tables that the services and {@code dataForms.elements} read (RN15.9).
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
    /** The derived index (RN15.7): Inputs and Tables by code, in tree order; filled by the form loader. */
    private Map<String, DataFormElement> elements = new LinkedHashMap<>();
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
    public void setElements(Map<String, DataFormElement> elements) { this.elements = elements; }
}
