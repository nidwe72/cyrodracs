package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

/**
 * The one leaf for every action (renderables.md RN2.8, RN10, RN15.16 "3-7
 * built"; parley P20 A, P97 A; phase 3-7), as Qt's QAction: what it does
 * ({@link #getType() type}, a framework action), an optional
 * {@link #getLabel() label} (else the action's own word) and an optional
 * {@link #getStyle() style}. Drawn as a button by the form view; one button
 * path for every action of a form.
 *
 * <p><b>Where Actions come from.</b> A form's actions slot is filled by the
 * framework from the form's flags Save (on by default) and Delete (off by
 * default, P97 A): {@link FrameworkActions}; nothing is stored in the slot
 * (P141 A). A stored Action is a form piece ({@link IFormPiece}): it may
 * stand where the form view draws fields (the content slot, a Group's
 * content, a Box there) and is drawn there as a button, whatever the flags
 * say. Elsewhere (a renderer, a title, an Alert) the checker warns
 * {@code FIELD_OUTSIDE_CONTENT} and the tree editor refuses it
 * ({@code STRUCTURE_RULE}). The designer does not offer it in its Pieces
 * tab yet (formDesigner.md, FD41 open).
 *
 * <p>Not yet (P120 A: each gets its type row with the phase that first draws
 * it): the icon, the tooltip, an enabled rule with a reason, a visibility
 * rule and a confirmation of its own (Delete always asks).
 */
@ConfigKind(value = "Action", fieldName = "children", collection = true)
public class Action implements IFormPiece {

    private Long id;
    private String code;
    @ConfigProperty(required = true)
    private ActionType type;
    private Long typeNodeId;
    /** The button's word; null: the action's own ("Save", "Delete"). */
    @ConfigProperty
    private String label;
    private Long labelNodeId;
    /** The button's look; null: the action's own (Save primary, Delete destructive). */
    @ConfigProperty
    private ActionStyle style;
    private Long styleNodeId;

    public Action() {}

    /** A framework action that is not stored (no id): the actions slot filled from the flags. */
    public Action(String code, ActionType type, ActionStyle style) {
        this.code = code;
        this.type = type;
        this.style = style;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public ActionType getType() { return type; }
    public void setType(ActionType type) { this.type = type; }
    public Long getTypeNodeId() { return typeNodeId; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }
    public Long getLabelNodeId() { return labelNodeId; }

    public ActionStyle getStyle() { return style; }
    public void setStyle(ActionStyle style) { this.style = style; }
    public Long getStyleNodeId() { return styleNodeId; }

    /** The style drawn: the stored one, else the action's own. */
    public ActionStyle styleOrDefault() {
        if (style != null) return style;
        return type == ActionType.DELETE ? ActionStyle.DESTRUCTIVE : type == ActionType.SAVE ? ActionStyle.PRIMARY
                : ActionStyle.NORMAL;
    }
}
