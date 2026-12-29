package sciens.cyrodracs.appconfig;

/**
 * One field of an entity as a binding proposal ({@code bindingProposals}):
 * its name ({@code segment}), Java type, whether it is a plain value
 * ({@code leaf}) or a many-to-one link, the suggested editor and, for a link,
 * the entity it points at. Since phase D1a (formDesigner.md DS3.6, DS6.2):
 * {@code bound} when the asked form already has an Input bound to it, and the
 * {@code suggestedLabel} a new Input gets (FD31 B).
 */
public class BindingCompletion {

    private String segment;
    private String javaType;
    private boolean leaf;
    private String suggestedElementType;
    private String referencedEntityType;
    private boolean bound;
    private String suggestedLabel;

    public BindingCompletion() {}

    public BindingCompletion(String segment, String javaType, boolean leaf,
                             String suggestedElementType, String referencedEntityType) {
        this.segment = segment;
        this.javaType = javaType;
        this.leaf = leaf;
        this.suggestedElementType = suggestedElementType;
        this.referencedEntityType = referencedEntityType;
    }

    public String getSegment() { return segment; }
    public void setSegment(String segment) { this.segment = segment; }

    public String getJavaType() { return javaType; }
    public void setJavaType(String javaType) { this.javaType = javaType; }

    public boolean isLeaf() { return leaf; }
    public void setLeaf(boolean leaf) { this.leaf = leaf; }

    public String getSuggestedElementType() { return suggestedElementType; }
    public void setSuggestedElementType(String suggestedElementType) { this.suggestedElementType = suggestedElementType; }

    public boolean isBound() { return bound; }
    public void setBound(boolean bound) { this.bound = bound; }

    public String getSuggestedLabel() { return suggestedLabel; }
    public void setSuggestedLabel(String suggestedLabel) { this.suggestedLabel = suggestedLabel; }

    public String getReferencedEntityType() { return referencedEntityType; }
    public void setReferencedEntityType(String referencedEntityType) { this.referencedEntityType = referencedEntityType; }
}
