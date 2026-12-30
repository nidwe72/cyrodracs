package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

import java.util.Map;

/**
 * Children side by side (renderables.md RN4; phase 1b-2), as Qt's QHBoxLayout:
 * spacing, margins, alignment (default center: a badge sits in the middle of
 * the line beside its text), wrap (ignored in a cell, P40). The default layout
 * of the EntityRenderer (RN1) and of a Box without a layout node.
 */
@ConfigKind(value = "HBoxLayout", fieldName = "layout")
public class HBoxLayout extends BoxLayout {

    /** Wrap onto further lines when the children do not fit; never in a cell. */
    @ConfigProperty(defaultValue = "false")
    private Boolean wrap;

    /**
     * Keep the children side by side on a compact container too (renderables.md
     * RN4, P11 A; phase 3-9): off by default, so the layout stacks its
     * children (as a VBoxLayout) below 600 px of its container's width.
     */
    @ConfigProperty(defaultValue = "false")
    private Boolean keepInOneLine;

    public Boolean getWrap() { return wrap; }
    public Boolean getKeepInOneLine() { return keepInOneLine; }
    public void setKeepInOneLine(Boolean keepInOneLine) { this.keepInOneLine = keepInOneLine; }
    public void setWrap(Boolean wrap) { this.wrap = wrap; }

    @Override
    protected Alignment defaultAlignment() { return Alignment.center; }

    @Override
    public Map<String, Object> toJson() {
        Map<String, Object> out = super.toJson();
        out.put("wrap", Boolean.TRUE.equals(wrap));
        if (Boolean.TRUE.equals(keepInOneLine)) out.put("keepInOneLine", true);
        return out;
    }
}
