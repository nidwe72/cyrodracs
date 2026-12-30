package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.PlaceHolds;
import sciens.cyrodracs.metamodel.Holds;
import sciens.cyrodracs.metamodel.ConfigKind;

/**
 * The slot {@code content} of a {@link Group} (renderables.md RN14.1, RN14.2,
 * parley P85 A; phase R2A): the single child {@code content}, coded
 * {@code <group>_content}, holding its layout (an {@link VBoxLayout} by
 * default, no row) and its children. See {@link Slot}.
 */
@PlaceHolds(Holds.FIELDS)
@ConfigKind(value = "GroupContent", fieldName = "content")
public class GroupContent extends Slot {

    @Override
    protected ILayout defaultLayout() { return new VBoxLayout(); }

    @Override
    public String suffix() { return "content"; }
}
