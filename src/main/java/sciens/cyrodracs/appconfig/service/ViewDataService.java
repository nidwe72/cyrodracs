package sciens.cyrodracs.appconfig.service;

import com.samskivert.mustache.Mustache;
import com.samskivert.mustache.Template;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.EntityProvider;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.FilterNode;
import sciens.cyrodracs.appconfig.SortField;
import sciens.cyrodracs.appconfig.TableColumn;
import sciens.cyrodracs.appconfig.ViewNode;
import sciens.cyrodracs.appconfig.ViewNodeType;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.DataFormEntityType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ViewDataService {

    private final AppConfigStore appConfigStore;
    private final EntityManager entityManager;
    private final FilterExecutor filterExecutor;
    private final ColumnRenderer columnRenderer;
    private final ReferenceGuard referenceGuard;

    private final EntityTypeRegistry entityTypes;

    public ViewDataService(AppConfigStore appConfigStore, EntityManager entityManager,
                           FilterExecutor filterExecutor, ColumnRenderer columnRenderer,
                           ReferenceGuard referenceGuard,
                           EntityTypeRegistry entityTypes) {
        this.entityTypes = entityTypes;
        this.appConfigStore = appConfigStore;
        this.entityManager = entityManager;
        this.filterExecutor = filterExecutor;
        this.columnRenderer = columnRenderer;
        this.referenceGuard = referenceGuard;
    }

    private static final int DEFAULT_PAGE_SIZE = 10;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getData(String viewNodeCode) {
        return getDataPaged(viewNodeCode, 0, DEFAULT_PAGE_SIZE).items();
    }

    @Transactional(readOnly = true)
    public PagedResult getDataPaged(String viewNodeCode, int page, int pageSize) {
        return getDataPaged(viewNodeCode, page, pageSize, null, null);
    }

    @Transactional(readOnly = true)
    public PagedResult getDataPaged(String viewNodeCode, int page, int pageSize,
                                    FilterNode userFilter, List<SortField> userSort) {
        ViewNode node = resolveViewNode(viewNodeCode);
        if (node.getType() != ViewNodeType.ENTITY_LIST) {
            throw new IllegalArgumentException("ViewNode '" + viewNodeCode + "' is not ENTITY_LIST");
        }
        if (node.getEntityProviderRef() == null) {
            throw new IllegalStateException("ViewNode '" + viewNodeCode + "' has no entityProvider");
        }

        AppConfig config = appConfigStore.getAppConfig();
        EntityProvider provider = config.getEntityProviders().get(node.getEntityProviderRef());
        if (provider == null || provider.getEntityType() == null) {
            throw new IllegalStateException("EntityProvider '" + node.getEntityProviderRef() + "' not found or has no entityType");
        }

        Class<?> entityClass = resolveClass(provider.getEntityType());
        int offset = page * pageSize;
        // List views use only the provider's fixed conditions (no form, no expressions)
        EntityProvider listProvider = new EntityProvider();
        listProvider.setEntityType(provider.getEntityType());
        listProvider.setFilter(FilterExecutor.listViewFilter(provider));
        listProvider.setSortFields(provider.getSortFields());
        FilterExecutor.PagedResult paged = filterExecutor.executePagedQuery(
                listProvider, entityClass, offset, pageSize, userFilter,
                filterExecutor.sortByShownText(userSort, node.getTableColumns(), config.getEntityRenderers()));

        // Pre-compile renderers for columns that have them
        Map<String, Template> columnRenderers = new LinkedHashMap<>();
        for (TableColumn col : node.getTableColumns()) {
            if (col.getEntityRendererRef() != null) {
                EntityRenderer renderer = config.getEntityRenderers().get(col.getEntityRendererRef());
                if (renderer != null && renderer.getTemplate() != null) {
                    columnRenderers.put(col.getKey(), Mustache.compiler().compile(renderer.getTemplate()));
                }
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Object entity : paged.items()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", columnRenderer.getId(entity));
            for (TableColumn col : node.getTableColumns()) {
                row.put(col.getKey(), columnRenderer.resolveAndRender(
                        entity, col.getKey(), columnRenderers.get(col.getKey())));
            }
            rows.add(row);
        }
        return new PagedResult(rows, paged.totalCount(), page, pageSize);
    }

    /** Holds a page of mapped rows together with pagination metadata. */
    public record PagedResult(
            List<Map<String, Object>> items,
            long totalCount,
            int page,
            int pageSize
    ) {
        public int totalPages() {
            return (int) Math.ceil((double) totalCount / pageSize);
        }
    }

    @Transactional
    public void delete(String viewNodeCode, Long entityId) {
        ViewNode node = resolveViewNode(viewNodeCode);
        if (node.getType() != ViewNodeType.ENTITY_LIST) {
            throw new IllegalArgumentException("ViewNode '" + viewNodeCode + "' is not ENTITY_LIST");
        }

        AppConfig config = appConfigStore.getAppConfig();
        EntityProvider provider = config.getEntityProviders().get(node.getEntityProviderRef());
        if (provider == null || provider.getEntityType() == null) {
            throw new IllegalStateException("EntityProvider not found for ViewNode '" + viewNodeCode + "'");
        }

        Class<?> entityClass = resolveClass(provider.getEntityType());
        Object entity = entityManager.find(entityClass, entityId);
        if (entity == null) {
            throw new IllegalArgumentException("Entity not found: " + entityClass.getSimpleName() + " id=" + entityId);
        }
        // A row other rows still point at is not deleted (framework phase B)
        referenceGuard.checkNotReferenced(entity);
        entityManager.remove(entity);
    }

    private ViewNode resolveViewNode(String code) {
        AppConfig config = appConfigStore.getAppConfig();
        if (config == null) {
            throw new IllegalStateException("AppConfig not loaded");
        }
        ViewNode node = findViewNodeRecursive(config.getViewTree(), code);
        if (node == null) {
            throw new IllegalArgumentException("ViewNode not found: " + code);
        }
        return node;
    }

    private ViewNode findViewNodeRecursive(Map<String, ViewNode> nodes, String code) {
        ViewNode direct = nodes.get(code);
        if (direct != null) return direct;
        for (ViewNode node : nodes.values()) {
            if (!node.getChildren().isEmpty()) {
                Map<String, ViewNode> childMap = new LinkedHashMap<>();
                for (ViewNode child : node.getChildren()) {
                    childMap.put(child.getCode(), child);
                }
                ViewNode found = findViewNodeRecursive(childMap, code);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** The entity class of an entity type, from the {@link EntityTypeRegistry} (separation S2a2). */
    private Class<?> resolveClass(DataFormEntityType entityType) {
        return entityTypes.classOf(entityType.name());
    }
}
