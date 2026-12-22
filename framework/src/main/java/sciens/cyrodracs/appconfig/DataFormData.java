package sciens.cyrodracs.appconfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class DataFormData {

    private String dataFormCode;
    private Long entityId;
    private Map<String, Object> values = new LinkedHashMap<>();
    private List<PendingChild> pendingChildren = new ArrayList<>();
    /** The table this form was opened from (G9); null otherwise. */
    private ParentLink parent;

    public ParentLink getParent() { return parent; }
    public void setParent(ParentLink parent) { this.parent = parent; }

    public String getDataFormCode() { return dataFormCode; }
    public void setDataFormCode(String dataFormCode) { this.dataFormCode = dataFormCode; }

    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }

    public Map<String, Object> getValues() { return values; }
    public void setValues(Map<String, Object> values) { this.values = values; }

    public List<PendingChild> getPendingChildren() { return pendingChildren; }
    public void setPendingChildren(List<PendingChild> pendingChildren) { this.pendingChildren = pendingChildren; }
}
