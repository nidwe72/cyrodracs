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
 * alignment across the parent's direction. Size policy and minimum size of
 * RN4 and the step-2 fields (column span, label) come later. Hints act on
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

    /** The hints in the Filled JSON (RN8): the stretch factor, the alignment only when set. */
    static Map<String, Object> toJson(ILayoutHints hints) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("stretch", hints.getStretch() == null ? 0 : hints.getStretch());
        if (hints.getAlignment() != null) out.put("alignment", hints.getAlignment().name());
        return out;
    }
}
