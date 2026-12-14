package sciens.cyrodracs.appconfig;

/**
 * The table a child form was opened from: form, GRID element and the
 * edited (parent) record (`gridElement.md` G9). When that GRID has a
 * {@code parentReference}, the server sets the child's reference to the
 * parent itself and ignores a value the browser sent for it.
 */
public class ParentLink {

    private String dataFormCode;
    private String elementCode;
    private Long entityId;

    public ParentLink() {}

    public ParentLink(String dataFormCode, String elementCode, Long entityId) {
        this.dataFormCode = dataFormCode;
        this.elementCode = elementCode;
        this.entityId = entityId;
    }

    public String getDataFormCode() { return dataFormCode; }
    public void setDataFormCode(String dataFormCode) { this.dataFormCode = dataFormCode; }

    public String getElementCode() { return elementCode; }
    public void setElementCode(String elementCode) { this.elementCode = elementCode; }

    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
}
