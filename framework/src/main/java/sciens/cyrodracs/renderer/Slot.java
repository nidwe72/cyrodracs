package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.Holds;
import sciens.cyrodracs.metamodel.ConfigChild;
import sciens.cyrodracs.metamodel.ConfigChildren;
import sciens.cyrodracs.metamodel.ConfigKind;

import java.util.ArrayList;
import java.util.List;

/**
 * A slot of a composite (renderables.md RN2.8, RN14.2, parley P16 A, P85 A;
 * phase R2A): an implicit Box, stored as a kind of its own per slot
 * ({@link GroupTitle}, {@link GroupContent}, {@link AlertTitle},
 * {@link AlertContent}), the single child of its composite (no position),
 * coded {@code <owner>_title} / {@code <owner>_content}. It holds one layout
 * node (none stored: the slot's default, {@link #defaultLayout()}: an
 * HBoxLayout for a title, a VBoxLayout for a content) and its ordered
 * children, any piece. It has no hints. An empty slot is not stored; a slot
 * whose children draw nothing is not drawn.
 */
public abstract class Slot {

    private Long id;
    private String code;
    @ConfigChild(allowed = ILayout.class)
    private ILayout layout;
    @ConfigChildren(allowed = IPiece.class, ordered = true, holds = Holds.DISPLAY)
    private List<IPiece> children = new ArrayList<>();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public ILayout getLayout() { return layout; }
    public void setLayout(ILayout layout) { this.layout = layout; }

    public List<IPiece> getChildren() { return children; }
    public void setChildren(List<IPiece> children) { this.children = children; }

    /** The slot's default layout with default settings (no row, RN14.2). */
    protected abstract ILayout defaultLayout();

    /** The layout to use: the stored one, else {@link #defaultLayout()}. */
    public ILayout layoutOrDefault() {
        return layout != null ? layout : defaultLayout();
    }

    /** The slot's kind name (its {@link ConfigKind} code). */
    public String kind() {
        return getClass().getAnnotation(ConfigKind.class).value();
    }

    /**
     * The text role of the slot's word pieces that have none of their own
     * (renderables.md RN14.7, P82 A; phase R2B): title in a title slot, body
     * elsewhere (precedence piece › slot › body).
     */
    public TextRole defaultRole() {
        return TextRole.body;
    }

    /** The code suffix of this slot ({@code title} or {@code content}): its code is {@code <owner>_<suffix>}. */
    public abstract String suffix();
}
