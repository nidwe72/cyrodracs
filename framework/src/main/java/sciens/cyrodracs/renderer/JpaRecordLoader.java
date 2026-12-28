package sciens.cyrodracs.renderer;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.metamodel.EntityType;
import org.hibernate.Hibernate;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.proxy.LazyInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The collect phase's loader for JPA entities (renderables.md RN6.4; phase
 * 1b-3): a record is loaded unless it is an uninitialised Hibernate proxy;
 * the proxies of one round are grouped by entity class and loaded with one
 * query per class and chunk ({@code select e from Contact e where e.id in
 * :ids}, at most {@link #CHUNK} ids), which puts them into the persistence
 * context; each proxy is then initialised from there without a further query.
 *
 * <p>Runs inside the caller's transaction (the list's read-only one), with
 * the caller's {@link EntityManager}: records from another persistence
 * context are not seen as loaded by this one's queries.
 */
public final class JpaRecordLoader implements RenderCollector.RecordLoader {

    /** The most ids in one {@code in} list (SQLite allows 999 parameters). */
    public static final int CHUNK = 500;

    private static final Logger log = LoggerFactory.getLogger(JpaRecordLoader.class);

    private final EntityManager entityManager;

    public JpaRecordLoader(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public boolean isLoaded(Object record) {
        return Hibernate.isInitialized(record);
    }

    @Override
    public int load(Collection<?> records) {
        Map<Class<?>, List<Object>> idsByType = new LinkedHashMap<>();
        List<HibernateProxy> proxies = new ArrayList<>();
        for (Object record : records) {
            if (!(record instanceof HibernateProxy proxy)) continue;
            LazyInitializer lazy = proxy.getHibernateLazyInitializer();
            if (!lazy.isUninitialized()) continue;
            idsByType.computeIfAbsent(lazy.getPersistentClass(), t -> new ArrayList<>()).add(lazy.getIdentifier());
            proxies.add(proxy);
        }
        int queries = 0;
        for (Map.Entry<Class<?>, List<Object>> e : idsByType.entrySet()) {
            EntityType<?> type = entityManager.getMetamodel().entity(e.getKey());
            String idName = type.getId(type.getIdType().getJavaType()).getName();
            String jpql = "select e from " + type.getName() + " e where e." + idName + " in :ids";
            List<Object> ids = e.getValue().stream().distinct().toList();
            for (int from = 0; from < ids.size(); from += CHUNK) {
                entityManager.createQuery(jpql).setParameter("ids", ids.subList(from, Math.min(ids.size(), from + CHUNK)))
                        .getResultList();
                queries++;
            }
        }
        for (HibernateProxy proxy : proxies) {
            try {
                Hibernate.initialize(proxy);
            } catch (EntityNotFoundException | org.hibernate.ObjectNotFoundException e) {
                log.warn("Collect phase: {} {} does not exist", proxy.getHibernateLazyInitializer().getEntityName(),
                        proxy.getHibernateLazyInitializer().getIdentifier());
            }
        }
        return queries;
    }
}
