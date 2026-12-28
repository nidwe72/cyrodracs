package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One kind with every hint field (renderables.md RN4, RN14.2, parley P86 A):
 * the single child {@code hints} of a piece, read by the parent's layout. Step
 * 1b builds the hints of the box layouts: the stretch factor (Qt's stretch
 * factor: a child with stretch takes a share of the free space) and the
 * alignment across the parent's direction. Phase R2A adds the grid's
 * {@code columnSpan} (1 by default, RN14.1); the checker warns about a hint
 * the parent's layout ignores (a column span under a box layout, a stretch
 * in a grid). Phase R2B adds the form row's {@code label} and
 * {@code spanBothColumns} (read by a FormLayout). Size policy and minimum
 * size of RN4 come later. Hints act on
 * blocks only (RN2.9): on an inline piece the checker warns
 * ({@code HINT_ON_INLINE}). Its code is the child's code plus {@code _hints}.
 */
@ConfigKind(value = "LayoutHints", fieldName = "hints")
public class LayoutHints implements ILayoutHints {

    private Long id;
    private String code;
    @ConfigProperty(defaultValue = "0")
    private Integer stretch;
    @ConfigProperty
    private Alignment alignment;
    /** The columns taken in a GridLayout (phase R2A). */
    @ConfigProperty(defaultValue = "1")
    private Integer columnSpan;
    /**
     * The row's label in a FormLayout (phase R2B, RN14.2): stored in the source
     * language before T1 (P61 A); its translation key follows the child
     * ({@code app.renderer.<renderer>.<child>.label}, RN9).
     */
    @ConfigProperty
    private String label;
    /** The child takes the whole row of a FormLayout, without a label (phase R2B). */
    @ConfigProperty(defaultValue = "false")
    private Boolean spanBothColumns;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    @Override
    public Integer getStretch() { return stretch; }
    public void setStretch(Integer stretch) { this.stretch = stretch; }

    @Override
    public Alignment getAlignment() { return alignment; }
    public void setAlignment(Alignment alignment) { this.alignment = alignment; }

    @Override
    public Integer getColumnSpan() { return columnSpan; }
    public void setColumnSpan(Integer columnSpan) { this.columnSpan = columnSpan; }

    @Override
    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    @Override
    public Boolean getSpanBothColumns() { return spanBothColumns; }
    public void setSpanBothColumns(Boolean spanBothColumns) { this.spanBothColumns = spanBothColumns; }

    /** The hints in the Filled JSON (RN8): the stretch factor, the alignment only when set; the column span travels in the grid's cell node, label and spanBothColumns in the form's row node. */
    static Map<String, Object> toJson(ILayoutHints hints) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("stretch", hints.getStretch() == null ? 0 : hints.getStretch());
        if (hints.getAlignment() != null) out.put("alignment", hints.getAlignment().name());
        return out;
    }
}
