package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;

/**
 * One value by path with a format (renderables.md RN2.1): {@code price},
 * {@code company.name}. A value piece of an {@link OptionalGroup} (RN2.3).
 * Its type row usually sits in the relation {@code children} (metamodel.md MM4).
 */
@ConfigKind(value = "Field", fieldName = "children", collection = true)
public class Field extends FormattedPiece {
}
