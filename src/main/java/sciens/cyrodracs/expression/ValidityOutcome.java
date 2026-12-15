package sciens.cyrodracs.expression;

/**
 * What a validity rule's expression gave (FC1, `validity.md` VR2): its
 * result (null when {@code execute()} never set one) and its own message
 * (null = the standard text).
 */
public record ValidityOutcome(Boolean valid, String message) {}
