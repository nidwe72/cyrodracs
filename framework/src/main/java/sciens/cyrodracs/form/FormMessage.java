package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.ConfigKind;

/**
 * The slot {@code message} of a form (renderables.md RN15.2; phase 3-0): the
 * single child {@code message}, coded {@code <form>_message}: the form's message (a save error, a hint), filled by the framework. Nothing is
 * stored in it in the storage part, so it has no children yet.
 */
@ConfigKind(value = "FormMessage", fieldName = "message")
public class FormMessage {

    private Long id;
    private String code;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
}
