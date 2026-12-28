package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;

/**
 * A word on a small filled box in its tone (renderables.md RN2.2; phase
 * 1b-1): the running example's Badge "free", tone SUCCESS. Drawn by the web
 * library like today's form display element BADGE.
 */
@ConfigKind(value = "Badge", fieldName = "children", collection = true)
public class Badge extends DisplayPiece {
}
