package sciens.cyrodracs.renderer;

/**
 * The look of a {@link Group} (renderables.md RN2.8, RN14.1, parley P21 A;
 * phase R2A): {@code card} (an outlined surface, the default; the only frame
 * that draws a tone strip), {@code line} (a rule under the title) or
 * {@code none} (title and content only). Drawn only in context page; in a
 * cell and in plain text a Group melts (RN14.4).
 */
public enum GroupFrame {
    card, line, none
}
