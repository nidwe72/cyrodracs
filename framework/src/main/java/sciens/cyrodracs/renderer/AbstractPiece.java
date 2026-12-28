package sciens.cyrodracs.renderer;

/**
 * What every piece has (renderables.md RN2): its row id and its code, filled
 * by the generic loader by name (metamodel.md MM2).
 */
public abstract class AbstractPiece implements IPiece {

    private Long id;
    private String code;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
}
