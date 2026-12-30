package sciens.cyrodracs.metamodel;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * What the {@code children} relation of a slot kind holds (formDesigner.md
 * DS3.8; phase D2a, item a2), on the kind class: the slot kinds share their
 * {@code children} field in {@code Slot}, so the field's
 * {@link ConfigChildren#holds()} (display) is overridden per kind here
 * (GroupContent: fields; TableActions: actions of type ADD).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface PlaceHolds {

    Holds value();

    /** For {@link Holds#ACTIONS}: the action types allowed there ({@code ADD}, {@code EDIT} …). */
    String[] actionTypes() default {};
}
