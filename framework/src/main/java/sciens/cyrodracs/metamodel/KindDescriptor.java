package sciens.cyrodracs.metamodel;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;

/**
 * What a configured kind holds (metamodel.md MM3): its code, class,
 * properties and relations. Plain data, read once from the annotations.
 */
public final class KindDescriptor {

    private final String code;
    private final Class<?> javaClass;
    private final List<PropertyDescriptor> properties;
    private final List<RelationDescriptor> relations;
    private final Constructor<?> constructor;
    private final Field idField;
    private final Field codeField;

    KindDescriptor(String code, Class<?> javaClass, List<PropertyDescriptor> properties,
                   List<RelationDescriptor> relations, Constructor<?> constructor,
                   Field idField, Field codeField) {
        this.code = code;
        this.javaClass = javaClass;
        this.properties = List.copyOf(properties);
        this.relations = List.copyOf(relations);
        this.constructor = constructor;
        this.idField = idField;
        this.codeField = codeField;
    }

    /** The kind's type code. */
    public String code() { return code; }

    public Class<?> javaClass() { return javaClass; }

    public List<PropertyDescriptor> properties() { return properties; }

    public List<RelationDescriptor> relations() { return relations; }

    public Optional<PropertyDescriptor> property(String name) {
        return properties.stream().filter(p -> p.name().equals(name)).findFirst();
    }

    public Optional<RelationDescriptor> relation(String name) {
        return relations.stream().filter(r -> r.name().equals(name)).findFirst();
    }

    Constructor<?> constructor() { return constructor; }

    /** The class's {@code Long id} field, or null. */
    Field idField() { return idField; }

    /** The class's {@code String code} field, or null. */
    Field codeField() { return codeField; }

    @Override
    public String toString() { return code + " (" + javaClass.getName() + ")"; }
}
