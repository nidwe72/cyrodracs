package sciens.cyrodracs.appconfig;

/**
 * A problem found in the stored configuration (bug-fix plan B1, B3).
 *
 * <p>Loading the configuration never fails on such a problem: the broken
 * piece is skipped and the problem is reported here. A configuration
 * change that introduces a new problem is rejected
 * ({@link sciens.cyrodracs.appconfig.service.AppConfigChangeService}).
 *
 * @param code     stable kind of problem, e.g. {@code UNKNOWN_ENUM_VALUE}
 * @param severity {@code WARNING} (something is ignored or wrong) or
 *                 {@code HINT} (worth a look, nothing is ignored)
 * @param nodeId   id of the configuration row concerned, if any
 * @param message  readable description naming the codes involved
 */
public record ConfigIssue(String code, String severity, Long nodeId, String message) {

    public static ConfigIssue warning(String code, Long nodeId, String message) {
        return new ConfigIssue(code, "WARNING", nodeId, message);
    }

    public static ConfigIssue hint(String code, Long nodeId, String message) {
        return new ConfigIssue(code, "HINT", nodeId, message);
    }

    /** Identity for "is this problem new?": kind plus message, not the row id. */
    public String key() {
        return code + "|" + message;
    }
}
