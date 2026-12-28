package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;

/**
 * A spacer that takes the free space (renderables.md RN2.3, Qt's
 * {@code addStretch}; phase 1b-2): pushes the pieces after it to the end. Its
 * share is its hints' stretch factor, 1 without one. Gives nothing in plain
 * text; a tree of one text run and spacers sends no tree (RN8, R16 B).
 */
@ConfigKind(value = "Stretch", fieldName = "children", collection = true)
public class Stretch extends AbstractPiece implements IBlockPiece {
}
