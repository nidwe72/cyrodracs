package sciens.cyrodracs.appconfig;

/**
 * One choice of a property that names a form, a list or a renderer
 * (formDesigner.md DS3.6, DS4.9, DS4.10, DS4.21; FD84 A, FD87 D; phase D4a):
 * an answer row of the query {@code configChoiceList}.
 *
 * @param code    the code to pick
 * @param offered false: shown greyed, not to be picked (a wizard form as a row
 *                form or inline forms, a form that would show itself)
 * @param note    for a form: why it is not offered, or what an offered inline
 *                form brings ("link contact · its table employees is left out");
 *                null when there is nothing to say
 * @param hint    for a list or renderer (FD87 D): what its filter depends on and
 *                where it is used, in grey ("no filter", "Java filter",
 *                "reads eventForm", "used by partOf in contactForm"); null for forms
 */
public record ConfigChoice(String code, boolean offered, String note, String hint) {}
