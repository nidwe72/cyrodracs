package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.metamodel.ConfigChild;

/**
 * What every piece has (renderables.md RN2): its row id and its code, filled
 * by the generic loader by name (metamodel.md MM2), and an optional
 * visibility rule (RN3.1), the child {@code visibilityRule}. In step 1a a
 * piece's rule uses the path form only (RN11); the expression form on pieces
 * comes with step 1b ({@link RendererChecks}). Since phase 1b-2 a piece may
 * have hints for its parent's layout, the child {@code hints} (RN14.2); the
 * relation is left out of the descriptors while {@link LayoutHints} is not
 * registered (metamodel.md MM3).
 */
public abstract class AbstractPiece implements IPiece {

    private Long id;
    private String code;
    @ConfigChild
    private VisibilityRule visibilityRule;
    /** Hints for the parent's layout (RN4, RN14.2; phase 1b-2), the single child {@code hints}. */
    @ConfigChild(allowed = ILayoutHints.class)
    private ILayoutHints hints;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public VisibilityRule getVisibilityRule() { return visibilityRule; }
    public void setVisibilityRule(VisibilityRule visibilityRule) { this.visibilityRule = visibilityRule; }

    public ILayoutHints getHints() { return hints; }
    public void setHints(ILayoutHints hints) { this.hints = hints; }
}
