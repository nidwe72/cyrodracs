package sciens.cyrodracs.appconfig;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

/**
 * One sort key. Its own codes ({@code SortField}, {@code SortFieldField},
 * {@code SortDirection}) are those under an entity provider, still loaded by
 * hand; under an entity renderer the relation maps them to the
 * {@code EntityRendererSortField…} codes (metamodel.md MM2, legacy codes).
 * Its own type row keeps its legacy place (under {@code EntityProvider},
 * field {@code sortFields}, a collection; parley P68 A).
 */
@ConfigKind(value = "SortField", legacyParent = "EntityProvider", fieldName = "sortFields", collection = true)
public class SortField implements Coded {

    private Long id;
    private String code;
    @ConfigProperty
    private String field;
    private Long fieldNodeId;
    @ConfigProperty(typeCode = "SortDirection")
    private SortDirection direction;
    private Long directionNodeId;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    @Override
    public void setCode(String code) { this.code = code; }

    public String getField() { return field; }
    public void setField(String field) { this.field = field; }

    public Long getFieldNodeId() { return fieldNodeId; }
    public void setFieldNodeId(Long fieldNodeId) { this.fieldNodeId = fieldNodeId; }

    public SortDirection getDirection() { return direction; }
    public void setDirection(SortDirection direction) { this.direction = direction; }

    public Long getDirectionNodeId() { return directionNodeId; }
    public void setDirectionNodeId(Long directionNodeId) { this.directionNodeId = directionNodeId; }
}
