package sciens.cyrodracs.appconfig.service;

import com.samskivert.mustache.Mustache;
import com.samskivert.mustache.Template;
import jakarta.persistence.EntityManager;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.SingularAttribute;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.EntityOption;
import sciens.cyrodracs.appconfig.EntitySelectCandidates;
import sciens.cyrodracs.appconfig.FilterNode;
import sciens.cyrodracs.appconfig.FilterNodeType;
import sciens.cyrodracs.appconfig.FilterOperator;
import sciens.cyrodracs.appconfig.EntityProvider;
import sciens.cyrodracs.appconfig.EntityRenderer;

import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.DataFormEntityType;
import sciens.cyrodracs.expression.EditorEntityBuilder;
import sciens.cyrodracs.expression.ExpressionContext;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class EntitySelectService {

    private final AppConfigStore appConfigStore;
    private final EntityManager entityManager;
    private final FilterExecutor filterExecutor;
    private final EditorEntityBuilder editorEntityBuilder;

    private final EntityTypeRegistry entityTypes;

    public EntitySelectService(AppConfigStore appConfigStore, EntityManager entityManager,
                               FilterExecutor filterExecutor, EditorEntityBuilder editorEntityBuilder,
                               EntityTypeRegistry entityTypes) {
        this.entityTypes = entityTypes;
        this.appConfigStore = appConfigStore;
        this.entityManager = entityManager;
        this.filterExecutor = filterExecutor;
        this.editorEntityBuilder = editorEntityBuilder;
    }

    @Transactional(readOnly = true)
    public List<EntityOption> getOptions(String providerCode, String rendererCode) {
        return getOptions(providerCode, rendererCode, null, null, null);
    }

    /**
     * Up to this many candidates a reference field lists them all; above it
     * the field is searchable (`filteredEntitySelect.md` F9.1: one constant,
     * no administrator setting).
     */
    public static final int SEARCH_THRESHOLD = 50;

    @Transactional(readOnly = true)
    public List<EntityOption> getOptions(String providerCode, String rendererCode,
                                         String dataFormCode, Long entityId,
                                         Map<String, String> formState) {
        return candidates(providerCode, rendererCode, dataFormCode, entityId, formState,
                null, Integer.MAX_VALUE).getItems();
    }

    /**
     * The first {@code limit} candidates of a reference field and the number
     * of all that match (F9). {@code term} narrows by the renderer's search
     * fields (contains, any case, any of the fields), like the column-filter
     * picker; blank: no narrowing. The provider's filters work as for the
     * options, with the form context for a filter expression (F3).
     */
    @Transactional(readOnly = true)
    public EntitySelectCandidates candidates(String providerCode, String rendererCode,
                                             String dataFormCode, Long entityId,
                                             Map<String, String> formState,
                                             String term, int limit) {
        AppConfig config = appConfigStore.getAppConfig();
        if (config == null) {
            throw new IllegalStateException("AppConfig not loaded");
        }

        EntityProvider provider = config.getEntityProviders().get(providerCode);
        if (provider == null) {
            throw new IllegalArgumentException("EntityProvider not found: " + providerCode);
        }
        if (provider.getEntityType() == null) {
            throw new IllegalStateException("EntityProvider '" + providerCode + "' has no entityType");
        }

        EntityRenderer renderer = config.getEntityRenderers().get(rendererCode);
        if (renderer == null) {
            throw new IllegalArgumentException("EntityRenderer not found: " + rendererCode);
        }
        if (renderer.getTemplate() == null || renderer.getTemplate().isEmpty()) {
            throw new IllegalStateException("EntityRenderer '" + rendererCode + "' has no template");
        }

        Class<?> entityClass = resolveClass(provider.getEntityType());
        FilterNode search = searchFilter(renderer, term);

        FilterExecutor.PagedResult paged;
        if (provider.getFilterInjectableRef() != null && dataFormCode != null) {
            DataForm dataForm = config.getDataForms().get(dataFormCode);
            if (dataForm == null) {
                throw new IllegalArgumentException("DataForm not found: " + dataFormCode);
            }
            // A form without entity (a demo form) has no editor record
            Class<?> editorEntityClass = dataForm.getEntity() == null ? null
                    : resolveClass(dataForm.getEntity());
            Object editorEntity = null;
            if (editorEntityClass == null) {
                // nothing to build
            } else if (formState != null && !formState.isEmpty()) {
                editorEntity = editorEntityBuilder.buildFromFormState(editorEntityClass, entityId, formState);
            } else if (entityId != null) {
                editorEntity = entityManager.find(editorEntityClass, entityId);
            }

            ExpressionContext context = new ExpressionContext();
            context.put("editor", editorEntity);
            context.put("formState", formState != null ? formState : Map.of());

            paged = filterExecutor.executePagedQuery(provider, entityClass, 0, limit, context, search, null);
        } else {
            paged = filterExecutor.executePagedQuery(provider, entityClass, 0, limit, search, null);
        }

        Template template = Mustache.compiler().compile(renderer.getTemplate());

        List<EntityOption> options = new ArrayList<>();
        for (Object entity : paged.items()) {
            Long id = getId(entity);
            Map<String, Object> context = buildContext(entity, entityClass);
            String label = template.execute(context);
            options.add(new EntityOption(id, label));
        }
        return new EntitySelectCandidates(options, paged.totalCount());
    }

    /**
     * The matches of a searchable reference field (F9): the element names
     * the provider and renderer, so the browser sends only form, element,
     * the unsaved form values (for a filter with form context, F3) and the
     * typed term. At most {@link #SEARCH_THRESHOLD} items.
     */
    @Transactional(readOnly = true)
    public EntitySelectCandidates candidatesFor(String dataFormCode, String elementCode, Long entityId,
                                                Map<String, String> formState, String term, Integer size) {
        DataForm form = appConfigStore.getAppConfig().getDataForms().get(dataFormCode);
        if (form == null) throw new IllegalArgumentException("DataForm not found: " + dataFormCode);
        sciens.cyrodracs.appconfig.DataFormElement el = form.getElements().get(elementCode);
        if (el == null) throw new IllegalArgumentException("Element not found: " + dataFormCode + "." + elementCode);
        if (el.getEntityProviderRef() == null || el.getEntityRendererRef() == null) {
            throw new IllegalArgumentException("Not a reference field with provider and renderer: " + elementCode);
        }
        int limit = size == null || size <= 0 ? SEARCH_THRESHOLD : Math.min(size, SEARCH_THRESHOLD);
        return candidates(el.getEntityProviderRef(), el.getEntityRendererRef(),
                dataFormCode, entityId, formState, term, limit);
    }

    /** "Contains {@code term}" over the renderer's search fields; null when nothing narrows. */
    static FilterNode searchFilter(EntityRenderer renderer, String term) {
        if (term == null || term.isBlank() || renderer.getSearchFields().isEmpty()) return null;
        List<FilterNode> any = new ArrayList<>();
        for (String field : renderer.getSearchFields()) {
            FilterNode like = new FilterNode();
            like.setType(FilterNodeType.COMPARISON);
            like.setField(field);
            like.setOperator(FilterOperator.LIKE);
            like.setValue(FilterExecutor.containsPattern(term.trim()));
            any.add(like);
        }
        if (any.size() == 1) return any.get(0);
        FilterNode or = new FilterNode();
        or.setType(FilterNodeType.OR_GROUP);
        or.setChildren(any);
        return or;
    }

    /**
     * The text of one referenced record, rendered like an option, without
     * loading the candidate list (`filteredEntitySelect.md` F8: a locked
     * reference field shows its value as text). Empty when no record has
     * this id.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<String> renderOne(String providerCode, String rendererCode, Long id) {
        AppConfig config = appConfigStore.getAppConfig();
        EntityProvider provider = config.getEntityProviders().get(providerCode);
        if (provider == null || provider.getEntityType() == null) {
            throw new IllegalArgumentException("EntityProvider not found: " + providerCode);
        }
        EntityRenderer renderer = config.getEntityRenderers().get(rendererCode);
        if (renderer == null || renderer.getTemplate() == null || renderer.getTemplate().isEmpty()) {
            throw new IllegalArgumentException("EntityRenderer not found or without template: " + rendererCode);
        }
        Class<?> entityClass = resolveClass(provider.getEntityType());
        Object entity = entityManager.find(entityClass, id);
        if (entity == null) return java.util.Optional.empty();
        return java.util.Optional.of(Mustache.compiler().compile(renderer.getTemplate())
                .execute(buildContext(entity, entityClass)));
    }

    private Map<String, Object> buildContext(Object entity, Class<?> entityClass) {
        Map<String, Object> context = new LinkedHashMap<>();
        EntityType<?> metamodel = entityManager.getMetamodel().entity(entityClass);
        for (SingularAttribute<?, ?> attr : metamodel.getSingularAttributes()) {
            if ("id".equals(attr.getName())) continue;
            Object value = getProperty(entity, attr.getName());
            if (value != null) {
                if (isJpaEntity(value.getClass())) {
                    // Nested relationship: build a sub-context for Mustache {{relation.field}}
                    context.put(attr.getName(), buildContext(value, value.getClass()));
                } else {
                    context.put(attr.getName(), value.toString());
                }
            }
        }
        return context;
    }

    private boolean isJpaEntity(Class<?> clazz) {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            if (current.isAnnotationPresent(jakarta.persistence.Entity.class)) {
                return true;
            }
            current = current.getSuperclass();
        }
        return false;
    }

    private Object getProperty(Object entity, String fieldName) {
        String getterName = "get" + Character.toUpperCase(fieldName.charAt(0)) + fieldName.substring(1);
        for (Method method : entity.getClass().getMethods()) {
            if (method.getName().equals(getterName) && method.getParameterCount() == 0) {
                try {
                    return method.invoke(entity);
                } catch (ReflectiveOperationException e) {
                    return null;
                }
            }
        }
        return null;
    }

    private Long getId(Object entity) {
        try {
            Method getter = entity.getClass().getMethod("getId");
            return (Long) getter.invoke(entity);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Cannot read id from " + entity.getClass().getSimpleName(), e);
        }
    }

    /** The entity class of an entity type, from the {@link EntityTypeRegistry} (separation S2a2). */
    private Class<?> resolveClass(DataFormEntityType entityType) {
        return entityTypes.classOf(entityType.name());
    }
}
