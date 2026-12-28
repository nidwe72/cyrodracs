package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

/**
 * A picture from a URL field of the record (renderables.md RN2.2, RN14.1,
 * RN14.6, parley P80 A; phase R2B): a leaf and a block.
 *
 * <ul>
 *   <li>{@link #getSource() source}: the path to a field holding the URL
 *       (required). <b>URL check on the server</b> ({@link ImageUrls}): only
 *       {@code https:} URLs and relative paths of the app's own server are
 *       sent; every other form ({@code http:}, {@code data:},
 *       {@code javascript:}, {@code //host}, any other scheme) is refused
 *       before the URL leaves the server: the piece gets no URL, the browser
 *       draws the placeholder ({@code broken_image}), and one log line names
 *       renderer, piece and record.</li>
 *   <li>{@link #getSize() size} icon / small / medium / large (small),
 *       {@link #getShape() shape} square / rounded / circle (square),
 *       {@link #getFit() fit} contain / cover (contain).</li>
 *   <li>{@link #getWhenEmpty() whenEmpty} (source NULL): hide (default, not
 *       drawn) or keepSpace (a neutral grey box of its size).</li>
 *   <li>{@link #getAlt() alt}: the words for screen readers. <b>Open (P99),
 *       built as A provisionally</b>: an Image adds to the plain text only
 *       when its alt text is set by hand; without one, its alt text is the
 *       plain string of the record it was drawn for, which never contains
 *       images without their own alt text (so no loop).</li>
 * </ul>
 */
@ConfigKind(value = "Image", fieldName = "children", collection = true)
public class Image extends AbstractPiece implements IBlockPiece {

    /** The path to the field holding the URL. */
    @ConfigProperty(required = true)
    private String source;
    @ConfigProperty(defaultValue = "small")
    private PictureSize size;
    @ConfigProperty(defaultValue = "square")
    private ImageShape shape;
    @ConfigProperty(defaultValue = "contain")
    private ImageFit fit;
    @ConfigProperty(defaultValue = "hide")
    private ImageWhenEmpty whenEmpty;
    /** Words for screen readers, set by hand; none: the record's plain string (P99 A, provisional). */
    @ConfigProperty
    private String alt;

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public PictureSize getSize() { return size; }
    public void setSize(PictureSize size) { this.size = size; }

    public ImageShape getShape() { return shape; }
    public void setShape(ImageShape shape) { this.shape = shape; }

    public ImageFit getFit() { return fit; }
    public void setFit(ImageFit fit) { this.fit = fit; }

    public ImageWhenEmpty getWhenEmpty() { return whenEmpty; }
    public void setWhenEmpty(ImageWhenEmpty whenEmpty) { this.whenEmpty = whenEmpty; }

    public String getAlt() { return alt; }
    public void setAlt(String alt) { this.alt = alt; }

    public PictureSize sizeOrDefault() { return size == null ? PictureSize.small : size; }
    public ImageShape shapeOrDefault() { return shape == null ? ImageShape.square : shape; }
    public ImageFit fitOrDefault() { return fit == null ? ImageFit.contain : fit; }
    public ImageWhenEmpty whenEmptyOrDefault() { return whenEmpty == null ? ImageWhenEmpty.hide : whenEmpty; }
}
