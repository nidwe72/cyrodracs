package sciens.cyrodracs.renderer;

/**
 * How a display leaf appears in the plain string (renderables.md RN2.2,
 * RN7.2): as its words after the visible separator (the default) or left out.
 */
public enum InPlain {
    /** Its words, after the separator {@code " · "} (RN7.2). */
    words,
    /** Nothing: the leaf is drawn, but the plain string leaves it out. */
    leftOut
}
