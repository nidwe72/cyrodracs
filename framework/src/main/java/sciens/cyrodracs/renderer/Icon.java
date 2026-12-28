package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

/**
 * A picture from the framework's icon list (renderables.md RN2.2, RN14.1,
 * RN14.8, parley P79 A; phase R2B): a leaf and a block (never inside a text
 * run, RN2.9).
 *
 * <ul>
 *   <li>{@link #getIcon() icon}: a name of {@link IconNames} (required; the
 *       loader and the checker refuse another name, {@code UNKNOWN_ICON}; the
 *       render service draws an error piece for it).</li>
 *   <li>{@link #getAlt() alt}: none by default, so the icon is decorative and
 *       gives nothing in plain text (RN7.2); with alt text it gives that.</li>
 *   <li>{@link #getTone() tone}: none (the text colour); with a tone the icon
 *       is drawn in the tone's fill colour.</li>
 *   <li>{@link #getSize() size}: {@code icon} (24 px) by default.</li>
 * </ul>
 *
 * A value-driven icon is a Java piece (P5 C): {@code RendererInjectable}'s
 * helper {@code icon("business")}; an icon from Java is always decorative
 * (duck 15).
 */
@ConfigKind(value = "Icon", fieldName = "children", collection = true)
public class Icon extends AbstractPiece implements IBlockPiece {

    @ConfigProperty(required = true, valueSet = IconNames.VALUE_SET_NAME)
    private String icon;
    /** The words for screen readers and plain text; none: decorative. */
    @ConfigProperty
    private String alt;
    /** The colour role; none: the text colour (P76 A). */
    @ConfigProperty
    private DisplayTone tone;
    @ConfigProperty(defaultValue = "icon")
    private PictureSize size;

    public String getIcon() { return icon; }
    public void setIcon(String icon) { this.icon = icon; }

    public String getAlt() { return alt; }
    public void setAlt(String alt) { this.alt = alt; }

    public DisplayTone getTone() { return tone; }
    public void setTone(DisplayTone tone) { this.tone = tone; }

    public PictureSize getSize() { return size; }
    public void setSize(PictureSize size) { this.size = size; }

    /** The size to draw: {@code icon} when none is stored. */
    public PictureSize sizeOrDefault() {
        return size == null ? PictureSize.icon : size;
    }
}
