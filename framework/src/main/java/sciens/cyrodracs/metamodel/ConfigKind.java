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
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface ConfigKind {

    /** The kind's type code, e.g. {@code EntityRenderer}. */
    String value();
}
