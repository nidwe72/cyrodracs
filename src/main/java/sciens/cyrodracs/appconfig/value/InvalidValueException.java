package sciens.cyrodracs.appconfig.value;

/**
 * A value that cannot be converted to its attribute's type
 * ({@link ValueConverter}). {@link #getMessage()} names the value and the
 * type; {@link #getFieldMessage()} is the short text shown under the form
 * field (FC1, `validity.md` VR4), e.g. "whole number expected".
 */
public class InvalidValueException extends IllegalArgumentException {

    private final String fieldMessage;

    public InvalidValueException(String message, String fieldMessage, Throwable cause) {
        super(message, cause);
        this.fieldMessage = fieldMessage;
    }

    /** The text for the field: the short one if there is one, else the full message. */
    public String getFieldMessage() {
        return fieldMessage != null ? fieldMessage : getMessage();
    }
}
