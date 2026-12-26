package cyrodracs.testkit;

import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Values the walk-through enters into form fields (testing.md T10): a
 * default per element type, unless the application gives a hint for the
 * field. A hinted field is filled even when it is optional, so the hints
 * also exercise number and text fields the mandatory ones do not cover.
 *
 * <p>Defaults: text fields a unique text ({@code walk-<n>}, so a list filter
 * finds the record), numbers 1, year-month the current year's January,
 * a year picker the current year (typed),
 * choice fields (SELECT, ENTITY_SELECT, searchable selects, RADIO_GROUP)
 * their first option (for a SELECT or RADIO_GROUP bound to an enum: its
 * first constant), check boxes and display elements untouched. A type without a default
 * fails, so a new element type is noticed here.
 */
public final class FieldValues {
    private final Map<String, String> hints;
    private final String unique;

    /** {@code hints}: key {@code <form>.<element>}, value the text to type or the option to choose. */
    public FieldValues(Map<String, String> hints) {
        this.hints = new LinkedHashMap<>(hints);
        this.unique = "walk-" + Long.toString(System.currentTimeMillis() % 100_000_000L, 36);
    }

    /** Whether the application gives a value for this field. */
    public boolean hasHint(String form, String element) {
        return hints.containsKey(form + "." + element);
    }

    /**
     * Fills one field and returns the value as the form shows it
     * afterwards (the typed text or the chosen option's text), or null
     * when nothing was entered.
     */
    public String fill(EntityForm form, ScreenConfig.Element e) {
        Field field = form.field(e.code());
        String hint = hints.get(form.code() + "." + e.code());
        switch (e.type()) {
            case "INPUT_STRING", "TEXTAREA", "INPUT_PASSWORD" -> {
                String v = hint != null ? hint : unique + "-" + e.code();
                field.fill(v);
                return v;
            }
            case "INPUT_EMAIL" -> {
                String v = hint != null ? hint : unique + "@example.org";
                field.fill(v);
                return v;
            }
            case "INPUT_NUMBER" -> {
                String v = hint != null ? hint : "1";
                field.fill(v);
                return v;
            }
            case "DATE_PICKER__YEAR_MONTH" -> {
                String v = hint != null ? hint : Year.now() + "-01";
                field.fill(v);
                return v;
            }
            case "YEAR_PICKER" -> {
                // typed like a user; the picker's arrows and grid have their own test
                String v = hint != null ? hint : Year.now().toString();
                field.fill(v);
                return v;
            }
            case "SELECT", "ENTITY_SELECT", "RADIO_GROUP" -> {
                if (hint != null) {
                    field.choose(hint);
                    return hint;
                }
                return field.chooseFirst();
            }
            case "CHECKBOX", "TOGGLE" -> {
                return null; // always has a value (false)
            }
            case "ALERT", "BADGE", "CHIP", "CARD", "STATUS_DOT" -> {
                return null; // display elements show their value, nothing to enter (widgetLibrary.md WG8.1)
            }
            default -> throw new UnsupportedOperationException("the walk-through has no value for element type "
                    + e.type() + " (" + form.code() + "." + e.code() + "): add one to FieldValues");
        }
    }

    /** The unique text of this run (part of every default text). */
    public String unique() {
        return unique;
    }
}
