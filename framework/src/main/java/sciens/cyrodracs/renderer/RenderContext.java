package sciens.cyrodracs.renderer;

/**
 * Where a renderer is drawn (renderables.md RN4, parley P27 A, P40 A). Set by
 * the calling service: list and table cells ({@code GridDataService},
 * {@code ViewDataService}) render in {@link #CELL}; selects, titles and
 * breadcrumbs ({@code EntitySelectService}) in {@link #PLAIN}; cards and
 * previews in {@link #PAGE}. Step 3 adds {@code FORM}.
 */
public enum RenderContext {
    /**
     * A list or table cell: one line, nothing wraps (a long cell ends in "…"
     * in the browser). The render service turns line breaks inside a text run
     * into one blank, so the cell's text and its plain string are one line.
     */
    CELL,
    /** A plain-text place (RN7.2): a select entry, a title, a breadcrumb; the text as the pieces give it. */
    PLAIN,
    /**
     * A place with room (RN4, RN14.4; phase 1b-2, where a VBoxLayout is first
     * drawn as configured): a card, a detail view, the renderer playground,
     * the editor preview. The text as the pieces give it; the browser draws
     * every layout as configured. The only context where Group and Alert
     * draw frame, title and box and a Separator is drawn; in CELL and PLAIN they
     * melt (phase R2A, RN14.4).
     */
    PAGE
}
