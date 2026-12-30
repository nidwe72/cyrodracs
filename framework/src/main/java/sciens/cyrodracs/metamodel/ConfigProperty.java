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

    /**
     * A kind that must be registered for this property to be described;
     * {@code Void.class}: always. A property of a production kind that
     * belongs to a later step (the text role of renderables.md RN14.7, phase
     * R2B) names a kind of that step here: it stays out of the production
     * descriptors, {@code descriptors.json}, the type rows and the schema
     * until that kind is registered with its V script, like a relation whose
     * kinds are not registered (MM3).
     */
    Class<?> requires() default Void.class;

    /**
     * What the value names when it is the code of another configuration
     * object (formDesigner.md DS6.3; phase D1a): {@link #FORM}, {@link #PROVIDER},
     * {@link #RENDERER} or {@link #EXPRESSION}. The reference index
     * ({@code ConfigReferenceIndex}) lists such values as uses of that code,
     * so a new property that names a form is a form use without a change in
     * the index. Empty: the value names nothing.
     */
    String refersTo() default "";

    /**
     * Asked when the piece is added, may be skipped (formDesigner.md DS4.1,
     * rubber duck 14; phase D2a): the designer's required-values dialog asks
     * for it with "Skip for now" (a Table's row form, a Tab's and a Step's
     * label), though it is not {@link #required()}.
     */
    boolean askOnAdd() default false;

    /** {@link #refersTo()}: the value is a form's code. */
    String FORM = "form";
    /** {@link #refersTo()}: the value is an entity provider's code. */
    String PROVIDER = "provider";
    /** {@link #refersTo()}: the value is an entity renderer's code. */
    String RENDERER = "renderer";
    /** {@link #refersTo()}: the value is an expression's code. */
    String EXPRESSION = "expression";
}
