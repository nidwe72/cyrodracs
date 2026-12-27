package sciens.cyrodracs.metamodel;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A stored value of a kind (metamodel.md MM2, MM4): one child row of its
 * property type per value. The field's type is a {@code String}, a boxed
 * number, {@code Boolean}, an enum, or a {@code List} of one of these (a
 * multi-valued property, one row per value).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ConfigProperty {

    /**
     * The property's type code; empty means the kind code plus the field name
     * with a capital ({@code FieldPath}). Legacy types name their code here.
     */
    String typeCode() default "";

    /** The value used when no row is stored; empty means none (the field keeps its initial value). */
    String defaultValue() default "";

    /** A missing row is a {@code ConfigIssue} ({@code MISSING_REQUIRED}). */
    boolean required() default false;

    /**
     * Name of a value set the loader checks a text value against (e.g.
     * {@code entityType}: the names of the app's entity types). A property
     * with a value set is stored like an enum: the value is in
     * {@code enum_value}. Empty: no value set.
     */
    String valueSet() default "";
}
