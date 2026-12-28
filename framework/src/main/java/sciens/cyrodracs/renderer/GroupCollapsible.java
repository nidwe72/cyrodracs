package sciens.cyrodracs.renderer;

/**
 * Whether a {@link Group} folds (renderables.md RN2.8, RN14.1, parley P34 A;
 * phase R2A): {@code no} (the default), {@code open} or {@code closed}. It
 * needs a title (checker {@code COLLAPSIBLE_WITHOUT_TITLE}); collapsed is not
 * hidden: the content is filled and gives its plain text. Ignored in a cell
 * and in plain text (the Group melts, RN14.4).
 */
public enum GroupCollapsible {
    no, open, closed
}
