package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

/**
 * Signs only, never translated (renderables.md RN2.1): {@code " · "},
 * {@code " – "}. Stored as written, blanks included (metamodel.md MM4). Not a
 * value piece: Literals never keep an {@link OptionalGroup} alive (RN2.3).
 */
@ConfigKind(value = "Literal", fieldName = "children", collection = true)
public class Literal extends AbstractPiece implements IInlinePiece {

    @ConfigProperty(required = true)
    private String value;

    public String getValue() { return value; }
    public void setValue(String value) { this.value = value; }
}
