package sciens.cyrodracs.expression;

/**
 * The message of a true/false expression used as a validity rule (FC1,
 * `validity.md` VR2): the text shown under the field when the expression
 * gives false. Null means the standard text.
 *
 * <p>{@link BooleanInjectable} implements it with null, because the class
 * header of an expression is generated: an INJECTABLE_CLASS body overrides
 * {@link #getMessage()}, a snippet always gets the standard text.
 * {@code getMessage()} runs after {@code execute()} on the caller's thread,
 * outside the time limit: work out the text in {@code execute()} and only
 * return it here.
 */
public interface ValidityMessage {

    String getMessage();
}
