package sciens.cyrodracs.appconfig.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.EntityProvider;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.FilterNode;
import sciens.cyrodracs.appconfig.ProviderListItem;
import sciens.cyrodracs.appconfig.ProviderListPage;

import java.lang.reflect.Method;
import sciens.cyrodracs.renderer.RenderContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The generic list query (`widgetLibrary.md` WG5.2): a list asked by
 * name, for coded forms ({@code ProviderList(name, renderer)} in the web
 * library's core, WG5.3). App fields keep asking by element
 * ({@code entitySelectCandidates}, the evaluation), so the server adds the
 * field's filter there.
 *
 * <p>The caller names a provider and a renderer by code, never template
 * text; the renderer must fit the provider (same entity type). Search and
 * filter run over the whole table, the page only limits how many matches
 * come back; the page size is capped at {@link #MAX_PAGE_SIZE}. Without a
 * form the provider's filter follows the list-view rule (bug-fix plan B4,
 * {@link FilterExecutor#listViewFilter}): its fixed conditions only; a
 * provider that filters by expression is flagged in the answer
 * ({@code formFiltered}). Names with the reserved prefix {@code cy:} are
 * the framework's built-in lists ({@link BuiltInLists}).
 *
 * <p>Who may see which records is not checked here: the roadmap track
 * "Logins and permissions" (WG5.5).
 */
@Service
public class ProviderListService {

    /** The page size when the caller names none. */
    public static final int DEFAULT_PAGE_SIZE = 25;
    /**
     * The most items one page carries: the searchable select's limit
     * ({@link EntitySelectService#SEARCH_THRESHOLD}, `filteredEntitySelect.md`
     * F9.1; ProviderListServiceTest checks they are equal).
     */
    public static final int MAX_PAGE_SIZE = 50;

    private final AppConfigStore appConfigStore;
    private final FilterExecutor filterExecutor;
    private final EntityTypeRegistry entityTypes;
    private final RendererLabels rendererLabels;

    public ProviderListService(AppConfigStore appConfigStore, FilterExecutor filterExecutor,
                               EntityTypeRegistry entityTypes, RendererLabels rendererLabels) {
        this.appConfigStore = appConfigStore;
        this.filterExecutor = filterExecutor;
        this.entityTypes = entityTypes;
        this.rendererLabels = rendererLabels;
    }

    /** What an entity provider's list runs: the rows (provider with the list-view filter), renderer, search. */
    record EntityPlan(EntityProvider rows, EntityRenderer renderer, FilterNode search, boolean formFiltered) {}

    /**
     * Page {@code page} (zero-based, null = 0) of list {@code provider}
     * drawn by {@code renderer}, narrowed by {@code search} (contains, any
     * case; blank = all), at most {@code size} items (null = {@link
     * #DEFAULT_PAGE_SIZE}, capped at {@link #MAX_PAGE_SIZE}).
     */
    @Transactional(readOnly = true)
    public ProviderListPage list(String provider, String renderer, String search, Integer page, Integer size) {
        int p = page == null ? 0 : page;
        if (p < 0) throw new ProviderListRefusedException("Page " + p + " is negative; pages count from 0");
        int s = pageSize(size);
        long offset = (long) p * s;
        if (offset > Integer.MAX_VALUE) throw new ProviderListRefusedException("Page " + p + " is too far");
        if (provider == null || provider.isBlank()) throw new ProviderListRefusedException("No provider named");
        if (renderer == null || renderer.isBlank()) throw new ProviderListRefusedException("No renderer named");

        if (BuiltInLists.isReserved(provider)) {
            return builtIn(provider, renderer, search, p, s);
        }
        AppConfig config = appConfigStore.getAppConfig();
        if (config == null) throw new IllegalStateException("AppConfig not loaded");
        EntityPlan plan = plan(config, provider, renderer, search);

        Class<?> entityClass = entityTypes.classOf(plan.rows().getEntityType());
        FilterExecutor.PagedResult paged = filterExecutor.executePagedQuery(
                plan.rows(), entityClass, (int) offset, s, plan.search(), null);
        // Plain text by the renderer's tree (renderables.md RN7.2, phase 1b-8)
        List<String> labels = rendererLabels.plain(plan.renderer(), paged.items(), RenderContext.PLAIN);
        List<ProviderListItem> items = new ArrayList<>();
        for (int i = 0; i < paged.items().size(); i++) {
            items.add(ProviderListItem.record(idOf(paged.items().get(i)), labels.get(i)));
        }
        return new ProviderListPage(items, paged.totalCount(), p, s, plan.formFiltered());
    }

    /** The page size the server uses for a requested {@code size}: default, at least 1, at most the cap. */
    static int pageSize(Integer size) {
        if (size == null) return DEFAULT_PAGE_SIZE;
        if (size <= 0) throw new ProviderListRefusedException("Page size " + size + " must be at least 1");
        return Math.min(size, MAX_PAGE_SIZE);
    }

    /**
     * Resolves an entity provider's list: refuses an unknown provider or
     * renderer, a renderer without tree and template and a renderer of another
     * entity type; the rows follow the list-view rule (B4).
     */
    static EntityPlan plan(AppConfig config, String providerCode, String rendererCode, String search) {
        EntityProvider provider = config.getEntityProviders().get(providerCode);
        if (provider == null) throw new ProviderListRefusedException("Unknown provider '" + providerCode + "'");
        if (provider.getEntityType() == null) {
            throw new ProviderListRefusedException("Provider '" + providerCode + "' has no entity type");
        }
        EntityRenderer renderer = config.getEntityRenderers().get(rendererCode);
        if (renderer == null) throw new ProviderListRefusedException("Unknown renderer '" + rendererCode + "'");
        if (!RendererLabels.canDraw(renderer)) {
            throw new ProviderListRefusedException("Renderer '" + rendererCode + "' has no tree and no template");
        }
        if (!Objects.equals(provider.getEntityType(), renderer.getEntityType())) {
            throw new ProviderListRefusedException("Renderer '" + rendererCode + "' does not fit provider '"
                    + providerCode + "': it draws " + renderer.getEntityType() + ", the provider lists "
                    + provider.getEntityType());
        }
        EntityProvider rows = new EntityProvider();
        rows.setCode(provider.getCode());
        rows.setEntityType(provider.getEntityType());
        rows.setFilter(FilterExecutor.listViewFilter(provider));
        rows.setSortFields(provider.getSortFields());
        return new EntityPlan(rows, renderer, EntitySelectService.searchFilter(renderer, search),
                ConfigIntegrityChecker.usesExpression(provider));
    }

    /** A built-in list: all its entries, narrowed by the search over code and label, then the page. */
    static ProviderListPage builtIn(String name, String renderer, String search, int page, int size) {
        List<ProviderListItem> all = BuiltInLists.entries(name, renderer);
        String term = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        List<ProviderListItem> matches = term.isEmpty() ? all : all.stream()
                .filter(i -> i.getCode().toLowerCase(Locale.ROOT).contains(term)
                        || i.getLabel().toLowerCase(Locale.ROOT).contains(term))
                .toList();
        long from = Math.min((long) page * size, matches.size());
        long to = Math.min(from + size, matches.size());
        return new ProviderListPage(new ArrayList<>(matches.subList((int) from, (int) to)),
                matches.size(), page, size, false);
    }

    private static Long idOf(Object entity) {
        try {
            Method getter = entity.getClass().getMethod("getId");
            return (Long) getter.invoke(entity);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read id from " + entity.getClass().getSimpleName(), e);
        }
    }
}
