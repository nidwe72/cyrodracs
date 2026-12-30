package sciens.cyrodracs.appconfig.persistence;

import jakarta.persistence.*;
import org.hibernate.annotations.NotFound;
import org.hibernate.annotations.NotFoundAction;

@Entity
@Table(name = "APP_CONFIG_OBJECT")
public class AppConfigObjectEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * The row's type. A type id that names no type row reads as null (FB11): the tree builder then
     * reports the row as MISSING_TYPE and leaves it out instead of failing the whole load. The column
     * is never updated, so saving such a row cannot overwrite the dangling number with NULL.
     */
    @ManyToOne(fetch = FetchType.EAGER)
    @NotFound(action = NotFoundAction.IGNORE)
    @JoinColumn(name = "type_id", nullable = false, updatable = false)
    private AppConfigTypeEntity type;

    @Column(name = "code", nullable = false)
    private String code;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_object_id")
    private AppConfigObjectEntity parentObject;

    // Redundant FK column for read access without triggering lazy load
    @Column(name = "parent_object_id", insertable = false, updatable = false)
    private Long parentObjectId;

    @Column(name = "enum_value")
    private String enumValue;

    /**
     * The row's place among its siblings in a list (renderables.md RN5,
     * metamodel.md MM4; migration V0069, phase 1a-0): 1, 2, 3 ... per parent
     * for rows of a collection type; NULL for single values, the root and rows
     * a script wrote without one. Siblings are read by position, NULL last,
     * then by id (P67 A, {@link #SIBLING_ORDER}).
     */
    @Column(name = "position")
    private Integer position;

    /** Sibling order (P67 A): position with NULL last, then id. */
    public static final java.util.Comparator<AppConfigObjectEntity> SIBLING_ORDER = java.util.Comparator
            .comparing(AppConfigObjectEntity::getPosition, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()))
            .thenComparing(AppConfigObjectEntity::getId, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()));

    public Long getId() { return id; }

    public AppConfigTypeEntity getType() { return type; }
    public void setType(AppConfigTypeEntity type) { this.type = type; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public AppConfigObjectEntity getParentObject() { return parentObject; }
    /**
     * Sets the parent; the read-only id column follows at once (phase 3-11):
     * before, a moved row kept its old {@link #getParentObjectId()} until it
     * was read again, so the build that checks a move (AppConfigChangeService)
     * still saw the row at its old place and missed the build issues the move
     * brought (a piece moved beside a Wizard, WIZARD_NOT_ALONE).
     */
    public void setParentObject(AppConfigObjectEntity parentObject) {
        this.parentObject = parentObject;
        this.parentObjectId = parentObject == null ? null : parentObject.getId();
    }

    public Long getParentObjectId() {
        if (parentObjectId != null) return parentObjectId;
        return parentObject != null ? parentObject.getId() : null;
    }

    public String getEnumValue() { return enumValue; }
    public void setEnumValue(String enumValue) { this.enumValue = enumValue; }

    public Integer getPosition() { return position; }
    public void setPosition(Integer position) { this.position = position; }
}
