package sciens.cyrodracs.camera;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Model dating, phase A2b of the lens model update (migration V0027;
 * lenses.md L18.12, L18.18, L18.19; decisions DC, DF, YI, UM2, MDT, IB; R1
 * answer Q1): the eight dating fields on the model, filled from the old
 * year / year_to / doubtful (dropped in A2d, V0029) and the source's year
 * ranges.
 */
@SpringBootTest
class LensModelDatingTest {

    @Autowired EntityManager em;
    @Autowired TransactionTemplate tx;

    private long count(String where) {
        return tx.execute(s -> ((Number) em.createNativeQuery(
                "select count(*) from camera_lens_model where " + where).getSingleResult()).longValue());
    }

    @Test
    void theCountsPerCertaintyMatchTheSpec() {
        Map<String, Long> got = new TreeMap<>();
        tx.executeWithoutResult(s -> {
            for (Object o : em.createNativeQuery(
                    "select dating_certainty, count(*) from camera_lens_model group by 1").getResultList()) {
                Object[] r = (Object[]) o;
                got.put((String) r[0], ((Number) r[1]).longValue());
            }
        });
        assertEquals(Map.of("SURE", 2661L, "PROBABLE", 3401L, "GUESSED", 1691L, "UNKNOWN", 36L), got,
                "DF / UM2 / YI: not doubtful, doubtful with a year, with a range, without any year");
        assertEquals(0, count("dating_certainty is null"), "every model has a dating certainty");
    }

    @Test
    void exactYearsAreEarliestEqualsLatest() {
        // year, year_to and doubtful are gone since V0029 (A2d): the exact years
        // are the SURE / PROBABLE models, the year ranges the GUESSED ones
        assertEquals(6062, count("dating_certainty in ('SURE', 'PROBABLE') and from_earliest = from_latest"));
        assertEquals(0, count("dating_certainty in ('SURE', 'PROBABLE') and (from_earliest is null or from_earliest <> from_latest)"));
        assertEquals(1639, count("to_earliest is not null and to_earliest = to_latest"), "the old year_to");
        assertEquals(0, count("(to_earliest is null) <> (to_latest is null)"));
        assertEquals(1691, count("dating_certainty = 'GUESSED' and from_earliest is not null"), "the source's year ranges (YI)");
        assertEquals(36, count("from_earliest is null and to_latest is null"));
        assertEquals(0, count("from_circa <> 0 or to_ongoing <> 0 or dating_reason is not null"),
                "circa, ongoing and reason come with the export (B1)");
    }

    @Test
    void theSaveRulesOfMdtHoldOnEveryModel() {
        assertEquals(0, count("from_earliest > from_latest"), "fromEarliest <= fromLatest");
        assertEquals(0, count("to_earliest > to_latest"), "toEarliest <= toLatest");
        assertEquals(0, count("from_earliest > to_latest"), "fromEarliest <= toLatest");
        assertEquals(0, count("to_ongoing <> 0 and (to_earliest is not null or to_latest is not null)"),
                "ongoing only with empty to years");
    }

    @Test
    void aSourcedEndYearCapsTheLatestFromYear() {
        // R1 Q1: from latest = min(year_max, to); the Rikenon-P zooms (year_max 1999 is only the line's end)
        for (String key : List.of("lens:rikenon-p-35-200mm-f4-5.6-1984u", "lens:rikenon-p-75-300mm-f4.5-5.8-1984u")) {
            CameraLensModel m = model(key);
            assertEquals(1984, m.getFromEarliest(), key);
            assertEquals(1987, m.getFromLatest(), key);
            assertEquals(1987, m.getToLatest(), key);
            assertEquals(Certainty.GUESSED, m.getDatingCertainty(), key);
        }
    }

    @Test
    void theSpecExampleElmaritR35() {
        CameraLensModel m = tx.execute(s -> em.find(CameraLensModel.class, 2361L));
        assertEquals("Elmarit-R 35 mm f/2,8", m.getName());
        assertEquals(1964, m.getFromEarliest());
        assertEquals(1964, m.getFromLatest());
        assertFalse(m.getFromCirca());
        assertEquals(1996, m.getToEarliest());
        assertEquals(1996, m.getToLatest());
        assertFalse(m.getToOngoing());
        assertEquals(Certainty.SURE, m.getDatingCertainty());
        assertNull(m.getDatingReason());
    }

    @Test
    void theRequiredColumnsHaveTheirDefaults() {
        Map<String, Object[]> cols = new TreeMap<>();
        tx.executeWithoutResult(s -> {
            for (Object o : em.createNativeQuery("select name, \"notnull\", dflt_value from pragma_table_info('camera_lens_model')"
                    + " where name in ('from_circa', 'to_ongoing', 'dating_certainty')").getResultList()) {
                Object[] r = (Object[]) o;
                cols.put((String) r[0], new Object[]{((Number) r[1]).intValue(), r[2]});
            }
        });
        assertArrayEquals(new Object[]{1, "0"}, cols.get("from_circa"));
        assertArrayEquals(new Object[]{1, "0"}, cols.get("to_ongoing"));
        assertArrayEquals(new Object[]{1, "'UNKNOWN'"}, cols.get("dating_certainty"));
        CameraLensModel fresh = new CameraLensModel();
        assertEquals(Certainty.UNKNOWN, fresh.getDatingCertainty());
        assertFalse(fresh.getFromCirca());
        assertFalse(fresh.getToOngoing());
    }

    @Test
    void theOldYearYearToAndDoubtfulColumnsAreGone() {
        // A2d (V0029, decision IB): dropped; Hibernate must not re-add them either
        long left = tx.execute(s -> ((Number) em.createNativeQuery(
                "select count(*) from pragma_table_info('camera_lens_model') where name in ('year', 'year_to', 'doubtful')")
                .getSingleResult()).longValue());
        assertEquals(0, left);
    }

    private CameraLensModel model(String key) {
        return tx.execute(s -> em.createQuery("select m from CameraLensModel m where m.sourceKey = :k", CameraLensModel.class)
                .setParameter("k", key).getSingleResult());
    }
}
