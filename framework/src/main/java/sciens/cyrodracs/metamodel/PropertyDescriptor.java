package sciens.cyrodracs.metamodel;

import java.lang.reflect.Field;

/**
 * A stored value of a kind, read from a {@link ConfigProperty} field
 * (metamodel.md MM3).
 */
public final class PropertyDescriptor {

    private final String name;
    private final String typeCode;
    private final Class<?> valueType;
    private final boolean multiValued;
    private final String defaultValue;
    private final Object defaultObject;
    private final boolean required;
    private final String valueSet;
    private final Field field;
    private final Field nodeIdField;

    PropertyDescriptor(String name, String typeCode, Class<?> valueType, boolean multiValued,
                       String defaultValue, Object defaultObject, boolean required, String valueSet,
                       Field field, Field nodeIdField) {
        this.name = name;
        this.typeCode = typeCode;
        this.valueType = valueType;
        this.multiValued = multiValued;
        this.defaultValue = defaultValue;
        this.defaultObject = defaultObject;
        this.required = required;
        this.valueSet = valueSet;
        this.field = field;
        this.nodeIdField = nodeIdField;
    }

    /** The field name, e.g. {@code template}. */
    public String name() { return name; }

    /** The property's own type code (outside any relation with a legacy prefix). */
    public String typeCode() { return typeCode; }

    /** The type code of the property in a relation with the given legacy prefix (null: none). */
    public String typeCodeUnder(String propertyPrefix) {
        return propertyPrefix == null ? typeCode : propertyPrefix + MetamodelRegistry.capitalize(name);
    }

    /** The Java type of one value (the element type of a multi-valued property). */
    public Class<?> valueType() { return valueType; }

    /** A {@code List} field: one row per value. */
    public boolean multiValued() { return multiValued; }

    /** The default as stored text, or null when there is none. */
    public String defaultValue() { return defaultValue; }

    /** The default converted to the value type (checked at start), or null. */
    Object defaultObject() { return defaultObject; }

    public boolean required() { return required; }

    /** The value set a text value is checked against, or null. */
    public String valueSet() { return valueSet; }

    /** The value is stored in {@code enum_value} (an enum, or a text with a value set). */
    public boolean enumValued() { return valueType.isEnum() || valueSet != null; }

    Field field() { return field; }

    /** The class's {@code <name>NodeId} field (a {@code Long}) the loader fills, or null. */
    Field nodeIdField() { return nodeIdField; }

    @Override
    public String toString() { return name + " (" + typeCode + ")"; }
}
