package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Label–value rows, read-only (renderables.md RN4, RN14.1, RN14.3, parley
 * P78 A, P87 A, P88 A, P89 A; phase R2B), as Qt's QFormLayout: one
 * <b>row</b> per child, in position order; the label from the child's hint
 * {@code label} ({@link LayoutHints}), lined up in one column; a child with
 * the hint {@code spanBothColumns} takes the whole row without a label.
 *
 * <ul>
 *   <li>A row follows only its visibility rule: a rule that hides the child
 *       hides the row with its label. A child that draws nothing (an empty
 *       Field, Badge or Alert, an optional group that disappears, a Ref or
 *       Injectable that returns nothing, a Text whose placeholders are all
 *       empty, a yesNo check mark for false) leaves the row standing with the
 *       value "–" in context page ({@code "empty": true}); the child's own
 *       empty look wins (an Each's "no tags").</li>
 *   <li>One row per reference (P88 A): a Ref or an Injectable is one row,
 *       whatever it returns.</li>
 *   <li>In a cell and in plain text empty rows are dropped; plain text gives
 *       {@code label: value} per row (RN7.2).</li>
 * </ul>
 *
 * Every child is sent in a {@code row} node (RN8). Inputs, labels above the
 * value on a phone and the form context come with step 3.
 */
@ConfigKind(value = "FormLayout", fieldName = "layout")
public class FormLayout implements ILayout {

    private Long id;
    private String code;
    /** Space between rows; small by default (RN14.1). */
    @ConfigProperty(defaultValue = "small")
    private SpacingSize spacing;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public SpacingSize getSpacing() { return spacing; }
    public void setSpacing(SpacingSize spacing) { this.spacing = spacing; }

    @Override
    public Map<String, Object> toJson() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", "FormLayout");
        out.put("spacing", (spacing == null ? SpacingSize.small : spacing).name());
        return out;
    }
}
