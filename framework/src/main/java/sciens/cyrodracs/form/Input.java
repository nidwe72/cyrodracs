package sciens.cyrodracs.form;

import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.appconfig.EditabilityRule;
import sciens.cyrodracs.appconfig.ValidityRule;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.metamodel.ConfigChild;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

import java.util.ArrayList;
import java.util.List;

/**
 * The one leaf kind for all input fields (renderables.md RN10, RN15.2, parley
 * P19 A, P105 B; phase 3-0): a piece in the form's content slot. It keeps the
 * old type codes of {@code DataFormElement}, so the kind and most properties
 * name their code explicitly (the default rule would give
 * {@code DataFormElementBinding} and so on).
 *
 * <p>Stored as today: the {@link #getEditor() editor} (the element type
 * without {@code GRID}: a GRID is a {@link Table}), the binding, mandatory,
 * editable (default not editable, as today), the provider and renderer of a
 * select, the reload entries, the tone of the five display elements, and the
 * visibility rule, and (since phase 3-1, their classes are kinds now) the
 * validity and editability rules with their old rows. The label people read
 * came with the designer (formDesigner.md DS4.5, FD31 B; phase D1a, V0075):
 * the web app shows it, else the code. Not in the storage part (P120 A):
 * placeholder, help and widget get their type rows with the phase that first
 * edits or draws them. The context bindings belong to
 * the {@link Table} (they fill a table's row form, `gridElement.md` G9.6).
 * The form loader ({@link FormLoader}) turns an Input into the derived
 * {@code DataFormElement} the services read.
 *
 * <p>A production kind since V0073 (phase 3-2,
 * {@code MetamodelConfiguration.STEP_3_KINDS}), which moved every stored
 * element into its form's content slot.
 */
@ConfigKind(value = "DataFormElement", fieldName = "children", collection = true)
public class Input implements IFormPiece {

    private Long id;
    private String code;
    @ConfigProperty(typeCode = "DataFormElementType")
    private DataFormElementType editor;
    private Long editorNodeId;
    @ConfigProperty(typeCode = "DataBinding")
    private String binding;
    private Long bindingNodeId;
    /** The label people read (FD31 B, phase D1a); null: none, the web app shows the code. */
    @ConfigProperty(typeCode = "DataFormElementLabel")
    private String label;
    private Long labelNodeId;
    @ConfigProperty(typeCode = "Mandatory", defaultValue = "false")
    private Boolean mandatory;
    private Long mandatoryNodeId;
    @ConfigProperty(typeCode = "Editable", defaultValue = "false")
    private Boolean editable;
    private Long editableNodeId;
    @ConfigProperty(typeCode = "EntityProviderRef", refersTo = ConfigProperty.PROVIDER)
    private String entityProviderRef;
    private Long entityProviderRefNodeId;
    @ConfigProperty(typeCode = "EntityRendererRef", refersTo = ConfigProperty.RENDERER)
    private String entityRendererRef;
    private Long entityRendererRefNodeId;
    @ConfigProperty(typeCode = "ReloadOnChangeOf")
    private List<String> reloadOnChangeOf = new ArrayList<>();
    @ConfigProperty(typeCode = "DisplayTone")
    private DisplayTone tone;
    private Long toneNodeId;
    @ConfigChild
    private VisibilityRule visibilityRule;
    @ConfigChild
    private ValidityRule validityRule;
    @ConfigChild
    private EditabilityRule editabilityRule;
    /**
     * Hints for the parent's layout (renderables.md RN4, RN14.2; phase 3-9):
     * the stretch factor shares the width in an HBoxLayout and, for a Table in
     * a form set to fill the window, the free height (P12 A, P134 A).
     */
    @ConfigChild(allowed = sciens.cyrodracs.renderer.ILayoutHints.class)
    private sciens.cyrodracs.renderer.ILayoutHints hints;

    public sciens.cyrodracs.renderer.ILayoutHints getHints() { return hints; }
    public void setHints(sciens.cyrodracs.renderer.ILayoutHints hints) { this.hints = hints; }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public DataFormElementType getEditor() { return editor; }
    public void setEditor(DataFormElementType editor) { this.editor = editor; }
    public Long getEditorNodeId() { return editorNodeId; }

    public String getBinding() { return binding; }
    public void setBinding(String binding) { this.binding = binding; }
    public Long getBindingNodeId() { return bindingNodeId; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    public Long getLabelNodeId() { return labelNodeId; }

    public Boolean getMandatory() { return mandatory; }
    public void setMandatory(Boolean mandatory) { this.mandatory = mandatory; }
    public Long getMandatoryNodeId() { return mandatoryNodeId; }

    public Boolean getEditable() { return editable; }
    public void setEditable(Boolean editable) { this.editable = editable; }
    public Long getEditableNodeId() { return editableNodeId; }

    public String getEntityProviderRef() { return entityProviderRef; }
    public void setEntityProviderRef(String entityProviderRef) { this.entityProviderRef = entityProviderRef; }
    public Long getEntityProviderRefNodeId() { return entityProviderRefNodeId; }

    public String getEntityRendererRef() { return entityRendererRef; }
    public void setEntityRendererRef(String entityRendererRef) { this.entityRendererRef = entityRendererRef; }
    public Long getEntityRendererRefNodeId() { return entityRendererRefNodeId; }

    public List<String> getReloadOnChangeOf() { return reloadOnChangeOf; }
    public void setReloadOnChangeOf(List<String> reloadOnChangeOf) { this.reloadOnChangeOf = reloadOnChangeOf; }

    public DisplayTone getTone() { return tone; }
    public void setTone(DisplayTone tone) { this.tone = tone; }
    public Long getToneNodeId() { return toneNodeId; }

    public VisibilityRule getVisibilityRule() { return visibilityRule; }
    public void setVisibilityRule(VisibilityRule visibilityRule) { this.visibilityRule = visibilityRule; }

    public ValidityRule getValidityRule() { return validityRule; }
    public void setValidityRule(ValidityRule validityRule) { this.validityRule = validityRule; }

    public EditabilityRule getEditabilityRule() { return editabilityRule; }
    public void setEditabilityRule(EditabilityRule editabilityRule) { this.editabilityRule = editabilityRule; }
}
