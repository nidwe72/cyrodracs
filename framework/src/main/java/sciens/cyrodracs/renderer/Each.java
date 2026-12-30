package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.TableColumn;
import sciens.cyrodracs.metamodel.ConfigChild;
import sciens.cyrodracs.metamodel.ConfigChildren;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws every item of a list with a named item renderer (renderables.md
 * RN2.4, RN2.8, RN2.9, P28 A, P34 A; phase 1b-4): {@code Each tags · reverse
 * path Contact2Tag.contact · item renderer contactTagChip}.
 *
 * <ul>
 *   <li><b>The list</b> ({@link #getPath() path}): a reverse path
 *       ({@link ReversePath}, {@code Address.contact}: the children of this
 *       record), loaded for the whole page by the collect phase (RN6.4), or a
 *       list path of the record where the entity maps a collection.</li>
 *   <li><b>The items</b> are drawn by the item renderer ({@link #getRenderer()
 *       renderer}, its code; its entity type is the items' type): its
 *       children are spliced per item as in a Ref (P36 A: the item root's
 *       layout has no effect), in the order of the item renderer's sort
 *       fields, else by id. Blocks of an item keep the item's entity type and
 *       id ({@link Filled.Origin}, RN8).</li>
 *   <li><b>Show as</b> ({@link EachShowAs}): {@code chips} (default) places
 *       each item as drawn by the Each's layout (an HBoxLayout that wraps,
 *       when none is stored); {@code text} joins the items' plain strings with
 *       the {@link #getSeparator() separator} ({@code ", "}) into one text
 *       run; {@code table} (phase 3-8, P41 A) draws a read-only table: a row
 *       per item, a cell per column record ({@link #getColumns() columns}, the
 *       Table's {@link TableColumn} with the codes {@code EachColumn…}: the
 *       cell shows the item's value at the column's key, drawn by the
 *       column's renderer when it has one), else one cell with the item
 *       renderer's drawing; in a list cell its row grows.</li>
 *   <li>Up to {@link #getMax() max} items, then the words
 *       {@link #getMoreWords() moreWords} with the rest ({@code +2 more}).</li>
 *   <li><b>Empty</b>: when no item draws anything, the slot
 *       {@link EachEmpty} ({@code "no tags"}), else nothing.</li>
 *   <li>Always a <b>block</b> (RN2.9, P24 A): it never joins a text run; an
 *       optional group refuses it. In plain text (RN7.2) it joins its items
 *       with the separator and ends with the more words; showing its empty
 *       slot it gives that slot's words.</li>
 *   <li>The cycle guard of Refs (RN12) covers it: the item renderer runs one
 *       level deeper, with the (renderer, record) pairs of the current
 *       path.</li>
 * </ul>
 */
@ConfigKind(value = "Each", fieldName = "children", collection = true)
public class Each extends AbstractPiece implements IBlockPiece {

    /** The words after the last shown item when there are more than {@link #getMax()}; {@code {n}} is the rest. */
    public static final String DEFAULT_MORE_WORDS = "+{n} more";
    /** The default separator between items in text and in plain text (RN7.2). */
    public static final String DEFAULT_SEPARATOR = ", ";

    /** The list: a reverse path ({@code Address.contact}) or a list path of the record. */
    @ConfigProperty(required = true)
    private String path;
    /** The code of the item renderer. */
    @ConfigProperty(required = true, refersTo = ConfigProperty.RENDERER)
    private String renderer;
    @ConfigProperty(defaultValue = "chips")
    private EachShowAs showAs;
    /** At most this many items are drawn; none: all. */
    @ConfigProperty
    private Integer max;
    /** Between items in text and in plain text. */
    @ConfigProperty(defaultValue = DEFAULT_SEPARATOR)
    private String separator;
    /** The words for the items left out (source language before T1, P61 A); {@code {n}} is their number. */
    @ConfigProperty(defaultValue = DEFAULT_MORE_WORDS)
    private String moreWords;
    @ConfigChild(allowed = ILayout.class)
    private ILayout layout;
    @ConfigChild(allowed = EachEmpty.class)
    private EachEmpty empty;
    /** The columns of a table (show as {@code table}, phase 3-8): the Table's column records. */
    @ConfigChildren(typeCode = "EachColumn", propertyPrefix = "EachColumn", ordered = true)
    private List<TableColumn> columns = new ArrayList<>();

    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }

    public String getRenderer() { return renderer; }
    public void setRenderer(String renderer) { this.renderer = renderer; }

    public EachShowAs getShowAs() { return showAs; }
    public void setShowAs(EachShowAs showAs) { this.showAs = showAs; }

    public Integer getMax() { return max; }
    public void setMax(Integer max) { this.max = max; }

    public String getSeparator() { return separator; }
    public void setSeparator(String separator) { this.separator = separator; }

    public String getMoreWords() { return moreWords; }
    public void setMoreWords(String moreWords) { this.moreWords = moreWords; }

    public ILayout getLayout() { return layout; }
    public void setLayout(ILayout layout) { this.layout = layout; }

    public EachEmpty getEmpty() { return empty; }
    public void setEmpty(EachEmpty empty) { this.empty = empty; }

    public List<TableColumn> getColumns() { return columns; }
    public void setColumns(List<TableColumn> columns) { this.columns = columns; }

    /** How the items are shown: chips when none is stored. */
    public EachShowAs showAsOrDefault() {
        return showAs == null ? EachShowAs.chips : showAs;
    }

    /** The separator: {@code ", "} when none is stored. */
    public String separatorOrDefault() {
        return separator == null ? DEFAULT_SEPARATOR : separator;
    }

    /** The more words for {@code rest} items left out ({@code +2 more}). */
    public String moreWordsFor(int rest) {
        return (moreWords == null ? DEFAULT_MORE_WORDS : moreWords).replace("{n}", Integer.toString(rest));
    }

    /** The layout to use: the stored one, else an HBoxLayout that wraps (chips in a row, RN2.4). */
    public ILayout layoutOrDefault() {
        if (layout != null) return layout;
        HBoxLayout h = new HBoxLayout();
        h.setWrap(true);
        return h;
    }
}
