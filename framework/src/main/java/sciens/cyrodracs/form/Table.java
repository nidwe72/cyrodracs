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
 * <p><b>Slots and flags</b> (renderables.md RN2.8, RN15.16 "3-8 built"; parley
 * P18 A, P32 A; phase 3-8, V0078): {@code title}, {@code actions},
 * {@code rowActions}, {@code empty} and {@code footer}, none stored by
 * default. The framework's actions stay flags: {@code allowAdd} (Add in the
 * actions slot), {@code allowEdit} (Edit at the row's start) and
 * {@code allowDelete} (Delete at the row's end), all on by default and only
 * for an editable table ({@link FrameworkActions#ofTable}); the slots
 * {@code actions} and {@code rowActions} hold only extra Actions. A Table in a
 * long form gets a collapsible frame from a Group around it (I3), not from a
 * setting of its own.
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
    @ConfigProperty(typeCode = "GridDataFormRef", refersTo = ConfigProperty.FORM, askOnAdd = true)
    private String dataFormRef;
    private Long dataFormRefNodeId;
    @ConfigProperty(typeCode = "GridAllowAdd", defaultValue = "true")
    private Boolean allowAdd;
    private Long allowAddNodeId;
    /** Edit at the row's start (phase 3-8): on by default, for an editable table with a row form. */
    @ConfigProperty(defaultValue = "true")
    private Boolean allowEdit;
    private Long allowEditNodeId;
    /** Delete at the row's end (phase 3-8): on by default, for an editable table. */
    @ConfigProperty(defaultValue = "true")
    private Boolean allowDelete;
    private Long allowDeleteNodeId;
    @ConfigProperty(typeCode = "ParentReference")
    private String parentReference;
    private Long parentReferenceNodeId;
    @ConfigChild
    private VisibilityRule visibilityRule;
    @ConfigChildren(typeCode = "GridTableColumn", propertyPrefix = "GridTableColumn", ordered = true)
    private List<TableColumn> tableColumns = new ArrayList<>();
    @ConfigChildren
    private List<ContextBinding> contextBindings = new ArrayList<>();
    @ConfigChild(allowed = TableTitle.class)
    private TableTitle title;
    @ConfigChild(allowed = TableActions.class)
    private TableActions actions;
    @ConfigChild(allowed = TableRowActions.class)
    private TableRowActions rowActions;
    @ConfigChild(allowed = TableEmpty.class)
    private TableEmpty empty;
    @ConfigChild(allowed = TableFooter.class)
    private TableFooter footer;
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

    public Boolean getAllowEdit() { return allowEdit; }
    public void setAllowEdit(Boolean allowEdit) { this.allowEdit = allowEdit; }
    public Long getAllowEditNodeId() { return allowEditNodeId; }

    public Boolean getAllowDelete() { return allowDelete; }
    public void setAllowDelete(Boolean allowDelete) { this.allowDelete = allowDelete; }
    public Long getAllowDeleteNodeId() { return allowDeleteNodeId; }

    public String getParentReference() { return parentReference; }
    public void setParentReference(String parentReference) { this.parentReference = parentReference; }
    public Long getParentReferenceNodeId() { return parentReferenceNodeId; }

    public VisibilityRule getVisibilityRule() { return visibilityRule; }
    public void setVisibilityRule(VisibilityRule visibilityRule) { this.visibilityRule = visibilityRule; }

    public List<TableColumn> getTableColumns() { return tableColumns; }
    public void setTableColumns(List<TableColumn> tableColumns) { this.tableColumns = tableColumns; }

    public List<ContextBinding> getContextBindings() { return contextBindings; }
    public void setContextBindings(List<ContextBinding> contextBindings) { this.contextBindings = contextBindings; }

    public TableTitle getTitle() { return title; }
    public void setTitle(TableTitle title) { this.title = title; }

    public TableActions getActions() { return actions; }
    public void setActions(TableActions actions) { this.actions = actions; }

    public TableRowActions getRowActions() { return rowActions; }
    public void setRowActions(TableRowActions rowActions) { this.rowActions = rowActions; }

    public TableEmpty getEmpty() { return empty; }
    public void setEmpty(TableEmpty empty) { this.empty = empty; }

    public TableFooter getFooter() { return footer; }
    public void setFooter(TableFooter footer) { this.footer = footer; }

    /** The stored slots that the form's evaluation renders (title, empty, footer), in this order; absent ones left out. */
    public List<sciens.cyrodracs.renderer.Slot> renderedSlots() {
        List<sciens.cyrodracs.renderer.Slot> out = new ArrayList<>();
        if (title != null) out.add(title);
        if (empty != null) out.add(empty);
        if (footer != null) out.add(footer);
        return out;
    }

    /** The code of the slot {@code suffix}: the stored one, else {@code <table>_<suffix>}. */
    public String slotCode(sciens.cyrodracs.renderer.Slot slot, String suffix) {
        return slot != null && slot.getCode() != null ? slot.getCode() : code + "_" + suffix;
    }
}
