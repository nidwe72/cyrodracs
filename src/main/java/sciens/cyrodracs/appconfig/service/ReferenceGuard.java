package sciens.cyrodracs.appconfig.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.SingularAttribute;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Refuses to delete a row that other rows still reference (framework phase
 * B, decided in framework round 20, B1 = A). The SQLite tables have no
 * foreign keys, so this is the only guard: every data delete path calls
 * {@link #checkNotReferenced} before it removes a row. Referrers are found
 * in the JPA metamodel: every {@code @ManyToOne} / {@code @OneToOne}
 * attribute of any entity whose type is the deleted row's class.
 */
@Component
public class ReferenceGuard {

    /** How many ids of each referring type the message names. */
    static final int IDS_SHOWN = 5;

    private final EntityManager entityManager;

    public ReferenceGuard(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** One referring type: count and the first ids. */
    public record Referrers(String type, long count, List<Object> firstIds) {
        @Override
        public String toString() {
            String ids = firstIds.stream().map(String::valueOf).collect(Collectors.joining(", "));
            return count + " " + type + " (" + ids + (count > firstIds.size() ? ", …" : "") + ")";
        }
    }

    /** The rows that reference {@code target}, grouped by type, sorted by type name (empty: free to delete). */
    public List<Referrers> referrersOf(Object target) {
        Class<?> targetClass = Hibernate.getClass(target);
        List<Referrers> out = new ArrayList<>();
        for (EntityType<?> type : entityManager.getMetamodel().getEntities()) {
            for (SingularAttribute<?, ?> attr : type.getSingularAttributes()) {
                Attribute.PersistentAttributeType kind = attr.getPersistentAttributeType();
                if (kind != Attribute.PersistentAttributeType.MANY_TO_ONE
                        && kind != Attribute.PersistentAttributeType.ONE_TO_ONE) continue;
                if (!attr.getJavaType().isAssignableFrom(targetClass)) continue;
                String where = " FROM " + type.getName() + " e WHERE e." + attr.getName() + " = :target";
                long count = entityManager.createQuery("SELECT COUNT(e)" + where, Long.class)
                        .setParameter("target", target).getSingleResult();
                if (count == 0) continue;
                String idName = type.getId(type.getIdType().getJavaType()).getName();
                List<?> first = entityManager.createQuery("SELECT e" + where + " ORDER BY e." + idName, type.getJavaType())
                        .setParameter("target", target).setMaxResults(IDS_SHOWN).getResultList();
                List<Object> ids = first.stream()
                        .map(e -> entityManager.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(e))
                        .toList();
                out.add(new Referrers(type.getName(), count, ids));
            }
        }
        // The metamodel has no fixed order: sort, so the message is stable
        out.sort(java.util.Comparator.comparing(Referrers::type));
        return out;
    }

    /**
     * Throws when other rows reference {@code target}; the message names
     * them, e.g. "Cannot delete CameraProducer 7: still referenced by
     * 1 CameraLensMount (2) and 2 CameraLensMount2CameraProducer (2, 5)."
     */
    public void checkNotReferenced(Object target) {
        List<Referrers> referrers = referrersOf(target);
        if (referrers.isEmpty()) return;
        EntityType<?> type = entityManager.getMetamodel().entity(Hibernate.getClass(target));
        Object id = entityManager.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(target);
        List<String> parts = referrers.stream().map(Referrers::toString).toList();
        String list = parts.size() == 1 ? parts.get(0)
                : String.join(", ", parts.subList(0, parts.size() - 1)) + " and " + parts.get(parts.size() - 1);
        throw new IllegalStateException("Cannot delete " + type.getName() + " " + id
                + ": still referenced by " + list + ".");
    }
}
