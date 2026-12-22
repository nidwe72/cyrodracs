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

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    /**
     * A reference field with more than {@code EntitySelectService.SEARCH_THRESHOLD}
     * candidates (F9): no options; the field searches as the user types
     * ({@code entitySelectCandidates}), and {@link #getTotalCount} says how
     * many there are. {@link #getLabel} carries the current value's text.
     */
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
