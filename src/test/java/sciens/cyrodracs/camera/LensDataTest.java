package sciens.cyrodracs.camera;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The lens data of migration V0009 in the test database (lens phase L2;
 * lenses.md L5, L16): the counts the spec expects, three sample lenses, a
 * lens without mount, and no Fuji lens (L5.6).
 */
@SpringBootTest
@Transactional
class LensDataTest {

    @Autowired EntityManager em;

    private long count(String jpql) {
        return em.createQuery(jpql, Long.class).getSingleResult();
    }

    private CameraLens lens(String sourceKey) {
        List<CameraLens> found = em.createQuery("select l from CameraLens l where l.sourceKey = :k", CameraLens.class)
                .setParameter("k", sourceKey).getResultList();
        assertEquals(1, found.size(), sourceKey);
        return found.get(0);
    }

    @Test
    void theCountsMatchTheSpec() {
        assertEquals(325, count("select count(c) from PhotoEquipmentCompany c"));
        assertEquals(581, count("select count(n) from CompanyName n"));
        assertEquals(321, count("select count(p) from CameraLensProducer p"));
        assertEquals(129, count("select count(m) from CameraLensMount m"), "4 existing + 125 new");
        assertEquals(128, count("select count(m) from CameraLensMount m where m.sourceKey is not null"));
        assertEquals(7789, count("select count(m) from CameraLensModel m"));
        assertEquals(11311, count("select count(l) from CameraLens l"));
        assertEquals(522, count("select count(l) from CameraLens l where l.mount is null"));
        assertEquals(0, count("select count(p) from CameraProducer p where p.company is null"));
    }

    @Test
    void sampleLenses() {
        CameraLens nikkor = lens("lens:af-nikkor-50mm-f1.4-1986@nikon-f");
        assertEquals("Nikon F", nikkor.getMount().getName(), "the existing F-Mount, renamed in V0011");
        assertEquals(MountCertainty.CERTAIN, nikkor.getMountCertainty());
        CameraLensModel m = nikkor.getModel();
        assertEquals("AF Nikkor 50 mm f/1.4", m.getName());
        assertEquals(CameraLensKind.NORMAL, m.getKind());
        assertEquals(1986, m.getYear());
        assertEquals(7, m.getElements(), "the clean design 7/6 moved into the numbers (V0018)");
        assertEquals(6, m.getGroups());
        assertNull(m.getDesign());
        assertEquals(FocalKind.UNIFOCAL, m.getFocalKind());
        assertEquals(50.0, m.getFocalMin());
        assertNull(m.getFocalMax(), "'to' emptied for UNIFOCAL (V0018)");
        assertEquals("Nikon", m.getProducer().getCompany().getName());

        CameraLens telephoto = lens("lens:af-i-nikkor-500mm-f4d-ed-if-1994@nikon-f");
        assertEquals(CameraLensKind.TELE, telephoto.getModel().getKind());
        assertEquals(10, telephoto.getModel().getElements());
        assertEquals(7, telephoto.getModel().getGroups());

        // one model, nine mounts
        assertEquals(9, count("select count(l) from CameraLens l where l.model.sourceKey = 'lens:samyang-135mm-f2-ed-umc-2015'"));
    }

    @Test
    void aLensWithoutMount() {
        CameraLens metrogon = lens("lens:bl-metrogon-6in-f6.3-1940@none");
        assertNull(metrogon.getMount());
        assertEquals(MountCertainty.UNCLEAR, metrogon.getMountCertainty(), "only an 'unklar' mount row");
        assertTrue(metrogon.getModel().getMilestone());
        assertTrue(metrogon.getModel().getDoubtful());
        assertEquals("Bausch & Lomb", metrogon.getModel().getProducer().getCompany().getName());
    }

    @Test
    void noFujiLensYet() {
        assertEquals(0, count("select count(m) from CameraLensModel m where m.producer.company.sourceKey = 'maker:fujifilm'"));
        assertEquals(0, count("select count(m) from CameraLensMount m where m.sourceKey in "
                + "('mount:fujica-x', 'mount:fujifilm-x', 'mount:fujifilm-gfx', 'mount:fuji-gx680', 'mount:fujica-g690')"));
        assertEquals(1, count("select count(c) from PhotoEquipmentCompany c where c.sourceKey = 'maker:fujifilm'"),
                "the company exists for the camera producer Fuji");
        assertEquals(0, count("select count(p) from CameraLensProducer p where p.company.sourceKey = 'maker:fujifilm'"));
    }

    @Test
    void theCameraProducersHaveTheirCompanies() {
        CameraProducer leica = em.createQuery("select p from CameraProducer p where p.company.name = 'Leitz'", CameraProducer.class)
                .getSingleResult();
        assertEquals("Leitz", leica.getCompany().getName());
        assertEquals(1886, leica.getFromYear());
        assertNull(leica.getToYear(), "ongoing");
        assertEquals("Chinon (Sanshin Seisakusho)", em.createQuery(
                "select p.company.fullName from CameraProducer p where p.company.name = 'Chinon'", String.class).getSingleResult());
        assertNull(em.createQuery("select p.company.sourceKey from CameraProducer p where p.company.name = 'testCP001'", String.class)
                .getSingleResult());
    }
}
