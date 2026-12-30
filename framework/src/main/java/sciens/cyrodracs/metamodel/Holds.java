package sciens.cyrodracs.metamodel;

/**
 * What a place holds (formDesigner.md DS3.8; phase D2a, item a2): the value of
 * a {@code children} relation's {@link ConfigChildren#holds()} or a slot
 * kind's {@link PlaceHolds}. It is written into the descriptors (lower case:
 * {@code "holds": "fields"}) and sent by {@code configKinds}; the structure
 * rule, BUG-place's chain check, the loader and the checker read it through
 * {@code sciens.cyrodracs.form.Places}.
 */
public enum Holds {
    /** No rule: the relation holds no pieces (a layout, a rule, a list of values). */
    NONE,
    /** Form pieces: Inputs, Tables, FormRefs, Groups, Boxes, Tabs, Wizards and display pieces (FormContent, GroupContent, Box, TabContent, StepContent). */
    FIELDS,
    /** Actions only, of the types in {@link ConfigChildren#actionTypes()} (TableActions, TableRowActions). */
    ACTIONS,
    /** Display pieces only (Text, Field, Icon …): no field is drawn there (a title, an Alert, a table's footer). */
    DISPLAY,
    /** Tabs only (the children of a Tabs). */
    TABS,
    /** Steps only (the children of a Wizard). */
    STEPS;

    /** The word in the descriptors ({@code fields}, {@code actions} …), null for {@link #NONE}. */
    public String word() { return this == NONE ? null : name().toLowerCase(java.util.Locale.ROOT); }
}
