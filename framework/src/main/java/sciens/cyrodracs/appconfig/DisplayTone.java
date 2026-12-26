package sciens.cyrodracs.appconfig;

/**
 * The tone of a display element (ALERT, BADGE, CHIP, CARD, STATUS_DOT;
 * `widgetLibrary.md` WG8.1, WG9.3): which colour role of the design tokens
 * the web library draws it in. No tone = NEUTRAL.
 */
public enum DisplayTone {
    NEUTRAL,
    PRIMARY,
    SUCCESS,
    WARNING,
    ERROR
}
