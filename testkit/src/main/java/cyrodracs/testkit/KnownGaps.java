package cyrodracs.testkit;

import org.junit.jupiter.api.Assumptions;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Known gaps of an application, for the walk-through (testing.md T10): a
 * check that is known to fail, with the reason and when it is fixed
 * ("until W3: ..."). A known gap makes its test end as skipped (JUnit
 * assumption), never as a failure, so the gate stays green; a known gap
 * that no longer occurs fails, so the list is cleaned up when the fix
 * lands.
 *
 * <p>Keys name the check and where it runs:
 * <ul>
 *   <li>{@code addForm:<scope>}: "+" of a list or GRID opens this form</li>
 *   <li>{@code save:<scope>}: a new record with only its mandatory fields saves</li>
 *   <li>{@code locked:<form>.<element>}: a field bound to an attribute of the form's own entity is editable</li>
 *   <li>{@code columns:<form>.<grid>}: the row form of a GRID has a field for each column of the GRID</li>
 * </ul>
 * {@code <scope>} is a view code (list) or {@code <form>.<element>} (GRID).
 */
public final class KnownGaps {
    private final Map<String, String> gaps;

    public KnownGaps(Map<String, String> gaps) {
        this.gaps = new LinkedHashMap<>(gaps);
    }

    /** The reason of a known gap, or null. */
    public String reason(String key) {
        return gaps.get(key);
    }

    /** The results of the soft checks of one test; see {@link #finish}. */
    public final class Outcome {
        private final List<String> failures = new ArrayList<>();
        private final List<String> known = new ArrayList<>();

        /** Records a check: {@code failed} with {@code message}, or passed. */
        public void check(String key, boolean failed, String message) {
            String reason = gaps.get(key);
            if (failed && reason == null) failures.add(key + ": " + message);
            else if (failed) known.add(key + " (" + reason + "): " + message);
            else if (reason != null) failures.add(key + ": the known gap '" + reason
                    + "' no longer occurs; remove it from the known gaps");
        }

        /**
         * A check the test cannot go on without: when it fails, the test
         * ends here (skipped for a known gap, else failed).
         */
        public void require(String key, boolean ok, String message) {
            check(key, !ok, message);
            if (!ok) finish();
        }

        /**
         * Ends the test: fails with all unknown problems, else is skipped
         * (aborted) when a known gap occurred, else passes.
         */
        public void finish() {
            if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
            Assumptions.assumeTrue(known.isEmpty(), () -> "known gap " + String.join("; ", known));
        }
    }

    public Outcome outcome() {
        return new Outcome();
    }
}
