package sciens.cyrodracs.appconfig;

/**
 * One message of the check of a form (FC1, `validity.md` VR3): the element
 * it belongs to and the text. The page decides where to show it (VE2.3).
 * A message of a pending row names the table element, and its text starts
 * with the row ("Row 2: field 'year': …").
 */
public class ValidityResult {

    private final String element;
    private final String message;

    public ValidityResult(String element, String message) {
        this.element = element;
        this.message = message;
    }

    public String getElement() { return element; }
    public String getMessage() { return message; }

    @Override
    public String toString() { return element + ": " + message; }
}
