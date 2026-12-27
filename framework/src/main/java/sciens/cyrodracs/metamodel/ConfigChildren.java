package sciens.cyrodracs.metamodel;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * An ordered relation of child nodes on a {@code List} field (metamodel.md MM2).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ConfigChildren {

    /**
     * The kinds allowed in the relation: kind classes, or a marker interface
     * or superclass standing for every registered kind that implements it.
     * Empty means the list's element type.
     */
    Class<?>[] allowed() default {};

    /**
     * Legacy type code of the child nodes in this relation (e.g.
     * {@code EntityRendererSortField}); empty means the child kind's own code.
     * Needs exactly one allowed kind.
     */
    String typeCode() default "";

    /**
     * Legacy prefix of the child kind's property codes in this relation: a
     * property {@code field} of the child is stored under
     * {@code propertyPrefix + "Field"} here instead of its own code. Needs
     * {@link #typeCode()}.
     */
    String propertyPrefix() default "";
}
