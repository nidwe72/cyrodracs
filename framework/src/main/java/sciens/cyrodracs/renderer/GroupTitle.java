package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;

/**
 * The slot {@code title} of a {@link Group} (renderables.md RN14.1, RN14.2,
 * parley P85 A; phase R2A): the single child {@code title}, coded
 * {@code <group>_title}, holding its layout (an {@link HBoxLayout} by
 * default, no row) and its children. See {@link Slot}.
 */
@ConfigKind(value = "GroupTitle", fieldName = "title")
public class GroupTitle extends Slot {

    @Override
    protected ILayout defaultLayout() { return new HBoxLayout(); }

    @Override
    public String suffix() { return "title"; }

    /** Word pieces without a role of their own are titles here (RN14.7; phase R2B). */
    @Override
    public TextRole defaultRole() { return TextRole.title; }
}
