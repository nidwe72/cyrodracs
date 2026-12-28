package sciens.cyrodracs.renderer;

/**
 * Where a renderer is drawn (renderables.md RN4, parley P27 A, P40 A). Set by
 * the calling service: list and table cells ({@code GridDataService},
 * {@code ViewDataService}) render in {@link #CELL}; selects, titles and
 * breadcrumbs ({@code EntitySelectService}) in {@link #PLAIN}. Step 3 adds
 * {@code FORM}.
 */
public enum RenderContext {
    /**
     * A list or table cell: one line, nothing wraps (a long cell ends in "…"
     * in the browser). The render service turns line breaks inside a text run
     * into one blank, so the cell's text and its plain string are one line.
     */
    CELL,
    /** A plain-text place (RN7.2): a select entry, a title, a breadcrumb; the text as the pieces give it. */
    PLAIN
}
