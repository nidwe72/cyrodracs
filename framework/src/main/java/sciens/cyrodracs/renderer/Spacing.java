package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

/**
 * A fixed gap (renderables.md RN2.3, Qt's {@code addSpacing}; phase 1b-2), a
 * named size of the theme (P10 A), in the parent layout's direction; added to
 * the layout's own spacing. Gives nothing in plain text.
 */
@ConfigKind(value = "Spacing", fieldName = "children", collection = true)
public class Spacing extends AbstractPiece implements IBlockPiece {

    @ConfigProperty(defaultValue = "medium")
    private SpacingSize size;

    public SpacingSize getSize() { return size; }
    public void setSize(SpacingSize size) { this.size = size; }
}
