package sciens.cyrodracs.appconfig.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.EntityProvider;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.FilterNode;
import sciens.cyrodracs.appconfig.FilterNodeType;
import sciens.cyrodracs.appconfig.FilterOperator;
import sciens.cyrodracs.appconfig.ProviderListItem;
import sciens.cyrodracs.appconfig.ProviderListPage;
import sciens.cyrodracs.renderer.RenderContext;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The stored records of an entity type for the designer's record picker
 * (formDesigner.md DS3.5, DS6.2; phase D1a): by id, each labelled by a
 * renderer of that entity type when one exists, else "#id". Unlike the
 * generic list query it needs neither a provider nor a renderer: many
 * entities have none (the demo's PHONE_NUMBER, CONTACT_2_TAG).
 *
 * <p>The renderer is the one named, else the first one of the entity type
 * (in configuration order) that can draw. The search narrows by the
 * renderer's search fields (contains, any case); without a renderer (or
 * search fields) a number searches the id.
 */
@Service
public class RecordPickerService {

    private final AppConfigStore store;
    private final FilterExecutor filterExecutor;
    private final EntityTypeRegistry entityTypes;
    private final RendererLabels rendererLabels;

    public RecordPickerService(AppConfigStore store, FilterExecutor filterExecutor,
                               EntityTypeRegistry entityTypes, RendererLabels rendererLabels) {
        this.store = store;
        this.filterExecutor = filterExecutor;
        this.entityTypes = entityTypes;
        this.rendererLabels = rendererLabels;
    }

    /**
     * Page {@code page} (from 0, null: 0) of the records of
     * {@code entityType}, at most {@code size} (null: 25, capped at 50).
     * Refused (BAD_REQUEST): an unknown entity type, a named renderer that
     * is unknown, cannot draw or draws another entity type.
     */
    @Transactional(readOnly = true)
    public ProviderListPage records(String entityType, String search, Integer page, Integer size, String renderer) {
        int p = page == null ? 0 : page;
        if (p < 0) throw new ProviderListRefusedException("Page " + p + " is negative; pages count from 0");
        int s = ProviderListService.pageSize(size);
        long offset = (long) p * s;
        if (offset > Integer.MAX_VALUE) throw new ProviderListRefusedException("Page " + p + " is too far");
        if (entityType == null || entityType.isBlank()) throw new ProviderListRefusedException("No entity type named");
        Class<?> entityClass = entityTypes.classOf(entityType);
        AppConfig config = store.getAppConfig();
        EntityRenderer drawer = rendererFor(config, entityType, renderer);

        EntityProvider rows = new EntityProvider();
        rows.setCode("records:" + entityType);
        rows.setEntityType(entityType);
        FilterNode filter = drawer != null ? EntitySelectService.searchFilter(drawer, search) : null;
        if (filter == null) filter = idFilter(search);
        FilterExecutor.PagedResult paged = filterExecutor.executePagedQuery(rows, entityClass, (int) offset, s, filter, null);
        List<String> labels = drawer == null ? null : rendererLabels.plain(drawer, paged.items(), RenderContext.PLAIN);
        List<ProviderListItem> items = new ArrayList<>();
        for (int i = 0; i < paged.items().size(); i++) {
            Long id = idOf(paged.items().get(i));
            String label = labels == null ? null : labels.get(i);
            items.add(ProviderListItem.record(id, label == null || label.isBlank() ? "#" + id : label));
        }
        return new ProviderListPage(items, paged.totalCount(), p, s, false);
    }

    /** The renderer named (checked), else the first of the entity type that can draw; null: none. */
    static EntityRenderer rendererFor(AppConfig config, String entityType, String rendererCode) {
        if (config == null) return null;
        if (rendererCode != null && !rendererCode.isBlank()) {
            EntityRenderer named = config.getEntityRenderers().get(rendererCode);
            if (named == null) throw new ProviderListRefusedException("Unknown renderer '" + rendererCode + "'");
            if (!RendererLabels.canDraw(named)) {
                throw new ProviderListRefusedException("Renderer '" + rendererCode + "' has no tree and no template");
            }
            if (!Objects.equals(named.getEntityType(), entityType)) {
                throw new ProviderListRefusedException("Renderer '" + rendererCode + "' draws "
                        + named.getEntityType() + ", not " + entityType);
            }
            return named;
        }
        for (EntityRenderer r : config.getEntityRenderers().values()) {
            if (Objects.equals(r.getEntityType(), entityType) && RendererLabels.canDraw(r)) return r;
        }
        return null;
    }

    /** A search that is a whole number looks for that id; anything else finds nothing without search fields. */
    private static FilterNode idFilter(String search) {
        if (search == null || search.isBlank()) return null;
        FilterNode eq = new FilterNode();
        eq.setType(FilterNodeType.COMPARISON);
        eq.setField("id");
        eq.setOperator(FilterOperator.EQUALS);
        String term = search.trim().replaceFirst("^#", "");
        eq.setValue(term.matches("\\d{1,18}") ? term : "-1");
        return eq;
    }

    private static Long idOf(Object entity) {
        try {
            Method getter = entity.getClass().getMethod("getId");
            Object id = getter.invoke(entity);
            return id == null ? null : ((Number) id).longValue();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read id from " + entity.getClass().getSimpleName(), e);
        }
    }
}
