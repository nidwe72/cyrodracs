package cyrodracs.testkit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The arithmetic of Field's widget helpers (TK4); the clicks themselves run in the apps' browser tests. */
class FieldTest {

    @Test
    void sliderValueFromItsLabel() {
        assertEquals(25, Field.sliderValueOf("workload: 25"));
        assertEquals(-3, Field.sliderValueOf("offset:-3 "));
        assertNull(Field.sliderValueOf("workload"));
        assertNull(Field.sliderValueOf(null));
    }

    @Test
    void sliderTrackLiesInsideTheInput() {
        // input at x 100, 248 px wide: the track runs from 124 to 324
        assertEquals(124.0, Field.sliderX(100, 248, 0));
        assertEquals(224.0, Field.sliderX(100, 248, 50));
        assertEquals(324.0, Field.sliderX(100, 248, 100));
    }

    @Test
    void hourOnATwelveHourDial() {
        assertEquals(12, Field.twelveHour(0));
        assertEquals(9, Field.twelveHour(9));
        assertEquals(12, Field.twelveHour(12));
        assertEquals(8, Field.twelveHour(20));
    }
}
