package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.metamodel.ConfigChild;

/**
 * What every piece has (renderables.md RN2): its row id and its code, filled
 * by the generic loader by name (metamodel.md MM2), and an optional
 * visibility rule (RN3.1), the child {@code visibilityRule}. In step 1a a
 * piece's rule uses the path form only (RN11); the expression form on pieces
 * comes with step 1b ({@link RendererChecks}).
 */
public abstract class AbstractPiece implements IPiece {

    private Long id;
    private String code;
    @ConfigChild
    private VisibilityRule visibilityRule;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public VisibilityRule getVisibilityRule() { return visibilityRule; }
    public void setVisibilityRule(VisibilityRule visibilityRule) { this.visibilityRule = visibilityRule; }
}
