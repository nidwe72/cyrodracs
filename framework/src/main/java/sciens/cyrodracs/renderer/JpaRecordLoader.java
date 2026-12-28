package sciens.cyrodracs.renderer;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.SingularAttribute;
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
 * <p>Children of a reverse path (phase 1b-4, renderables.md RN2.4):
 * {@link #loadChildren} runs one query per reverse path and chunk of parent
 * ids, {@code select c, c.contact.id from Address c left join fetch c.country
 * where c.contact.id in :ids order by c.id}: the child's other references
 * ({@code @ManyToOne}, {@code @OneToOne}) are fetched in the same statement,
 * so their eager loading costs no statement per child. An unloaded
 * collection (a list path on an entity that maps one) is initialised one by
 * one; neither app maps collections.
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
        for (Object record : records) {
            if (record instanceof org.hibernate.collection.spi.PersistentCollection<?> c && !c.wasInitialized()) {
                Hibernate.initialize(c);
                queries++;
            }
        }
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

    @Override
    public int loadChildren(ReversePath path, Collection<?> parents, RelatedChildren into) {
        Map<Object, Object> byId = new LinkedHashMap<>();
        for (Object parent : parents) {
            into.ensure(path, parent);
            Object id = RecordKeys.idOf(parent);
            if (id != null) byId.put(id, parent);
        }
        if (byId.isEmpty()) return 0;
        EntityType<?> child = entityNamed(path.type());
        Attribute<?, ?> link = child.getAttribute(path.field());
        if (!(link instanceof SingularAttribute<?, ?> single) || !(single.getType() instanceof EntityType<?> parentType)) {
            throw new IllegalArgumentException("The reverse path '" + path + "': " + path.field()
                    + " is not a link of " + child.getName() + " to another entity");
        }
        String parentId = parentType.getId(parentType.getIdType().getJavaType()).getName();
        String childId = child.getId(child.getIdType().getJavaType()).getName();
        StringBuilder jpql = new StringBuilder("select c, c." + path.field() + "." + parentId + " from "
                + child.getName() + " c");
        for (Attribute<?, ?> a : child.getAttributes()) {
            if (a.getName().equals(path.field())) continue;
            if (a.getPersistentAttributeType() == Attribute.PersistentAttributeType.MANY_TO_ONE
                    || a.getPersistentAttributeType() == Attribute.PersistentAttributeType.ONE_TO_ONE) {
                jpql.append(" left join fetch c.").append(a.getName());
            }
        }
        jpql.append(" where c.").append(path.field()).append(".").append(parentId).append(" in :ids order by c.")
                .append(childId);
        List<Object> ids = new ArrayList<>(byId.keySet());
        int queries = 0;
        for (int from = 0; from < ids.size(); from += CHUNK) {
            List<?> rows = entityManager.createQuery(jpql.toString())
                    .setParameter("ids", ids.subList(from, Math.min(ids.size(), from + CHUNK))).getResultList();
            queries++;
            for (Object row : rows) {
                Object[] pair = (Object[]) row;
                Object parent = byId.get(pair[1]);
                if (parent != null) into.add(path, parent, pair[0]);
            }
        }
        return queries;
    }

    /** The entity whose JPA name or class name is the reverse path's type ({@code Address}). */
    private EntityType<?> entityNamed(String name) {
        for (EntityType<?> e : entityManager.getMetamodel().getEntities()) {
            if (e.getName().equals(name) || e.getJavaType().getSimpleName().equals(name)) return e;
        }
        throw new IllegalArgumentException("The reverse path names the entity '" + name + "', which does not exist");
    }
}
