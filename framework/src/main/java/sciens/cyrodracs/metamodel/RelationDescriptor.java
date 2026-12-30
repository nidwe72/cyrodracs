package sciens.cyrodracs.metamodel;

import java.lang.reflect.Field;
import java.util.List;

/**
 * A relation of a kind to child nodes, read from a {@link ConfigChildren} or
 * {@link ConfigChild} field (metamodel.md MM3).
 */
public final class RelationDescriptor {

    private final String name;
    private final boolean multiple;
    private final List<String> allowedKinds;
    private final String typeCode;
    private final String propertyPrefix;
    private final boolean ordered;
    private final Field field;
    private final Holds holds;
    private final List<String> actionTypes;

    RelationDescriptor(String name, boolean multiple, List<String> allowedKinds,
                       String typeCode, String propertyPrefix, boolean ordered, Field field) {
        this(name, multiple, allowedKinds, typeCode, propertyPrefix, ordered, field, Holds.NONE, List.of());
    }

    RelationDescriptor(String name, boolean multiple, List<String> allowedKinds,
                       String typeCode, String propertyPrefix, boolean ordered, Field field,
                       Holds holds, List<String> actionTypes) {
        this.name = name;
        this.multiple = multiple;
        this.allowedKinds = List.copyOf(allowedKinds);
        this.typeCode = typeCode;
        this.propertyPrefix = propertyPrefix;
        this.ordered = ordered;
        this.field = field;
        this.holds = holds == null ? Holds.NONE : holds;
        this.actionTypes = List.copyOf(actionTypes);
    }

    /** The field name, e.g. {@code sortFields}. */
    public String name() { return name; }

    /** An ordered list ({@link ConfigChildren}) rather than a single child ({@link ConfigChild}). */
    public boolean multiple() { return multiple; }

    /** Codes of the kinds allowed in the relation. */
    public List<String> allowedKinds() { return allowedKinds; }

    /** The legacy type code of the child nodes in this relation, or null (the kind's own code). */
    public String typeCode() { return typeCode; }

    /** The legacy prefix of the child's property codes in this relation, or null. */
    public String propertyPrefix() { return propertyPrefix; }

    /** Every child row needs a position ({@link ConfigChildren#ordered()}, MM4). */
    public boolean ordered() { return ordered; }

    /** What the relation holds as a place (formDesigner.md DS3.8; {@link ConfigChildren#holds()}, {@link PlaceHolds}). */
    public Holds holds() { return holds; }

    /** For {@link Holds#ACTIONS}: the action types allowed there; empty otherwise. */
    public List<String> actionTypes() { return actionTypes; }

    Field field() { return field; }

    @Override
    public String toString() { return name + " " + allowedKinds; }
}
