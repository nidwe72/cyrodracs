package sciens.cyrodracs.appconfig;

import java.util.List;

/**
 * The answer of {@code bindingProposals}: the fields of an entity (or of the
 * entity behind a link path) and, since phase D1a (formDesigner.md DS3.6,
 * DS6.2), the reverse links to it, candidates for a table.
 */
public class BindingProposalResponse {

    private String entityLabel;
    private List<BindingCompletion> completions;
    private List<ReverseLinkProposal> reverseLinks = List.of();

    public BindingProposalResponse() {}

    public BindingProposalResponse(String entityLabel, List<BindingCompletion> completions) {
        this.entityLabel = entityLabel;
        this.completions = completions;
    }

    public String getEntityLabel() { return entityLabel; }
    public void setEntityLabel(String entityLabel) { this.entityLabel = entityLabel; }

    public List<BindingCompletion> getCompletions() { return completions; }
    public void setCompletions(List<BindingCompletion> completions) { this.completions = completions; }

    public List<ReverseLinkProposal> getReverseLinks() { return reverseLinks; }
    public void setReverseLinks(List<ReverseLinkProposal> reverseLinks) { this.reverseLinks = reverseLinks; }
}
