package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

/**
 * A node whose pieces come from Java (renderables.md RN2.5, RN6.1; phase
 * 1b-5): the configured kind is itself the IRenderer (P49 A). It names a
 * central expression with the base class {@code RENDERER}
 * ({@code expressionRef}); for each record the render service runs that
 * expression in the renderer pool on an isolated copy of the record
 * ({@link RendererPool}, RN6.2, RN6.4) and renders the pieces it returned.
 *
 * <ul>
 *   <li><b>Spliced</b> (P24 A): it is replaced by what it returns, as if those
 *       pieces were configured in its place; returned inline pieces join the
 *       neighbouring text run, blocks are placed by the layout. It leaves no
 *       node of its own in the Filled tree. Returning nothing leaves no
 *       trace.</li>
 *   <li>In an optional group it counts by what it returns (P35 A: everything
 *       returned is a value); a block it returns there gives an error piece
 *       and a log line (P56 A).</li>
 *   <li>Its visibility rule is checked on the record before the run; a
 *       hidden Injectable does not run (RN2.9).</li>
 *   <li>It returns framework kinds only (RN2.6): an EntityRenderer, an
 *       Injectable, a class of its own or more than the output cap give an
 *       error piece. So do an exception, an overrun of the time limit, the
 *       page budget and the exhausted pool (RN6.4).</li>
 * </ul>
 *
 * In the production registry since phase 3-0 ({@code MetamodelConfiguration.STEP_1B_KINDS}).
 */
@ConfigKind(value = "Injectable", fieldName = "children", collection = true)
public class Injectable extends AbstractPiece implements ISplicedPiece {

    /** The code of the central expression (base class RENDERER) that returns the pieces. */
    @ConfigProperty(required = true, refersTo = ConfigProperty.EXPRESSION)
    private String expressionRef;

    public String getExpressionRef() { return expressionRef; }
    public void setExpressionRef(String expressionRef) { this.expressionRef = expressionRef; }
}
