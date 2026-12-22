package cyrodracs.testkit;

import org.junit.jupiter.api.Test;
import org.opentest4j.TestAbortedException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Known gaps (testing.md T10): a known failure skips, an unknown one fails, a gap that no longer occurs fails. */
class KnownGapsTest {
    private final KnownGaps gaps = new KnownGaps(Map.of("save:contacts", "until W3: mandatory field hidden"));

    @Test
    void reasonOfAKnownGap() {
        assertEquals("until W3: mandatory field hidden", gaps.reason("save:contacts"));
        assertNull(gaps.reason("save:events"));
    }

    @Test
    void allChecksPassed() {
        KnownGaps.Outcome o = gaps.outcome();
        o.check("save:events", false, "saved");
        assertDoesNotThrow(o::finish);
    }

    @Test
    void knownGapEndsAsSkipped() {
        KnownGaps.Outcome o = gaps.outcome();
        o.check("save:contacts", true, "not saved");
        TestAbortedException e = assertThrows(TestAbortedException.class, o::finish);
        assertTrue(e.getMessage().contains("until W3"), e.getMessage());
    }

    @Test
    void unknownFailureFailsAndWinsOverAKnownGap() {
        KnownGaps.Outcome o = gaps.outcome();
        o.check("save:contacts", true, "not saved");
        o.check("addForm:events", true, "wrong form");
        AssertionError e = assertThrows(AssertionError.class, o::finish);
        assertTrue(e.getMessage().startsWith("addForm:events: wrong form"), e.getMessage());
    }

    @Test
    void knownGapThatNoLongerOccursFails() {
        KnownGaps.Outcome o = gaps.outcome();
        o.check("save:contacts", false, "saved");
        AssertionError e = assertThrows(AssertionError.class, o::finish);
        assertTrue(e.getMessage().contains("no longer occurs"), e.getMessage());
    }

    @Test
    void requireStopsTheTestAtOnce() {
        KnownGaps.Outcome o = gaps.outcome();
        assertThrows(AssertionError.class, () -> o.require("locked:contactForm.name", false, "read-only"));
        assertDoesNotThrow(() -> gaps.outcome().require("locked:contactForm.name", true, "editable"));
    }
}
