package sciens.cyrodracs.appconfig;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

/**
 * A column of a list page ({@code ViewNode}, codes {@code TableColumn…}) or
 * of a table in a form (a GRID element, codes {@code GridTableColumn…}).
 *
 * <p>Since phase 3-1 an annotated kind (renderables.md RN15.2, RN15.7) with
 * its old codes and its legacy place under {@code ViewNode}; in a form's
 * {@code Table} it sits in the relation {@code tableColumns} with the legacy
 * type code and prefix {@code GridTableColumn}. A production kind with the
 * other form kinds since V0073 (phase 3-2,
 * {@code MetamodelConfiguration.STEP_3_KINDS}): the form loader reads a
 * table's columns with it; list pages are still built by hand.
 */
@ConfigKind(value = "TableColumn", legacyParent = "ViewNode", fieldName = "tableColumns", collection = true)
public class TableColumn implements Coded {

    private Long id;
    private String code;
    @ConfigProperty
    private String key;
    private Long keyNodeId;
    @ConfigProperty
    private String header;
    private Long headerNodeId;
    @ConfigProperty(typeCode = "TableColumnRendererRef", refersTo = ConfigProperty.RENDERER)
    private String entityRendererRef;
    private Long entityRendererRefNodeId;
    /** CF3.4.5 — when true (default), the column's filter input restricts
     *  its options to values present in visible rows. False opts out
     *  (ENUM dropdown shows all declared constants; ENTITY_REF picker
     *  shows all entities of the target type). No effect for STRING /
     *  NUMBER / DATE / BOOLEAN columns (no restriction concept exists). */
    @ConfigProperty(defaultValue = "true")
    private Boolean restrictByVisibleRows = true;
    private Long restrictByVisibleRowsNodeId;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    @Override
    public void setCode(String code) { this.code = code; }

    public String getKey() { return key; }
    public void setKey(String key) { this.key = key; }

    public Long getKeyNodeId() { return keyNodeId; }
    public void setKeyNodeId(Long keyNodeId) { this.keyNodeId = keyNodeId; }

    public String getHeader() { return header; }
    public void setHeader(String header) { this.header = header; }

    public Long getHeaderNodeId() { return headerNodeId; }
    public void setHeaderNodeId(Long headerNodeId) { this.headerNodeId = headerNodeId; }

    public String getEntityRendererRef() { return entityRendererRef; }
    public void setEntityRendererRef(String entityRendererRef) { this.entityRendererRef = entityRendererRef; }

    public Long getEntityRendererRefNodeId() { return entityRendererRefNodeId; }
    public void setEntityRendererRefNodeId(Long entityRendererRefNodeId) { this.entityRendererRefNodeId = entityRendererRefNodeId; }

    public boolean isRestrictByVisibleRows() { return restrictByVisibleRows == null || restrictByVisibleRows; }
    public void setRestrictByVisibleRows(boolean restrictByVisibleRows) { this.restrictByVisibleRows = restrictByVisibleRows; }

    public Long getRestrictByVisibleRowsNodeId() { return restrictByVisibleRowsNodeId; }
    public void setRestrictByVisibleRowsNodeId(Long restrictByVisibleRowsNodeId) { this.restrictByVisibleRowsNodeId = restrictByVisibleRowsNodeId; }
}
