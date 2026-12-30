package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.PlaceHolds;
import sciens.cyrodracs.metamodel.Holds;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.renderer.FormLayout;
import sciens.cyrodracs.renderer.ILayout;
import sciens.cyrodracs.renderer.Slot;

/**
 * The slot {@code content} of a {@link Tab} (renderables.md RN2.8, RN15.16
 * "3-9 built"; phase 3-9): the single child {@code content}, coded
 * {@code <tab>_content}, holding its layout (a {@link FormLayout} by default,
 * no row: it stacks the fields as the form's content does, P103 A) and its
 * pieces: what a form's content holds (Inputs, Tables, Actions, Tabs, renderer
 * pieces).
 */
@PlaceHolds(Holds.FIELDS)
@ConfigKind(value = "TabContent", fieldName = "content")
public class TabContent extends Slot {

    @Override
    protected ILayout defaultLayout() { return new FormLayout(); }

    @Override
    public String suffix() { return "content"; }
}
