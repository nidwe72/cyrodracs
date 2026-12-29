package sciens.cyrodracs.graphql.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.AppInfo;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeRepository;

import sciens.cyrodracs.renderer.RendererPool;

import java.util.List;

@Controller
public class AppConfigQueryController {

    private final AppConfigStore store;
    private final AppConfigTypeRepository typeRepo;
    private final EntityTypeRegistry entityTypes;
    private final String appName;
    private final org.springframework.beans.factory.ObjectProvider<RendererPool> pool;

    public AppConfigQueryController(AppConfigStore store, AppConfigTypeRepository typeRepo,
                                    EntityTypeRegistry entityTypes,
                                    @Value("${cyrodracs.app.name:cyrodracs}") String appName,
                                    org.springframework.beans.factory.ObjectProvider<RendererPool> pool) {
        this.pool = pool;
        this.store = store;
        this.typeRepo = typeRepo;
        this.entityTypes = entityTypes;
        this.appName = appName;
    }

    /** The application's name (setting cyrodracs.app.name); the web app shows it as its title. */
    @QueryMapping
    public AppInfo appInfo() {
        return new AppInfo(appName);
    }

    /**
     * The entity type names of the application, alphabetical (R5-QB); the config editor's
     * entity drop-downs offer them (separation phase S2b).
     */
    @QueryMapping
    public List<String> entityTypeNames() {
        return entityTypes.names();
    }

    @QueryMapping
    public AppConfig appConfig() {
        return store.getAppConfig();
    }

    /**
     * Problems in the live configuration (load problems and integrity checks)
     * and, while the renderer pool is unhealthy, one warning
     * {@code RENDERER_POOL_UNHEALTHY} (renderables.md RN11, parley P102 A;
     * phase 1b-8): abandoned threads, the last problem and the failing
     * expressions.
     */
    @QueryMapping
    public List<sciens.cyrodracs.appconfig.ConfigIssue> configIssues() {
        List<sciens.cyrodracs.appconfig.ConfigIssue> issues = store.getIssues();
        sciens.cyrodracs.appconfig.ConfigIssue health = poolHealthIssue(pool.getIfAvailable());
        if (health == null) return issues;
        List<sciens.cyrodracs.appconfig.ConfigIssue> out = new java.util.ArrayList<>(issues == null ? List.of() : issues);
        out.add(health);
        return out;
    }

    /** The warning for an unhealthy renderer pool (P102 A); null when healthy or without a pool. */
    static sciens.cyrodracs.appconfig.ConfigIssue poolHealthIssue(RendererPool pool) {
        if (pool == null) return null;
        RendererPool.Health h = pool.health();
        if (h.healthy()) return null;
        StringBuilder m = new StringBuilder("The renderer pool is unhealthy: ").append(h.abandoned())
                .append(" of at most ").append(h.maxAbandoned()).append(" runner threads abandoned");
        if (h.lastProblem() != null) m.append("; last problem: ").append(h.lastProblem());
        if (!h.failingExpressions().isEmpty()) m.append("; failing expressions: ").append(h.failingExpressions());
        m.append(". Java pieces and expression rules give error pieces until an abandoned run ends.");
        return sciens.cyrodracs.appconfig.ConfigIssue.warning("RENDERER_POOL_UNHEALTHY", null, m.toString());
    }

    @QueryMapping
    public List<AppConfigTypeEntity> appConfigTypes() {
        return typeRepo.findAll();
    }

    /**
     * The constants of the enum class named by a type's {@code java_type}. A type that
     * is picked from a list but whose {@code java_type} is not an enum answers an empty
     * list (separation S2c: the entity type kinds store text, {@code java.lang.String};
     * their names come from {@link #entityTypeNames()}).
     */
    @QueryMapping
    public List<String> appConfigTypeEnumValues(@Argument String typeCode) {
        var type = typeRepo.findByCode(typeCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown type: " + typeCode));
        if (!type.isEnumType() || type.getJavaType() == null) {
            throw new IllegalArgumentException("Type " + typeCode + " is not an enum type");
        }
        try {
            Class<?> enumClass = Class.forName(type.getJavaType());
            if (!enumClass.isEnum()) {
                return List.of();
            }
            return sciens.cyrodracs.graphql.EnumConstants.offered(enumClass).stream()
                    .map(Enum::name)
                    .toList();
        } catch (ClassNotFoundException e) {
            throw new RuntimeException("Enum class not found: " + type.getJavaType(), e);
        }
    }
}
