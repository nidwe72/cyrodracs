package sciens.cyrodracs.appconfig;

import java.util.List;

public class ElementState {

    private boolean visible = true;
    /** Result of the element's editability rule (F1); null without a rule. */
    private Boolean editable;
    private List<EntityOption> options;
    /** Current value of a read-only (dotted) element; see {@link #isHasValue()}. */
    private Object value;
    private boolean hasValue;
    /**
     * Text of the referenced record of a locked ENTITY_SELECT
     * (`filteredEntitySelect.md` F8); options are not loaded then. Null
     * when the field has no value.
     */
    private String label;
    /** A locked select names a record that does not exist (any more). */
    private boolean missing;
    /**
     * A display piece of a form (renderables.md RN10, RN15.4; phase 3-6): the
     * rendered piece for the record as the form state makes it, in the
     * transport shape of the render service ({@code {"plain", "filled"}},
     * context page, RN8); a container that holds input fields: its title.
     * Null for input fields and tables, and for a hidden piece.
     */
    private Object filled;

    public Object getFilled() { return filled; }
    public void setFilled(Object filled) { this.filled = filled; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    /**
     * A reference field with more than {@code EntitySelectService.SEARCH_THRESHOLD}
     * candidates (F9): no options; the field searches as the user types
     * ({@code entitySelectCandidates}), and {@link #getTotalCount} says how
     * many there are. {@link #getLabel} carries the current value's text.
     */
    /**
     * The code of the piece that writes this element's value for the record
     * (formDesigner.md DS4.20; FD61 B, FD65 A; phase D2a): set on a further
     * piece on the same value while another one is shown first; the form view
     * locks it ("edited in another place"). Null: the element writes itself.
     */
    private String writtenBy;

    public String getWrittenBy() { return writtenBy; }
    public void setWrittenBy(String writtenBy) { this.writtenBy = writtenBy; }

    private boolean searchable;
    private Long totalCount;

    public boolean isSearchable() { return searchable; }
    public void setSearchable(boolean searchable) { this.searchable = searchable; }
    public Long getTotalCount() { return totalCount; }
    public void setTotalCount(Long totalCount) { this.totalCount = totalCount; }

    public boolean isMissing() { return missing; }
    public void setMissing(boolean missing) { this.missing = missing; }

    public Boolean getEditable() { return editable; }
    public void setEditable(Boolean editable) { this.editable = editable; }

    public boolean isVisible() { return visible; }
    public void setVisible(boolean visible) { this.visible = visible; }

    public List<EntityOption> getOptions() { return options; }
    public void setOptions(List<EntityOption> options) { this.options = options; }

    public Object getValue() { return value; }

    /** True when {@link #getValue()} is meant (null then means "empty"). */
    public boolean isHasValue() { return hasValue; }

    public void setValue(Object value) {
        this.value = value;
        this.hasValue = true;
    }
}
