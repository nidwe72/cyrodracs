package sciens.cyrodracs.appconfig;

import java.util.ArrayList;
import java.util.List;

public class DataFormElement implements Coded {

    private Long id;
    private String code;
    private DataFormElementType type;
    private Long typeNodeId;
    private String dataBinding;
    private Long dataBindingNodeId;
    /**
     * GRID only: the reference of the row entity that points to the record
     * being edited (e.g. {@code publisher}); the table shows only that
     * record's children, and the server sets it on new rows
     * (`gridElement.md` G9).
     */
    private String parentReference;
    private Long parentReferenceNodeId;
    /**
     * GRID only: the form a row opens in, by "+" and by double-click, like
     * a list view's {@code dataFormRef} (`gridElement.md` G9.6).
     */
    private String dataFormRef;
    private Long dataFormRefNodeId;
    /** GRID only: "+" is shown (with a {@link #dataFormRef}); "false" hides it, edit stays. */
    private boolean allowAdd = true;
    /** A Table's flags Edit and Delete (phase 3-8); no getters on purpose (not in the old builder's goldens). */
    private boolean allowEdit = true;
    private boolean allowDelete = true;
    private Long allowAddNodeId;

    public String getDataFormRef() { return dataFormRef; }
    public void setDataFormRef(String dataFormRef) { this.dataFormRef = dataFormRef; }
    public Long getDataFormRefNodeId() { return dataFormRefNodeId; }
    public void setDataFormRefNodeId(Long dataFormRefNodeId) { this.dataFormRefNodeId = dataFormRefNodeId; }
    public boolean isAllowAdd() { return allowAdd; }
    /** Edit at a row's start (a Table's flag {@code allowEdit}, phase 3-8). */
    public boolean allowsEdit() { return allowEdit; }
    public void setAllowEdit(boolean allowEdit) { this.allowEdit = allowEdit; }
    /** Delete at a row's end (a Table's flag {@code allowDelete}, phase 3-8); the server refuses a delete without it. */
    public boolean allowsDelete() { return allowDelete; }
    public void setAllowDelete(boolean allowDelete) { this.allowDelete = allowDelete; }
    public void setAllowAdd(boolean allowAdd) { this.allowAdd = allowAdd; }
    public Long getAllowAddNodeId() { return allowAddNodeId; }
    public void setAllowAddNodeId(Long allowAddNodeId) { this.allowAddNodeId = allowAddNodeId; }
    private String entityProviderRef;
    private Long entityProviderRefNodeId;
    private String entityRendererRef;
    private Long entityRendererRefNodeId;
    /** GRID: column definitions for the embedded table. */
    private List<TableColumn> tableColumns = new ArrayList<>();
    /**
     * GRID: pre-filling other fields of a new row (G9.6, kept for later;
     * no source does anything yet: the parent link is {@link #parentReference}).
     */
    private List<ContextBinding> contextBindings = new ArrayList<>();
    /** List of sibling element codes whose changes trigger a reload of this element. */
    private List<String> reloadOnChangeOf = new ArrayList<>();
    /** When true, the field must have a non-null value on save. Default: false. */
    private boolean mandatory;
    private Long mandatoryNodeId;
    /** Optional: controls whether this element is visible. Null = always visible. */
    private VisibilityRule visibilityRule;
    /**
     * The rules of the containers (Group, Box) the field stands in, outermost
     * first (renderables.md RN10; phase 3-6): a hidden container hides the
     * field and the save sets it empty. Server-internal, filled by the form
     * loader.
     */
    @sciens.cyrodracs.graphql.GraphQLInternal
    private List<VisibilityRule> containerRules = new ArrayList<>();
    /**
     * The reload entries computed at load from the field's path rule
     * (renderables.md RN3.4; phase 3-6), never stored; already part of
     * {@link #getReloadOnChangeOf()}. Server-internal.
     */
    @sciens.cyrodracs.graphql.GraphQLInternal
    private List<String> autoReloadOnChangeOf = new ArrayList<>();
    /** May a form write this element? Always stored (F1); new elements start as false. */
    private boolean editable;
    /** Set by the integrity check when the binding names no attribute; such an element is never written. */
    private String bindingProblem;
    private Long editableNodeId;
    /**
     * SELECT and RADIO_GROUP bound to an enum attribute: the names of the
     * enum's constants, in declaration order (FC2, `dataForms.md`). Not
     * stored: filled by the integrity check, which resolves the binding.
     * Empty for every other element.
     */
    private List<String> options = new ArrayList<>();
    /** Decides editability per record instead of {@link #editable} (F1). */
    private EditabilityRule editabilityRule;
    /**
     * Display types only (ALERT, BADGE, CHIP, CARD, STATUS_DOT;
     * `widgetLibrary.md` WG8.1): the colour role; null = NEUTRAL.
     */
    private DisplayTone tone;
    private Long toneNodeId;
    /** Optional: decides whether the element's value is fine (FC1, `validity.md` VR1). */
    private ValidityRule validityRule;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    @Override
    public void setCode(String code) { this.code = code; }

