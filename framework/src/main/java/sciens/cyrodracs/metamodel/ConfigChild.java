package sciens.cyrodracs.metamodel;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A single child node (metamodel.md MM2), e.g. a {@code visibilityRule}. The
 * field's type is the child kind (or a marker interface, see {@link #allowed()}).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ConfigChild {

    /** As {@link ConfigChildren#allowed()}; empty means the field's type. */
    Class<?>[] allowed() default {};

    /** As {@link ConfigChildren#typeCode()}. */
    String typeCode() default "";

    /** As {@link ConfigChildren#propertyPrefix()}. */
    String propertyPrefix() default "";
}
