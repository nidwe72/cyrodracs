package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

/**
 * Draws the record at a path with a named renderer (renderables.md RN2.4,
 * RN2.9; phase 1b-3): {@code Ref partOf → contactName}. The renderer must be
 * named, because an entity type may have several; the checker requires its
 * entity type to equal the path's target type ({@code REF_WRONG_TYPE}).
 *
 * <ul>
 *   <li><b>Spliced</b> (P24 A, P36 A): the Ref is replaced by the target
 *       renderer's <i>children</i>, rendered for the related record; the
 *       target root's layout has no effect (the checker warns when it is not
 *       the default, {@code REF_ROOT_LAYOUT}). Inline pieces of the target
 *       join the outer text run: {@code name " (" Ref partOf→contactName ")"}
 *       reads "Chess Club Graz (Austrian Chess Federation)"; blocks stay
 *       blocks.</li>
 *   <li>A NULL reference (or a NULL on the way of a dotted path) gives
 *       nothing: no trace, as a block that is not drawn. The "–" of an empty
 *       label–value row comes with the FormLayout (R2B).</li>
 *   <li>Its visibility rule is checked on the <i>outer</i> record before
 *       splicing; the rules inside the target run on the target record.</li>
 *   <li>Cycles (RN12): the checker warns on a renderer cycle
 *       ({@code REF_CYCLE}); at render time a depth limit
 *       ({@link RenderService#MAX_REF_DEPTH}) and the (renderer, record) pairs
 *       visited along the current Ref path guard every chain; a hit gives an
 *       error piece and a log line.</li>
 *   <li>Hints on a Ref (P88 A, RN14.3) take effect only where its parent cuts
 *       runs into rows or cells (FormLayout, GridLayout: R2A/R2B): there the
 *       Ref is one row or cell, whatever it returns. In a box layout they are
 *       ignored (the checker says so, {@code IGNORED_HINT}).</li>
 * </ul>
 *
 * The related records are gathered for many rows at once before rendering
 * by {@link RenderCollector} (RN6.4).
 */
@ConfigKind(value = "Ref", fieldName = "children", collection = true)
public class Ref extends AbstractPiece implements ISplicedPiece {

    /** The path to the related record ({@code partOf}, {@code series.organiser}). */
    @ConfigProperty(required = true)
    private String path;
    /** The code of the renderer that draws the related record. */
    @ConfigProperty(required = true, refersTo = ConfigProperty.RENDERER)
    private String renderer;

    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }

    public String getRenderer() { return renderer; }
    public void setRenderer(String renderer) { this.renderer = renderer; }
}
