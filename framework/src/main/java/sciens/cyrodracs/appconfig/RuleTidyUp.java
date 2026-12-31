package sciens.cyrodracs.appconfig;

import java.util.List;

/**
 * The rule tidy-up under a container (formDesigner.md DS4.3; FD52 A, FD82 A,
 * FD85 A; phase D3a, item a6): the answer of the query
 * {@code configRuleTidyUp(containerId)}, computed by the same code as the
 * mutation {@code applyConfigRuleTidyUp}, without a write. Empty lists:
 * nothing to propose (the designer shows no dialog).
 *
 * @param rule    the container's rule in the admin's words ("isOrganisation"), null when it has none
 * @param outRows the rows that go: the pieces' copies of the rule and their reload entries on its trigger
 * @param inRows  the rows that come: the container's reload entries on the trigger
 * @param kept    the reload entries of pieces with the same rule that stay, each with its reason
 * @param note    a remark on the whole proposal ("no common trigger: reloads kept"), or null
 */
public record RuleTidyUp(String rule, List<TidyRow> outRows, List<TidyRow> inRows, List<TidyRow> kept, String note) {

    /** Nothing to propose. */
    public static RuleTidyUp none(String rule) {
        return new RuleTidyUp(rule, List.of(), List.of(), List.of(), null);
    }

    /**
     * One row of the proposal.
     *
     * @param piece  the code of the piece (or of the container) the row belongs to
     * @param what   the row in the admin's words: "rule isOrganisation", "reload kind"
     * @param reason why it is kept ("has the check partOfNoCycle"), null otherwise
     */
    public record TidyRow(String piece, String what, String reason) {}
}
