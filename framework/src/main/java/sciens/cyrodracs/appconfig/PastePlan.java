package sciens.cyrodracs.appconfig;

import java.util.List;

/**
 * What a paste would do (formDesigner.md DS4.12; FD20 A, FD61 B, FD65 A;
 * phase D4a, K2): the answer of the query {@code configPastePlan}, computed by
 * the same code as the mutation {@code pasteConfigNodes}, whose writes are
 * rolled back. The screen shows the lines as the lasting "please check" list.
 *
 * @param allowed        false: nothing would be pasted; {@code reason} says why
 * @param reason         the placement rule or build issue in the admin's words, null when allowed
 * @param pieces         one or more lines per pasted piece (the outermost and those inside them)
 * @param removedReloads the reload entries removed because the target form lacks the piece they name
 */
public record PastePlan(boolean allowed, String reason, List<PasteLine> pieces, List<String> removedReloads) {

    /** Refused: nothing pasted. */
    public static PastePlan refused(String reason) {
        return new PastePlan(false, reason, List.of(), List.of());
    }

    /**
     * One line of the "please check" list.
     *
     * @param sourceCode the piece's code where it was copied from
     * @param code       the code it gets in the target form ({@code capacity2})
     * @param line       FITS; MATCHED and RULE (yellow); MISSING, LINK and TWIN (red)
     * @param words      the line in the admin's words, null for FITS
     */
    public record PasteLine(String sourceCode, String code, String line, String words) {}
}
