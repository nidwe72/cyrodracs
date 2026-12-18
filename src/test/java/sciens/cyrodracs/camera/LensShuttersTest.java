package sciens.cyrodracs.camera;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Shutters, phase A4a of the lens model update (migration V0036; lenses.md
 * L18.8, L18.19; decisions SH, US, SR, USP): the company "unknown" with the
 * shutter-producer role owns the shutter "unknown" with the size "unknown",
 * and every lens on the mount Shutter has exactly one option pointing to it.
 */
@SpringBootTest
@Transactional
class LensShuttersTest {

    @Autowired EntityManager em;

    private long count(String jpql) {
        return em.createQuery(jpql, Long.class).getSingleResult();
    }

    @Test
    void theUnknownShutterBelongsToTheCompanyUnknown() {
        List<CameraLensShutterSize> sizes = em.createQuery(
                "select z from CameraLensShutterSize z", CameraLensShutterSize.class).getResultList();
        assertEquals(1, sizes.size());
        CameraLensShutterSize size = sizes.get(0);
        assertEquals("unknown", size.getSize());
        assertNull(size.getCellThread());
        assertEquals("shutter:unknown:unknown", size.getSourceKey());
        CameraLensShutter shutter = size.getShutter();
        assertEquals("unknown", shutter.getName());
        assertEquals("shutter:unknown", shutter.getSourceKey());
        assertNull(shutter.getFromYear());
        PhotoEquipmentCompany company = shutter.getProducer().getCompany();
        assertEquals("unknown", company.getName());
        assertEquals("maker:unknown", company.getSourceKey());
        assertNull(shutter.getProducer().getFromYear());
        assertEquals(List.of("unknown"), em.createQuery(
                "select n.name from CompanyName n where n.company = :c", String.class)
                .setParameter("c", company).getResultList());
        assertEquals(1, count("select count(s) from CameraLensShutter s"));
        assertEquals(1, count("select count(p) from CameraLensShutterProducer p"));
    }

    @Test
    void everyShutterLensHasOneUnknownOption() {
        // 625 of A4a (V0036) + 201 for the new Shutter lenses of B3 (V0051, decision SO)
        assertEquals(826, count("select count(o) from CameraLensShutterOption o"));
        assertEquals(826, count("select count(l) from CameraLens l where l.mount.sourceKey = 'mount:shutter'"));
        assertEquals(0, count("select count(l) from CameraLens l where l.mount.sourceKey = 'mount:shutter'"
                + " and (select count(o) from CameraLensShutterOption o where o.lens = l) <> 1"));
        assertEquals(0, count("select count(o) from CameraLensShutterOption o where o.lens.mount.kind <> CameraLensMountKind.SHUTTER"));
        assertEquals(0, count("select count(o) from CameraLensShutterOption o where o.size.sourceKey <> 'shutter:unknown:unknown'"
                + " or o.certainty <> Certainty.UNKNOWN or o.fromYear is not null or o.toYear is not null"));
    }

    @Test
    void anOptionRoundTrips() {
        CameraLens lens = em.createQuery("select l from CameraLens l where l.mount.sourceKey = 'mount:shutter'",
                CameraLens.class).setMaxResults(1).getSingleResult();
        PhotoEquipmentCompany company = new PhotoEquipmentCompany();
        company.setName("Test Verschluss");
        company.setSourceKey("maker:test-verschluss");
        em.persist(company);
        CameraLensShutterProducer producer = new CameraLensShutterProducer();
        producer.setCompany(company);
        producer.setFromYear(1912);
        em.persist(producer);
        CameraLensShutter shutter = new CameraLensShutter();
        shutter.setProducer(producer);
        shutter.setName("Testur");
        shutter.setFromYear(1912);
        shutter.setToYear(1950);
        shutter.setSourceKey("shutter:testur");
        em.persist(shutter);
        CameraLensShutterSize size = new CameraLensShutterSize();
        size.setShutter(shutter);
        size.setSize("00");
        size.setCellThread("M22.5x0.5");
        size.setSourceKey("shutter:testur:00");
        em.persist(size);
        CameraLensShutterOption option = new CameraLensShutterOption();
        option.setLens(lens);
        option.setSize(size);
        option.setFromYear(1930);
        em.persist(option);
        em.flush();
        em.clear();

        CameraLensShutterOption back = em.find(CameraLensShutterOption.class, option.getId());
        assertEquals(Certainty.UNKNOWN, back.getCertainty(), "default");
        assertEquals(1930, back.getFromYear());
        assertNull(back.getToYear());
        assertEquals(lens.getId(), back.getLens().getId());
        assertEquals("00", back.getSize().getSize());
        assertEquals("M22.5x0.5", back.getSize().getCellThread());
        assertEquals("Testur", back.getSize().getShutter().getName());
        assertEquals(1950, back.getSize().getShutter().getToYear());
        assertEquals("Test Verschluss", back.getSize().getShutter().getProducer().getCompany().getName());
        assertEquals(1912, back.getSize().getShutter().getProducer().getFromYear());
        assertEquals("UNKNOWN", em.createNativeQuery(
                "select certainty from camera_lens_shutter_option where id = " + option.getId()).getSingleResult());
    }
}
