package sciens.cyrodracs.form;

/**
 * How many children a {@link FormRef} holds (renderables.md RN10, RN15.16
 * "3-10 built"; parley P33 A, P135 A; phase 3-10): {@code one} child form
 * (no list, no counter; allowed only where the link on the child is unique)
 * or {@code many} (the default: "+ Add" and a remove mark per child, checked
 * against {@code min} and {@code max}).
 */
public enum FormRefRepeat {
    one, many
}
