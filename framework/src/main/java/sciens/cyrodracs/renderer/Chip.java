package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;

/**
 * One rounded chip outlined in its tone (renderables.md RN2.2; phase 1b-1). A
 * list of chips is an Each of Chip (step 1b-4). Drawn by the web library like
 * one chip of today's form display element CHIP.
 */
@ConfigKind(value = "Chip", fieldName = "children", collection = true)
public class Chip extends DisplayPiece {
}
