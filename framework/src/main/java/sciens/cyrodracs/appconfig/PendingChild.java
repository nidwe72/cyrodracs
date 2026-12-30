package sciens.cyrodracs.appconfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class PendingChild {

    private String dataFormCode;
    /** The parent form's GRID element this row was added in (G9). */
    private String sourceElementCode;

    public String getSourceElementCode() { return sourceElementCode; }
    public void setSourceElementCode(String sourceElementCode) { this.sourceElementCode = sourceElementCode; }
    private Map<String, Object> values = new LinkedHashMap<>();
    /**
     * A stored child of a FormRef (renderables.md RN15.16 "3-10 built"; phase
     * 3-10): its id; null for a new row. Changed values are written to it with
     * the outer form, in the same transaction.
     */
    private Long entityId;
    /** A stored child of a FormRef to delete with the outer form's save (phase 3-10, P135 A). */
    private Boolean remove;

    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
    public Boolean getRemove() { return remove; }
    public void setRemove(Boolean remove) { this.remove = remove; }
    /** True for a stored child that is deleted with the save. */
    public boolean removes() { return Boolean.TRUE.equals(remove) && entityId != null; }
    private List<PendingChild> pendingChildren = new ArrayList<>();

    public String getDataFormCode() { return dataFormCode; }
    public void setDataFormCode(String dataFormCode) { this.dataFormCode = dataFormCode; }


    public Map<String, Object> getValues() { return values; }
    public void setValues(Map<String, Object> values) { this.values = values; }

    public List<PendingChild> getPendingChildren() { return pendingChildren; }
    public void setPendingChildren(List<PendingChild> pendingChildren) { this.pendingChildren = pendingChildren; }
}