    public DataFormElementType getType() { return type; }
    public void setType(DataFormElementType type) { this.type = type; }

    public Long getTypeNodeId() { return typeNodeId; }
    public void setTypeNodeId(Long typeNodeId) { this.typeNodeId = typeNodeId; }

    public String getParentReference() { return parentReference; }
    public void setParentReference(String parentReference) { this.parentReference = parentReference; }
    public Long getParentReferenceNodeId() { return parentReferenceNodeId; }
    public void setParentReferenceNodeId(Long parentReferenceNodeId) { this.parentReferenceNodeId = parentReferenceNodeId; }

    public String getDataBinding() { return dataBinding; }
    public void setDataBinding(String dataBinding) { this.dataBinding = dataBinding; }

    public Long getDataBindingNodeId() { return dataBindingNodeId; }
    public void setDataBindingNodeId(Long dataBindingNodeId) { this.dataBindingNodeId = dataBindingNodeId; }

    public String getEntityProviderRef() { return entityProviderRef; }
    public void setEntityProviderRef(String entityProviderRef) { this.entityProviderRef = entityProviderRef; }

    public Long getEntityProviderRefNodeId() { return entityProviderRefNodeId; }
    public void setEntityProviderRefNodeId(Long entityProviderRefNodeId) { this.entityProviderRefNodeId = entityProviderRefNodeId; }

    public String getEntityRendererRef() { return entityRendererRef; }
    public void setEntityRendererRef(String entityRendererRef) { this.entityRendererRef = entityRendererRef; }

    public Long getEntityRendererRefNodeId() { return entityRendererRefNodeId; }
    public void setEntityRendererRefNodeId(Long entityRendererRefNodeId) { this.entityRendererRefNodeId = entityRendererRefNodeId; }

    public List<TableColumn> getTableColumns() { return tableColumns; }
    public void setTableColumns(List<TableColumn> tableColumns) { this.tableColumns = tableColumns; }

    public List<ContextBinding> getContextBindings() { return contextBindings; }
    public void setContextBindings(List<ContextBinding> contextBindings) { this.contextBindings = contextBindings; }

    public List<VisibilityRule> getContainerRules() { return containerRules; }
    public void setContainerRules(List<VisibilityRule> containerRules) { this.containerRules = containerRules; }

    public List<String> getAutoReloadOnChangeOf() { return autoReloadOnChangeOf; }
    public void setAutoReloadOnChangeOf(List<String> autoReloadOnChangeOf) { this.autoReloadOnChangeOf = autoReloadOnChangeOf; }

    public List<String> getReloadOnChangeOf() { return reloadOnChangeOf; }
    public void setReloadOnChangeOf(List<String> reloadOnChangeOf) { this.reloadOnChangeOf = reloadOnChangeOf; }

    /** The attribute path the element reads and writes: its data binding, else its code. */
    public String bindingPath() {
        return dataBinding != null && !dataBinding.isEmpty() ? dataBinding : code;
    }

