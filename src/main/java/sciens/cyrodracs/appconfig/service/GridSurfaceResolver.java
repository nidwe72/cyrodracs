package sciens.cyrodracs.appconfig.service;

import org.springframework.stereotype.Component;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.EntityProvider;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.DataFormEntityType;
import sciens.cyrodracs.appconfig.FilterNode;
import sciens.cyrodracs.appconfig.FilterNodeType;
import sciens.cyrodracs.appconfig.FilterOperator;

/**
 * Decides in one place which rows a form's GRID shows: its entity class,
 * the provider to query and whether there can be rows at all
 * (`gridElement.md` G9.6, "one helper"; framework phase G9a). Every
 * service that reads a GRID's rows goes through it: rows, row-count
 * baseline and delete ({@link GridDataService}), pending dot-paths,
 * enum values, column filters, picker candidates and the config check.
 *
 * <p>The GRID's {@code entityProviderRef} names entity, filters and sort.
 * With a {@code parentReference} (G9b) the rows are only the edited
 * record's children: {@link #resolveRows} ANDs "{@code <parentReference>.id
 * = parent id}" onto the provider's filter, and an unsaved parent has no
 * rows at all. The form-derived entity type (G9c) comes here too.
 */
@Component
public class GridSurfaceResolver {

    private final AppConfigStore appConfigStore;
    private final EntityTypeRegistry entityTypes;

    public GridSurfaceResolver(AppConfigStore appConfigStore, EntityTypeRegistry entityTypes) {
        this.appConfigStore = appConfigStore;
        this.entityTypes = entityTypes;
    }

    /**
     * What a GRID shows.
     *
     * @param provider the provider to query (filters, sort)
     * @param noRows   true when the GRID can show no stored rows at all;
     *                 callers return nothing without a query
     */
    public record GridSurface(DataForm form, DataFormElement element, Class<?> entityClass,
                              EntityProvider provider, boolean noRows) {}

    /**
     * The rows of GRID {@code elementCode} while the record {@code parentId}
     * is edited ({@code null}: not saved yet). With a parent reference the
     * provider is a copy whose filter keeps only that record's children;
     * for an unsaved record {@code noRows} is true and the filter matches
     * nothing ({@code id IS NULL}, never true), so services that only take
     * a provider show no rows either, and rows whose reference is empty
     * (orphans) never appear.
     */
    public GridSurface resolveRows(String dataFormCode, String elementCode, Long parentId) {
        GridSurface surface = resolve(dataFormCode, elementCode);
        String ref = surface.element().getParentReference();
        if (ref == null || ref.isBlank()) return surface;
        FilterNode parentCondition = parentId == null
                ? comparison("id", FilterOperator.IS_NULL, null)
                : comparison(ref + ".id", FilterOperator.EQUALS, String.valueOf(parentId));
        EntityProvider original = surface.provider();
        EntityProvider effective = new EntityProvider();
        effective.setId(original.getId());
        effective.setCode(original.getCode());
        effective.setEntityType(original.getEntityType());
        effective.setFilterInjectableRef(original.getFilterInjectableRef());
        effective.setSortFields(original.getSortFields());
        effective.setFilter(FilterExecutor.mergeFilters(original.getFilter(), parentCondition));
        return new GridSurface(surface.form(), surface.element(), surface.entityClass(), effective, parentId == null);
    }

    private static FilterNode comparison(String field, FilterOperator operator, String value) {
        FilterNode node = new FilterNode();
        node.setType(FilterNodeType.COMPARISON);
        node.setField(field);
        node.setOperator(operator);
        node.setValue(value);
        return node;
    }

    /**
     * The GRID itself, without a parent (deleting a row by id, column
     * metadata); throws on a broken configuration.
     */
    public GridSurface resolve(String dataFormCode, String elementCode) {
        AppConfig config = appConfigStore.getAppConfig();
        if (config == null) {
            throw new IllegalStateException("AppConfig not loaded");
        }
        DataForm form = config.getDataForms().get(dataFormCode);
        if (form == null) {
            throw new IllegalArgumentException("DataForm not found: " + dataFormCode);
        }
        DataFormElement element = form.getElements().get(elementCode);
        if (element == null || element.getType() != DataFormElementType.GRID) {
            throw new IllegalArgumentException("GRID element not found: " + elementCode);
        }
        EntityProvider provider = effectiveProvider(config, element);
        if (provider == null) {
            if (element.getEntityProviderRef() != null) {
                throw new IllegalStateException(
                        "EntityProvider '" + element.getEntityProviderRef() + "' not found or has no entityType");
            }
            throw new IllegalStateException("GRID element '" + elementCode
                    + "' has neither entityProviderRef nor a dataFormRef with an entity");
        }
        Class<?> entityClass = entityTypes.classOf(provider.getEntityType().name());
        return new GridSurface(form, element, entityClass, provider, false);
    }

    /**
     * The surface of a GRID element, or null when the configuration does not
     * say which entities it shows (for the config check, which reports that
     * case itself instead of failing). Static: the config check runs while
     * the configuration is being loaded and must not depend on the store;
     * the caller passes the entity-type registry.
     */
    public static GridSurface resolveOrNull(AppConfig config, DataForm form, DataFormElement element,
                                            EntityTypeRegistry entityTypes) {
        EntityProvider provider = effectiveProvider(config, element);
        if (provider == null) return null;
        Class<?> entityClass = classOrNull(entityTypes, provider.getEntityType());
        if (entityClass == null) return null;
        return new GridSurface(form, element, entityClass, provider, false);
    }

    /**
     * The provider a GRID's rows come from: its {@code entityProviderRef};
     * without one, a plain provider of its row form's entity (no filter,
     * sorted by id), G9.6. Null when neither says which entity.
     */
    static EntityProvider effectiveProvider(AppConfig config, DataFormElement element) {
        if (element.getEntityProviderRef() != null) {
            EntityProvider provider = config.getEntityProviders().get(element.getEntityProviderRef());
            return provider == null || provider.getEntityType() == null ? null : provider;
        }
        DataForm rowForm = element.getDataFormRef() == null ? null
                : config.getDataForms().get(element.getDataFormRef());
        if (rowForm == null || rowForm.getEntity() == null) return null;
        EntityProvider plain = new EntityProvider();
        plain.setCode(element.getCode() + " (rows of form " + rowForm.getCode() + ")");
        plain.setEntityType(rowForm.getEntity());
        return plain;
    }

    private static Class<?> classOrNull(EntityTypeRegistry entityTypes, DataFormEntityType entityType) {
        return entityTypes.contains(entityType.name()) ? entityTypes.classOf(entityType.name()) : null;
    }
}
