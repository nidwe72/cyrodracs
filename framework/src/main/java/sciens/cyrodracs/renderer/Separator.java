package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

/**
 * A line across its parent layout (renderables.md RN2.8, RN14.1, RN14.5,
 * parley P81 A; phase R2A): horizontal in a VBoxLayout, vertical in an
 * HBoxLayout (the render service sends the {@code direction}); in a
 * GridLayout it spans the whole grid row. Thickness and colour come from the
 * theme; {@link #getSpacing() spacing} is a named size around the line.
 *
 * <p>It <b>tidies itself</b> (RN14.5): once visibility and emptiness are
 * known, a Separator at the start or end of its container and the second of
 * two that meet are dropped, whatever made the pieces between them vanish
 * (a rule, an empty Alert, an Each that draws nothing, an optional group, a
 * spliced piece that returns nothing). It is not drawn in a cell (a cell is
 * one line) and gives nothing in plain text (RN7.2).
 */
@ConfigKind(value = "Separator", fieldName = "children", collection = true)
public class Separator extends AbstractPiece implements IBlockPiece {

    /** Space before and after the line; none by default. */
    @ConfigProperty
    private SpacingSize spacing;

    public SpacingSize getSpacing() { return spacing; }
    public void setSpacing(SpacingSize spacing) { this.spacing = spacing; }
}
