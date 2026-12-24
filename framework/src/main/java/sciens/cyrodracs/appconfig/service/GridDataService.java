package sciens.cyrodracs.appconfig.service;

import com.samskivert.mustache.Template;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.*;
import sciens.cyrodracs.expression.EditorEntityBuilder;
import sciens.cyrodracs.expression.ExpressionContext;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class GridDataService {

    private final GridSurfaceResolver gridSurfaces;
    private final AppConfigStore appConfigStore;
    private final EntityManager entityManager;
    private final FilterExecutor filterExecutor;
    private final EditorEntityBuilder editorEntityBuilder;
    private final ColumnRenderer columnRenderer;
    private final LabelRenderer labelRenderer;
    private final ReferenceGuard referenceGuard;

    private final EntityTypeRegistry entityTypes;

    public GridDataService(AppConfigStore appConfigStore, EntityManager entityManager,
                           FilterExecutor filterExecutor, EditorEntityBuilder editorEntityBuilder,
                           ColumnRenderer columnRenderer, ReferenceGuard referenceGuard,
                           GridSurfaceResolver gridSurfaces,
                           EntityTypeRegistry entityTypes, LabelRenderer labelRenderer) {
        this.entityTypes = entityTypes;
        this.labelRenderer = labelRenderer;
        this.appConfigStore = appConfigStore;
        this.gridSurfaces = gridSurfaces;
        this.entityManager = entityManager;
        this.filterExecutor = filterExecutor;
        this.editorEntityBuilder = editorEntityBuilder;
        this.columnRenderer = columnRenderer;
        this.referenceGuard = referenceGuard;
    }

    public record GridPagedResult(
            List<Map<String, Object>> items,
            long totalCount,
            int page,
            int pageSize,
            /** Count of rows matching the effective filter with userFilter
             *  stripped — drives the GRID row-count badge "(N of M)". */
            long baselineTotal
    ) {
        public int totalPages() {
            return pageSize == 0 ? 0 : (int) Math.ceil((double) totalCount / pageSize);
        }
    }

    @Transactional(readOnly = true)
    public GridPagedResult getGridData(String dataFormCode, String elementCode,
                                       Long entityId, Map<String, String> formState,
                                       int page, int pageSize) {
        return getGridData(dataFormCode, elementCode, entityId, formState, page, pageSize, null, null);
    }

    @Transactional(readOnly = true)
    public GridPagedResult getGridData(String dataFormCode, String elementCode,
                                       Long entityId, Map<String, String> formState,
                                       int page, int pageSize,
                                       FilterNode userFilter, List<SortField> userSort) {
        AppConfig config = appConfigStore.getAppConfig();
        // One place decides a GRID's rows (GridSurfaceResolver, G9a)
        GridSurfaceResolver.GridSurface surface = gridSurfaces.resolveRows(dataFormCode, elementCode, entityId);
        if (surface.noRows()) {
            // Children of a record that is not saved yet: none, no query (G9)
            return new GridPagedResult(List.of(), 0, page, pageSize, 0);
        }
        DataForm dataForm = surface.form();
        DataFormElement element = surface.element();
        EntityProvider provider = surface.provider();

        // Build transient editor entity from form state
        Class<?> editorEntityClass = resolveClass(dataForm.getEntity());
        Object editorEntity = null;
        if (entityId != null && formState != null && !formState.isEmpty()) {
            editorEntity = editorEntityBuilder.buildFromFormState(editorEntityClass, entityId, formState);
        } else if (entityId != null) {
            editorEntity = entityManager.find(editorEntityClass, entityId);
        }

        // Build expression context
        ExpressionContext context = new ExpressionContext();
        context.put("editor", editorEntity);
        context.put("formState", formState != null ? formState : Map.of());

        // Execute query with dynamic filter resolution
        Class<?> gridEntityClass = surface.entityClass();
        int offset = page * pageSize;
        FilterExecutor.PagedResult paged = filterExecutor.executePagedQuery(
                provider, gridEntityClass, offset, pageSize, context, userFilter,
                filterExecutor.sortByShownText(userSort, element.getTableColumns(), config.getEntityRenderers()));

        // Baseline count for the row-count badge (gridElement.md G1.6.9).
        // When userFilter is null, baseline equals totalCount (no second query
        // needed). Otherwise run a count over the effective filter with
        // userFilter stripped.
        long baselineTotal = userFilter == null
                ? paged.totalCount()
                : filterExecutor.countMatching(provider, gridEntityClass, context);

        // Build column renderers
        Map<String, Template> columnRenderers = new LinkedHashMap<>();
        for (TableColumn col : element.getTableColumns()) {
            if (col.getEntityRendererRef() != null) {
                EntityRenderer renderer = config.getEntityRenderers().get(col.getEntityRendererRef());
                if (renderer != null && renderer.getTemplate() != null) {
                    columnRenderers.put(col.getKey(), labelRenderer.compile(renderer.getTemplate()));
                }
            }
        }

        // Map results to rows
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Object entity : paged.items()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", columnRenderer.getId(entity));
            for (TableColumn col : element.getTableColumns()) {
                row.put(col.getKey(), columnRenderer.resolveAndRender(
                        entity, col.getKey(), columnRenderers.get(col.getKey())));
            }
            rows.add(row);
        }

        return new GridPagedResult(rows, paged.totalCount(), page, pageSize, baselineTotal);
    }

    @Transactional
    public void deleteGridEntity(String dataFormCode, String elementCode, Long entityId) {
        // One place decides a GRID's rows (GridSurfaceResolver, G9a)
        GridSurfaceResolver.GridSurface surface = gridSurfaces.resolve(dataFormCode, elementCode);
        // A read-only table only shows its rows (gridElement.md G9.8.4)
        if (surface.element().readOnlyGrid()) {
            throw new IllegalArgumentException("Table '" + elementCode + "' of form '" + dataFormCode
                    + "' is read-only");
        }
        Class<?> gridEntityClass = surface.entityClass();
        Object entity = entityManager.find(gridEntityClass, entityId);
        if (entity == null) {
            throw new IllegalArgumentException("Entity not found: " + gridEntityClass.getSimpleName() + " id=" + entityId);
        }
        // A row other rows still point at is not deleted (framework phase B)
        referenceGuard.checkNotReferenced(entity);
        entityManager.remove(entity);
    }

    /** The entity class of an entity type, from the {@link EntityTypeRegistry} (separation S2a2). */
    private Class<?> resolveClass(String entityType) {
        return entityTypes.classOf(entityType);
    }
}
