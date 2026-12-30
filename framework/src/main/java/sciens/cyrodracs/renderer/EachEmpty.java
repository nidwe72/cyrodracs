package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.Holds;
import sciens.cyrodracs.metamodel.ConfigChild;
import sciens.cyrodracs.metamodel.ConfigChildren;
import sciens.cyrodracs.metamodel.ConfigKind;

import java.util.ArrayList;
import java.util.List;

/**
 * The slot {@code empty} of an {@link Each} (renderables.md RN2.4, P34 A,
 * RN14.2; phase 1b-4): what the Each shows when its list draws no item, e.g.
 * {@code Text noTags "no tags"}. A slot kind like Group's GroupTitle (P85 A):
 * the single child {@code empty} of its Each, coded {@code <each>_empty},
 * holding its layout (an {@link HBoxLayout} by default, no row) and its
 * ordered children, rendered on the Each's own record. An empty slot is not
 * stored; an Each without one draws nothing for an empty list. In plain text
 * it gives its words ("no tags", RN7.2); in a label–value row its look wins
 * over "–" (RN14.3, duck 14).
 */
@ConfigKind(value = "EachEmpty", fieldName = "empty")
public class EachEmpty {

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

    /** The layout to use: the stored one, else the default HBoxLayout. */
    public ILayout layoutOrDefault() {
        return layout != null ? layout : new HBoxLayout();
    }
}
