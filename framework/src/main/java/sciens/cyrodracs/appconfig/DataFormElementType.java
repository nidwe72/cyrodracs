package sciens.cyrodracs.appconfig;

/**
 * The configurable element types of a form (`widgetLibrary.md` WG8.2):
 * stored in the configuration, listed in the config editor and walked by
 * the testkit. Code-only widgets of the web library are not here.
 */
public enum DataFormElementType {
    INPUT_STRING,
    INPUT_NUMBER,
    INPUT_EMAIL,
    INPUT_PASSWORD,
    TEXTAREA,
    SELECT,
    MULTI_SELECT,
    CHECKBOX_GROUP,
    RADIO_GROUP,
    CHECKBOX,
    TOGGLE,
    DATE_PICKER,
    TIME_PICKER,
    DATE_TIME_PICKER,
    DATE_RANGE_PICKER,
    SLIDER,
    RATING,
    DATE_PICKER__YEAR_MONTH,
    YEAR_PICKER,
    ENTITY_SELECT,
    GRID,
    // Display widgets (`widgetLibrary.md` WG8.1, phase WB6): show the bound
    // value and never write it, their colour role is the element's DisplayTone.
    ALERT,
    BADGE,
    CHIP,
    CARD,
    STATUS_DOT;

    /**
     * A display type: the element shows its value and is never written
     * (whatever its Editable says). Not a getter, so it stays out of the
     * GraphQL schema.
     */
    public boolean display() {
        return this == ALERT || this == BADGE || this == CHIP || this == CARD || this == STATUS_DOT;
    }
}
