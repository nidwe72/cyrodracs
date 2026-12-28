package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What {@link HBoxLayout} and {@link VBoxLayout} share (renderables.md RN4):
 * the spacing between children and the margins around them, named sizes of
 * the theme (P10 A), and the alignment across the direction. The defaults of
 * the alignment differ per layout.
 */
public abstract class BoxLayout implements ILayout {

    private Long id;
    private String code;
    /** Space between children; small by default (decided while building 1b-2). */
    @ConfigProperty(defaultValue = "small")
    private SpacingSize spacing;
    /** Space around the children (Qt's contentsMargins); none by default. */
    @ConfigProperty(defaultValue = "none")
    private SpacingSize margins;
    /** Across the direction; null: the layout's default ({@link #defaultAlignment()}). */
    @ConfigProperty
    private Alignment alignment;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public SpacingSize getSpacing() { return spacing; }
    public void setSpacing(SpacingSize spacing) { this.spacing = spacing; }

    public SpacingSize getMargins() { return margins; }
    public void setMargins(SpacingSize margins) { this.margins = margins; }

    public Alignment getAlignment() { return alignment; }
    public void setAlignment(Alignment alignment) { this.alignment = alignment; }

    /** The alignment when none is stored. */
    protected abstract Alignment defaultAlignment();

    @Override
    public Map<String, Object> toJson() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", getClass().getAnnotation(ConfigKind.class).value());
        out.put("spacing", (spacing == null ? SpacingSize.small : spacing).name());
        out.put("margins", (margins == null ? SpacingSize.none : margins).name());
        out.put("alignment", (alignment == null ? defaultAlignment() : alignment).name());
        return out;
    }
}
