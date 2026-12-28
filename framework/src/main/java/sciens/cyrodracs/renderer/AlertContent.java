package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;

/**
 * The slot {@code content} of a {@link Alert} (renderables.md RN14.1, RN14.2,
 * parley P85 A; phase R2A): the single child {@code content}, coded
 * {@code <alert>_content}, holding its layout (an {@link VBoxLayout} by
 * default, no row) and its children. See {@link Slot}.
 */
@ConfigKind(value = "AlertContent", fieldName = "content")
public class AlertContent extends Slot {

    @Override
    protected ILayout defaultLayout() { return new VBoxLayout(); }

    @Override
    public String suffix() { return "content"; }
}
