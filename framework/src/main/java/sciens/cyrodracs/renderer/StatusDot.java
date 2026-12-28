package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;

/**
 * A coloured dot with its word (renderables.md RN2.2; phase 1b-1), always
 * shown with the word for colour-blind readers: without words the dot is not
 * drawn either. Drawn by the web library like today's form display element
 * STATUS_DOT.
 */
@ConfigKind(value = "StatusDot", fieldName = "children", collection = true)
public class StatusDot extends DisplayPiece {
}
