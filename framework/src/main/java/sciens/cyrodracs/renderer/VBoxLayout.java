package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;

/**
 * Children one below the other (renderables.md RN4; phase 1b-2), as Qt's
 * QVBoxLayout: spacing, margins, alignment (default start). In a cell every
 * layout gives one line (RN4): the web library draws a VBox there side by
 * side; the plain string joins its children like any layout (RN7.2).
 */
@ConfigKind(value = "VBoxLayout", fieldName = "layout")
public class VBoxLayout extends BoxLayout {

    @Override
    protected Alignment defaultAlignment() { return Alignment.start; }
}
