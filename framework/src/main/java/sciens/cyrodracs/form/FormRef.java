package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;
import sciens.cyrodracs.renderer.AbstractPiece;
import sciens.cyrodracs.renderer.IBlockPiece;

import java.util.ArrayList;
import java.util.List;

/**
 * One form inside another (renderables.md RN10, RN15.16 "3-10 built"; parley
 * P33 A, P44 A, P135 A; phase 3-10, V0080): a leaf that names the embedded
 * {@link #getForm() form} (a Form, {@code refersTo = form}), the
 * {@link #getLink() link} (the field of the child's entity that points to the
 * outer record, as a Table's {@code parentReference}) and how many children it
 * holds ({@link FormRefRepeat}: one or many, with {@code min} and {@code max}).
 * Each child is drawn as an inline copy of the embedded form without its own
 * actions, message or title; the Input bound to the link is not drawn (the
 * server sets it). New, changed and removed children are held in the browser
 * and saved with the outer form in one transaction, parent first.
 *
 * <ul>
 *   <li>A form piece ({@link IFormPiece}): it stands where fields stand (the
 *       content slot, a Group's content, a Box there, a Tab's content); like
 *       an Input or a Table its code is unique in the whole form (P92). The
 *       form loader turns it into a derived element of type {@code GRID}
 *       with {@link sciens.cyrodracs.appconfig.DataFormElement#isFormRef()}
 *       (the row form is {@code form}, the parent reference is {@code link}),
 *       so the services treat its children as a table's rows (rows by the
 *       link, pending rows, the visibility rule).</li>
 *   <li>An embedded form draws its Inputs and display pieces only: a Table or
 *       a FormRef inside it is left out (checker {@code FORM_REF_LEFT_OUT}).
 *       A form must not embed itself, directly or through a chain of
 *       FormRefs: the build reports {@code FORM_EMBEDS_ITSELF}, so the server
 *       refuses an insert, a move or a property change that would close
 *       such a cycle.</li>
 *   <li>A hidden FormRef (its rule or a container's rule says hidden) keeps
 *       its children untouched: nothing of it is saved, nothing deleted.</li>
 *   <li>The model fits a later switch from a Table (the designer's decisions FD42,
 *       FD43): a Table's row form becomes {@code form}, its parent reference
 *       {@code link}; columns, slots, provider and flags go.</li>
 * </ul>
 */
@ConfigKind(value = "FormRef", fieldName = "children", collection = true)
public class FormRef extends AbstractPiece implements IFormPiece, IBlockPiece {

    /** The embedded form (its code). */
    @ConfigProperty(required = true, refersTo = ConfigProperty.FORM)
    private String form;
    private Long formNodeId;
    /** The field of the child's entity that points to the outer record (the reverse path). */
    @ConfigProperty(required = true)
    private String link;
    private Long linkNodeId;
    /** One child or many (the default). */
    @ConfigProperty(defaultValue = "many")
    private FormRefRepeat repeat;
    private Long repeatNodeId;
    /** At least this many children at Save (default 0); with {@code one} and min 1 the child form is always there. */
    @ConfigProperty(defaultValue = "0")
    private Integer min;
    private Long minNodeId;
    /** At most this many children; null: no limit ("+ Add" is off at the limit). */
    @ConfigProperty
    private Integer max;
    private Long maxNodeId;
    /** The word above the children; null: the code (P96). */
    @ConfigProperty
    private String label;
    private Long labelNodeId;
    /** Off: the children are shown read-only, without "+ Add" and remove. On by default. */
    @ConfigProperty(defaultValue = "true")
    private Boolean editable;
    private Long editableNodeId;
    /** The fields whose change re-evaluates the FormRef's rule (as a Table's); a list. */
    @ConfigProperty
    private List<String> reloadOnChangeOf = new ArrayList<>();

    public String getForm() { return form; }
    public void setForm(String form) { this.form = form; }
    public Long getFormNodeId() { return formNodeId; }

    public String getLink() { return link; }
    public void setLink(String link) { this.link = link; }
    public Long getLinkNodeId() { return linkNodeId; }

    public FormRefRepeat getRepeat() { return repeat; }
    public void setRepeat(FormRefRepeat repeat) { this.repeat = repeat; }
    public Long getRepeatNodeId() { return repeatNodeId; }

    public Integer getMin() { return min; }
    public void setMin(Integer min) { this.min = min; }
    public Long getMinNodeId() { return minNodeId; }

    public Integer getMax() { return max; }
    public void setMax(Integer max) { this.max = max; }
    public Long getMaxNodeId() { return maxNodeId; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    public Long getLabelNodeId() { return labelNodeId; }

    public Boolean getEditable() { return editable; }
    public void setEditable(Boolean editable) { this.editable = editable; }
    public Long getEditableNodeId() { return editableNodeId; }

    public List<String> getReloadOnChangeOf() { return reloadOnChangeOf; }
    public void setReloadOnChangeOf(List<String> reloadOnChangeOf) { this.reloadOnChangeOf = reloadOnChangeOf; }

    /** True for one child ({@link FormRefRepeat#one}); many is the default. */
    public boolean one() { return repeat == FormRefRepeat.one; }

    /** The lower limit: {@code min}, 0 when unset or negative. */
    public int minOrZero() { return min == null || min < 0 ? 0 : min; }

    /** The upper limit: {@code max}; with {@code one} at most 1; null: none. */
    public Integer maxOrNull() {
        if (one()) return max == null ? 1 : Math.min(1, max);
        return max;
    }

    /** Editable unless switched off. */
    public boolean editableOrDefault() { return !Boolean.FALSE.equals(editable); }
}
