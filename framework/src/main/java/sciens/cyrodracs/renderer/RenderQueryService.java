package sciens.cyrodracs.renderer;

import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.metamodel.EntityType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The render query (renderables.md RN8, RN7.3; phase 1b-7; GraphQL
 * {@code render} and {@code renderList}): a stored renderer draws a record of
 * its entity type, by the {@link RenderService} bean, in two phases (the
 * collect phase through {@link JpaRecordLoader}, then filling, RN6.4), so
 * Refs, Eaches, rules on reverse paths and Java pieces work as in a list.
 * The renderer's tree is drawn, also for a converted renderer that still
 * keeps its template. Used by the demo's renderer playground and the tree
 * editor's preview (1b-6, P131 A: with the trace, every part names its
 * pieces, so the preview can outline the selected one).
 *
 * <p>Words are formatted in the JVM's default format locale (no reader
 * locale exists before T1), as everywhere else.
 */
@Service
public class RenderQueryService {

    /** The page size of {@link #renderList} when none is asked. */
    public static final int DEFAULT_PAGE_SIZE = 20;
    /** The largest page {@link #renderList} sends. */
    public static final int MAX_PAGE_SIZE = 100;

    private final RenderService renderService;
    private final AppConfigStore store;
    private final EntityTypeRegistry entityTypes;
    private final EntityManager entityManager;

    public RenderQueryService(RenderService renderService, AppConfigStore store, EntityTypeRegistry entityTypes,
                              EntityManager entityManager) {
        this.renderService = renderService;
        this.store = store;
        this.entityTypes = entityTypes;
        this.entityManager = entityManager;
    }

    /**
     * Draws the record {@code recordId} with the renderer {@code rendererCode}
     * in {@code context} (null: {@link RenderContext#PAGE}).
     *
     * @param trace every part of the filled tree names the pieces that gave it (see {@link RenderService})
     * @return the drawn record, or null when the entity type has no record with this id
     * @throws RenderRefusedException for an unknown renderer or entity type
     */
    @Transactional(readOnly = true)
    public RenderedRecord render(String rendererCode, long recordId, RenderContext context, boolean trace) {
        EntityRenderer renderer = renderer(rendererCode);
        Class<?> type = entityClass(renderer);
        Object record = entityManager.find(type, idValue(type, recordId));
        if (record == null) return null;
        RenderContext ctx = context == null ? RenderContext.PAGE : context;
        RenderResult result = renderService.withTrace(trace)
                .renderAll(renderer, List.of(record), ctx, locale(), new JpaRecordLoader(entityManager)).get(0);
        return RenderedRecord.of(renderer.getCode(), recordId, result, trace);
    }

    /**
     * One page of the records of the renderer's entity type (by id), each
     * drawn by the renderer in {@code context} (null: {@link RenderContext#PLAIN}).
     *
     * @param page from 0 (null: 0)
     * @param size the page size (null: {@link #DEFAULT_PAGE_SIZE}; at most {@link #MAX_PAGE_SIZE})
     * @throws RenderRefusedException for an unknown renderer or entity type
     */
    @Transactional(readOnly = true)
    public RenderedRecordPage renderList(String rendererCode, RenderContext context, Integer page, Integer size) {
        EntityRenderer renderer = renderer(rendererCode);
        Class<?> type = entityClass(renderer);
        RenderContext ctx = context == null ? RenderContext.PLAIN : context;
        int p = page == null || page < 0 ? 0 : page;
        int s = size == null || size < 1 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        List<?> records = page(type, p, s);
        List<RenderResult> results = renderService
                .renderAll(renderer, records, ctx, locale(), new JpaRecordLoader(entityManager));
        List<RenderedRecord> items = new ArrayList<>(records.size());
        for (int i = 0; i < records.size(); i++) {
            items.add(RenderedRecord.of(renderer.getCode(), idOf(records.get(i)), results.get(i), false));
        }
        return new RenderedRecordPage(items, (int) count(type), p, s);
    }

    private EntityRenderer renderer(String code) {
        AppConfig config = store.getAppConfig();
        EntityRenderer renderer = config == null || config.getEntityRenderers() == null || code == null
                ? null : config.getEntityRenderers().get(code);
        if (renderer == null) throw new RenderRefusedException("There is no renderer '" + code + "'");
        return renderer;
    }

    private Class<?> entityClass(EntityRenderer renderer) {
        String type = renderer.getEntityType();
        if (type == null || !entityTypes.contains(type)) {
            throw new RenderRefusedException("The renderer '" + renderer.getCode() + "' has no entity type"
                    + (type == null ? "" : " the application knows ('" + type + "')"));
        }
        return entityTypes.classOf(type);
    }

    /** The id as the entity's id type (Long, Integer). */
    private Object idValue(Class<?> type, long id) {
        Class<?> idType = entityManager.getMetamodel().entity(type).getIdType().getJavaType();
        if (idType == Integer.class || idType == int.class) return (int) id;
        return id;
    }

    private static Long idOf(Object record) {
        return RecordKeys.idOf(record) instanceof Number n ? n.longValue() : null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private List<?> page(Class type, int page, int size) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery q = cb.createQuery(type);
        Root root = q.from(type);
        EntityType entity = entityManager.getMetamodel().entity(type);
        q.select(root).orderBy(cb.asc(root.get(entity.getId(entity.getIdType().getJavaType()).getName())));
        return entityManager.createQuery(q).setFirstResult(page * size).setMaxResults(size).getResultList();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private long count(Class type) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Long> q = cb.createQuery(Long.class);
        q.select(cb.count(q.from(type)));
        return entityManager.createQuery(q).getSingleResult();
    }

    private static Locale locale() {
        return Locale.getDefault(Locale.Category.FORMAT);
    }
}
