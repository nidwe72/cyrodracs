package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.renderer.HBoxLayout;
import sciens.cyrodracs.renderer.ILayout;
import sciens.cyrodracs.renderer.Slot;
import sciens.cyrodracs.renderer.TextRole;

/**
 * The slot {@code title} of a form (renderables.md RN15.2, RN15.5, parley
 * P104 A; phase 3-0): the single child {@code title}, coded
 * {@code <form>_title}, holding its layout (an HBoxLayout by default, no row)
 * and its pieces. Empty by default: the form's label serves the stack path
 * and the tooltip, as today; the storage part stores no title.
 */
@ConfigKind(value = "FormTitle", fieldName = "title")
public class FormTitle extends Slot {

    @Override
    protected ILayout defaultLayout() { return new HBoxLayout(); }

    @Override
    public String suffix() { return "title"; }

    @Override
    public TextRole defaultRole() { return TextRole.title; }
}
