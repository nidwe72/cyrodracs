package sciens.cyrodracs.metamodel;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a class as a configured kind (metamodel.md MM2): its nodes are rows of
 * {@code app_config_object} whose type code is {@link #value()}. The class needs
 * a public no-argument constructor; its stored values are fields annotated with
 * {@link ConfigProperty}, its child nodes fields annotated with
 * {@link ConfigChildren} or {@link ConfigChild}.
 *
 * <p>A legacy kind whose parent is not annotated yet names where its type row
 * hangs ({@link #legacyParent()}, {@link #fieldName()}, {@link #collection()};
 * metamodel.md MM2, parley P68 A), so the seeder can check its row. New kinds
 * that may hang under many parents leave them empty.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface ConfigKind {

    /** The kind's type code, e.g. {@code EntityRenderer}. */
    String value();

    /** Legacy kinds: the type code of the parent type row (e.g. {@code AppConfig}); empty: none. */
    String legacyParent() default "";

    /** Legacy kinds: the type row's {@code field_name} (e.g. {@code entityRenderers}); empty: none. */
    String fieldName() default "";

    /** Legacy kinds: the type row's {@code is_collection} flag. */
    boolean collection() default false;
}
