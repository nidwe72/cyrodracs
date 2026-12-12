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