    /**
     * The one rule "may a form write this element?" (editability, F1; the
     * frontend has the same rule in {@code DataFormElement.isWritable}).
     * GRID elements have no value of their own. Otherwise the element's
     * {@link #isEditable() editable} value decides; with an
     * {@link #getEditabilityRule() editability rule} the rule decides per
     * record, in the check before a save, so the element counts as
     * writable here. An editable dotted binding such as
     * {@code producer.company.foundedYear} writes through to the related record.
     * A display element (ALERT, BADGE, CHIP, CARD, STATUS_DOT) is never written.
     * Not a getter on purpose: it is not part of the GraphQL schema.
     */
    public boolean canWrite() {
        if (type == DataFormElementType.GRID || bindingProblem != null) return false;
        // A display element shows its value only (`widgetLibrary.md` WG8.1)
        if (type != null && type.display()) return false;
        return editabilityRule != null ? true : editable;
    }

    /**
     * A read-only table: a GRID that is not {@link #isEditable() editable}
     * shows its rows only; no row is added, edited or deleted through it
     * (`gridElement.md` G9.8.4; the frontend has the same rule in
     * {@code DataFormElement.isReadOnlyGrid}). Not a getter on purpose: it
     * is not part of the GraphQL schema.
     */
    public boolean readOnlyGrid() {
        return type == DataFormElementType.GRID && !editable;
    }

    /**
     * The FormRef this element is derived from (renderables.md RN15.16 "3-10
     * built"; phase 3-10), or null: a FormRef reads as a GRID whose row form is
     * the embedded form and whose parent reference is the FormRef's link, so
     * the services treat its children as a table's rows. No getter on purpose
     * (not in the GraphQL schema nor in the old builder's goldens).
     */
    private sciens.cyrodracs.form.FormRef formRef;

    /** The FormRef this element is derived from, or null (phase 3-10). */
    public sciens.cyrodracs.form.FormRef embeddedForm() { return formRef; }
    /** Marks the element as derived from {@code ref} (phase 3-10). */
    public void embedForm(sciens.cyrodracs.form.FormRef ref) { this.formRef = ref; }
    /** True when the element is derived from a FormRef (phase 3-10). */
    public boolean embedsForm() { return formRef != null; }

    public DisplayTone getTone() { return tone; }
    public void setTone(DisplayTone tone) { this.tone = tone; }
    public Long getToneNodeId() { return toneNodeId; }
    public void setToneNodeId(Long toneNodeId) { this.toneNodeId = toneNodeId; }

    public String getBindingProblem() { return bindingProblem; }
    public void setBindingProblem(String bindingProblem) { this.bindingProblem = bindingProblem; }

    public List<String> getOptions() { return options; }
    public void setOptions(List<String> options) { this.options = options; }

    public boolean isEditable() { return editable; }
    public void setEditable(boolean editable) { this.editable = editable; }

    public Long getEditableNodeId() { return editableNodeId; }
    public void setEditableNodeId(Long editableNodeId) { this.editableNodeId = editableNodeId; }

    public EditabilityRule getEditabilityRule() { return editabilityRule; }
    public void setEditabilityRule(EditabilityRule editabilityRule) { this.editabilityRule = editabilityRule; }

    public ValidityRule getValidityRule() { return validityRule; }
    public void setValidityRule(ValidityRule validityRule) { this.validityRule = validityRule; }

    public boolean isMandatory() { return mandatory; }
    public void setMandatory(boolean mandatory) { this.mandatory = mandatory; }

    public Long getMandatoryNodeId() { return mandatoryNodeId; }
    public void setMandatoryNodeId(Long mandatoryNodeId) { this.mandatoryNodeId = mandatoryNodeId; }

    public VisibilityRule getVisibilityRule() { return visibilityRule; }
    public void setVisibilityRule(VisibilityRule visibilityRule) { this.visibilityRule = visibilityRule; }
}
