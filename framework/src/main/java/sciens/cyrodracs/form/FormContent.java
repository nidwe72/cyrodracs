package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.Holds;
import sciens.cyrodracs.metamodel.ConfigChild;
import sciens.cyrodracs.metamodel.ConfigChildren;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.renderer.FormLayout;
import sciens.cyrodracs.renderer.ILayout;
import sciens.cyrodracs.renderer.IPiece;

import java.util.ArrayList;
import java.util.List;

/**
 * The slot {@code content} of a form (renderables.md RN15.2, RN15.3; phase
 * 3-0): the single child {@code content}, coded {@code <form>_content}. It
 * holds the form's {@link Input}s and {@link Table}s and, from steps 1b and
 * 2, any renderer piece (drawn in forms from phase 3-6: until then the
 * checker warns {@code NOT_DRAWN_YET}), in an ordered relation; its layout
 * is a {@link FormLayout} by default (no row), which stacks the fields in a
 * form (P103 A). Not a {@code Slot}: a renderer's slots hold renderer pieces
 * only, this one holds form pieces too.
 */
@ConfigKind(value = "FormContent", fieldName = "content")
public class FormContent {

    private Long id;
    private String code;
    @ConfigChild(allowed = ILayout.class)
    private ILayout layout;
    @ConfigChildren(allowed = {IFormPiece.class, IPiece.class}, ordered = true, holds = Holds.FIELDS)
    private List<Object> children = new ArrayList<>();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public ILayout getLayout() { return layout; }
    public void setLayout(ILayout layout) { this.layout = layout; }

    public List<Object> getChildren() { return children; }
    public void setChildren(List<Object> children) { this.children = children; }

    /** The layout to use: the stored one, else a FormLayout with default settings (no row). */
    public ILayout layoutOrDefault() {
        return layout != null ? layout : new FormLayout();
    }

    /** The code suffix: the slot is coded {@code <form>_content}. */
    public String suffix() { return "content"; }
}
