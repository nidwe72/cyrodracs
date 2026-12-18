package sciens.cyrodracs.camera;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Versions and generations, phase A3a-1 of the lens model update (migration
 * V0030; lenses.md L18.5, L18.6, L18.18, L18.19; decisions VK, VA, KN, VN,
 * VNO, VY, LV): one version per model, one generation "unknown" per mount,
 * and every lens points to the version of its own model and the generation
 * of its own mount.
 */
@SpringBootTest
class LensVersionsAndGenerationsTest {

    @Autowired EntityManager em;
    @Autowired TransactionTemplate tx;

    private long count(String sql) {
        return tx.execute(s -> ((Number) em.createNativeQuery(sql).getSingleResult()).longValue());
    }

    @Test
    void everyModelHasOneVersionWithItsKey() {
        assertEquals(count("select count(*) from camera_lens_model"), count("select count(*) from camera_lens_version"));
        assertEquals(0, count("select count(*) from camera_lens_model m"
                + " where (select count(*) from camera_lens_version v where v.model_id = m.id) <> 1"));
        assertEquals(0, count("select count(*) from camera_lens_version v join camera_lens_model m on m.id = v.model_id"
                + " where v.source_key is not m.source_key || '/v1'"), "version key <model key>/v1 (L18.18)");
    }

    @Test
    void versionNamesAndDatingFieldsAreEmpty() {
        // VN: the export fills the name; VY: the model dating stays the one to edit
        assertEquals(0, count("select count(*) from camera_lens_version where name is not null or note is not null"
                + " or from_earliest is not null or from_latest is not null or to_earliest is not null"
                + " or to_latest is not null or from_circa <> 0 or to_ongoing <> 0"
                + " or dating_certainty <> 'UNKNOWN' or dating_reason is not null"));
    }

    @Test
    void everyMountHasOneUnknownGeneration() {
        // one per mount, plus the real lists of Leica R (5) and Nikon F (6) since B2 (V0045)
        assertEquals(count("select count(*) from camera_lens_mount") + 11, count("select count(*) from camera_lens_mount_generation"));
        assertEquals(11, count("select count(*) from camera_lens_mount_generation where name <> 'unknown'"));
        assertEquals(0, count("select count(*) from camera_lens_mount t"
                + " where (select count(*) from camera_lens_mount_generation g where g.mount_id = t.id"
                + " and g.name = 'unknown' and 'mount:' || g.source_key = t.source_key || '#unknown') <> 1"),
                "KN: one generation \"unknown\", key <mount id>#unknown");
        String unknown = tx.execute(s -> (String) em.createNativeQuery(
                "select g.source_key from camera_lens_mount_generation g join camera_lens_mount t on t.id = g.mount_id"
                        + " where t.source_key = 'mount:unknown'").getSingleResult());
        assertEquals("unknown#unknown", unknown);
    }

    @Test
    void everyLensHasAVersionOfItsModelAndAGenerationOfItsMount() {
        assertEquals(0, count("select count(*) from camera_lens where version_id is null or generation_id is null"));
        assertEquals(0, count("select count(*) from camera_lens l left join camera_lens_version v on v.id = l.version_id"
                + " where v.id is null")); // the model only through the version since A3c-2 (V0035)
        // the 210 new models of B1 (V0042, ids above 7789) have no lens until B3
        assertEquals(210, count("select count(*) from camera_lens_model m where not exists (select 1 from camera_lens l"
                + " join camera_lens_version v on v.id = l.version_id where v.model_id = m.id)"));
        assertEquals(0, count("select count(*) from camera_lens_model m where m.id <= 7789 and not exists (select 1"
                + " from camera_lens l join camera_lens_version v on v.id = l.version_id where v.model_id = m.id)"));
        assertEquals(0, count("select count(*) from camera_lens l left join camera_lens_mount_generation g"
                + " on g.id = l.generation_id where g.mount_id is not l.mount_id"));
        assertEquals(0, count("select count(*) from camera_lens where name_addition is not null"));
    }

    @Test
    void theElmaritR35LensReadsThroughItsVersion() {
        tx.executeWithoutResult(s -> {
            CameraLens lens = em.createQuery("select l from CameraLens l where l.version.model.id = 2361", CameraLens.class)
                    .getResultList().get(0);
            assertEquals("Elmarit-R 35 mm f/2,8", lens.getVersion().getModel().getName(), "LV: the model only through the version since A3c-2");
            assertEquals("lens:elmarit-r-35mm-f2-8-1964/v1", lens.getVersion().getSourceKey());
            assertNull(lens.getVersion().getName());
            assertEquals(Certainty.UNKNOWN, lens.getVersion().getDatingCertainty());
            assertEquals("unknown", lens.getGeneration().getName());
            assertEquals(lens.getMount().getId(), lens.getGeneration().getMount().getId());
            assertEquals(lens.getMount().getSourceKey().substring("mount:".length()) + "#unknown",
                    lens.getGeneration().getSourceKey());
        });
    }

    @Test
    void aNewVersionHasTheDefaults() {
        CameraLensVersion fresh = new CameraLensVersion();
        assertEquals(Certainty.UNKNOWN, fresh.getDatingCertainty());
        assertFalse(fresh.getFromCirca());
        assertFalse(fresh.getToOngoing());
    }
}
