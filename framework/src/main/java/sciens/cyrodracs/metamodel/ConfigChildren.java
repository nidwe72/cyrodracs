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

    /**
     * The relation's order is stored: every child row needs a {@code position}
     * (metamodel.md MM4, parley P67 A). A child row without one is reported by
     * the loader ({@code MISSING_POSITION}, a hand-written script that forgot
     * it); it still loads, behind the positioned ones. Legacy relations whose
     * rows predate the column (sort fields) leave it false.
     */
    boolean ordered() default false;

    /**
     * What the relation holds as a place of a form or renderer
     * (formDesigner.md DS3.8; phase D2a, item a2): fields, actions, display
     * pieces, tabs or steps; {@link Holds#NONE} for a relation that holds no
     * pieces. A slot kind overrides it with {@link PlaceHolds} on its class.
     */
    Holds holds() default Holds.NONE;

    /** For {@link Holds#ACTIONS}: the action types allowed there ({@code ADD}, {@code EDIT} …). */
    String[] actionTypes() default {};
}
