package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rows and columns (renderables.md RN4, RN14.1, RN14.3, parley P75 A; phase
 * R2A), as Qt's QGridLayout without row and column numbers: the children
 * fill the grid <b>row by row, left to right, in position order</b> (as CSS
 * grid). A child's hint {@code columnSpan} (1 by default) says how many
 * columns it takes; a child whose span does not fit into the rest of the row
 * starts a new row. A child hidden by a rule or drawing nothing closes the
 * gap (no hole). A Separator spans the whole grid row. No row span in step 2.
 *
 * <p>Every child is its own <b>cell</b>: cells cut text runs (RN2.9), a word
 * piece included; a Ref is one cell holding what it returns (P88 A). The
 * render service sends each cell as a {@code cell} node with its row, column
 * and span (RN8). In a cell context the browser draws the grid on one line
 * (RN4).
 */
@ConfigKind(value = "GridLayout", fieldName = "layout")
public class GridLayout implements ILayout {

    private Long id;
    private String code;
    /** The number of columns, at least 1. */
    @ConfigProperty(required = true)
    private Integer columns;
    /**
     * The columns on a compact container (below 600 px of its width;
     * renderables.md RN4, P11 A; phase 3-9): 1 by default.
     */
    @ConfigProperty(defaultValue = "1")
    private Integer columnsWhenCompact;
    /** One weight per column ({@code 1 : 2}); none: equal widths. */
    @ConfigProperty
    private List<Integer> columnWeights = new ArrayList<>();
    /** Space between cells; none by default (RN14.1). */
    @ConfigProperty(defaultValue = "none")
    private SpacingSize spacing;
    /** Space around the cells; none by default. */
    @ConfigProperty(defaultValue = "none")
    private SpacingSize margins;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public Integer getColumns() { return columns; }
    public void setColumns(Integer columns) { this.columns = columns; }

    public Integer getColumnsWhenCompact() { return columnsWhenCompact; }
    public void setColumnsWhenCompact(Integer columnsWhenCompact) { this.columnsWhenCompact = columnsWhenCompact; }

    /** The columns on a compact container: at least 1, never more than {@link #columnsOrOne()}. */
    public int columnsWhenCompactOrOne() {
        int c = columnsWhenCompact == null || columnsWhenCompact < 1 ? 1 : columnsWhenCompact;
        return Math.min(c, columnsOrOne());
    }

    public List<Integer> getColumnWeights() { return columnWeights; }
    public void setColumnWeights(List<Integer> columnWeights) { this.columnWeights = columnWeights; }

    public SpacingSize getSpacing() { return spacing; }
    public void setSpacing(SpacingSize spacing) { this.spacing = spacing; }

    public SpacingSize getMargins() { return margins; }
    public void setMargins(SpacingSize margins) { this.margins = margins; }

    /** The columns to place by: at least 1 (a missing or smaller number is a checker issue). */
    public int columnsOrOne() {
        return columns == null || columns < 1 ? 1 : columns;
    }

    /** The weights to send: one positive weight per column when they match the columns, else none (equal widths). */
    public List<Integer> weightsOrEmpty() {
        if (columnWeights == null || columnWeights.size() != columnsOrOne()) return List.of();
        for (Integer w : columnWeights) if (w == null || w < 1) return List.of();
        return List.copyOf(columnWeights);
    }

    @Override
    public Map<String, Object> toJson() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", "GridLayout");
        out.put("columns", columnsOrOne());
        if (columnsWhenCompact != null) out.put("columnsWhenCompact", columnsWhenCompactOrOne());
        List<Integer> weights = weightsOrEmpty();
        if (!weights.isEmpty()) out.put("columnWeights", weights);
        out.put("spacing", (spacing == null ? SpacingSize.none : spacing).name());
        out.put("margins", (margins == null ? SpacingSize.none : margins).name());
        return out;
    }
}
