package sciens.cyrodracs.form;

import sciens.cyrodracs.appconfig.ContextBinding;
import sciens.cyrodracs.appconfig.TableColumn;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.metamodel.ConfigChild;
import sciens.cyrodracs.metamodel.ConfigChildren;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

import java.util.ArrayList;
import java.util.List;

/**
 * A table in a form (renderables.md RN15.2, parley P105 B; phase 3-0): today
 * an element of type {@code GRID}, a piece in the form's content slot. Its
 * new properties take the default rule ({@code TableEntityProviderRef},
 * {@code TableEditable}, {@code TableReloadOnChangeOf}; V0072 writes their
 * type rows); the GRID-only properties keep their old codes
 * ({@code GridDataFormRef}, {@code GridAllowAdd}, {@code ParentReference}),
 * whose type rows get the parent {@code Table} with V0073.
 *
 * <p>Neither the provider nor the row form is required: a read-only list has
 * a provider only, others a row form only or both. Not editable by default,
 * as today; "+" is shown by default (with a row form). The columns
 * ({@link TableColumn} in the relation {@code tableColumns}, legacy code and
 * prefix {@code GridTableColumn}, ordered) and the context bindings keep
 * their rows (both since phase 3-1). No "hide the parent field" flag
 * (P119 B). The form loader ({@link FormLoader}) turns a Table into the
 * derived {@code DataFormElement} of type {@code GRID}.
 *
 * <p>A production kind since V0073 (phase 3-2,
 * {@code MetamodelConfiguration.STEP_3_KINDS}), which turned every stored
 * GRID element into a Table.
 */
@ConfigKind(value = "Table", fieldName = "children", collection = true)
public class Table implements IFormPiece {

    private Long id;
    private String code;
    @ConfigProperty(refersTo = ConfigProperty.PROVIDER)
    private String entityProviderRef;
    private Long entityProviderRefNodeId;
    @ConfigProperty(defaultValue = "false")
    private Boolean editable;
    private Long editableNodeId;
    @ConfigProperty
    private List<String> reloadOnChangeOf = new ArrayList<>();
    @ConfigProperty(typeCode = "GridDataFormRef", refersTo = ConfigProperty.FORM)
    private String dataFormRef;
    private Long dataFormRefNodeId;
    @ConfigProperty(typeCode = "GridAllowAdd", defaultValue = "true")
    private Boolean allowAdd;
    private Long allowAddNodeId;
    @ConfigProperty(typeCode = "ParentReference")
    private String parentReference;
    private Long parentReferenceNodeId;
    @ConfigChild
    private VisibilityRule visibilityRule;
    @ConfigChildren(typeCode = "GridTableColumn", propertyPrefix = "GridTableColumn", ordered = true)
    private List<TableColumn> tableColumns = new ArrayList<>();
    @ConfigChildren
    private List<ContextBinding> contextBindings = new ArrayList<>();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getEntityProviderRef() { return entityProviderRef; }
    public void setEntityProviderRef(String entityProviderRef) { this.entityProviderRef = entityProviderRef; }
    public Long getEntityProviderRefNodeId() { return entityProviderRefNodeId; }

    public Boolean getEditable() { return editable; }
    public void setEditable(Boolean editable) { this.editable = editable; }
    public Long getEditableNodeId() { return editableNodeId; }

    public List<String> getReloadOnChangeOf() { return reloadOnChangeOf; }
    public void setReloadOnChangeOf(List<String> reloadOnChangeOf) { this.reloadOnChangeOf = reloadOnChangeOf; }

    public String getDataFormRef() { return dataFormRef; }
    public void setDataFormRef(String dataFormRef) { this.dataFormRef = dataFormRef; }
    public Long getDataFormRefNodeId() { return dataFormRefNodeId; }

    public Boolean getAllowAdd() { return allowAdd; }
    public void setAllowAdd(Boolean allowAdd) { this.allowAdd = allowAdd; }
    public Long getAllowAddNodeId() { return allowAddNodeId; }

    public String getParentReference() { return parentReference; }
    public void setParentReference(String parentReference) { this.parentReference = parentReference; }
    public Long getParentReferenceNodeId() { return parentReferenceNodeId; }

    public VisibilityRule getVisibilityRule() { return visibilityRule; }
    public void setVisibilityRule(VisibilityRule visibilityRule) { this.visibilityRule = visibilityRule; }

    public List<TableColumn> getTableColumns() { return tableColumns; }
    public void setTableColumns(List<TableColumn> tableColumns) { this.tableColumns = tableColumns; }

    public List<ContextBinding> getContextBindings() { return contextBindings; }
    public void setContextBindings(List<ContextBinding> contextBindings) { this.contextBindings = contextBindings; }
}
