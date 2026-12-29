package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.ConfigKind;

/**
 * The slot {@code actions} of a form (renderables.md RN15.2; phase 3-0): the
 * single child {@code actions}, coded {@code <form>_actions}: the form's buttons, filled by the framework from the form's flags (Save today; the Save and Delete flags and the Action leaf come with phase 3-7, P97 A, P120 A). Nothing is
 * stored in it in the storage part, so it has no children yet.
 */
@ConfigKind(value = "FormActions", fieldName = "actions")
public class FormActions {

    private Long id;
    private String code;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
}
