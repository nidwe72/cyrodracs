package sciens.cyrodracs.appconfig;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import sciens.cyrodracs.appconfig.service.AppConfigTreeBuilder;
import sciens.cyrodracs.appconfig.service.ConfigIntegrityChecker;
import sciens.cyrodracs.appconfig.service.AppConfigTypeSeeder;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Application-scoped singleton holding the live AppConfig tree.
 *
 * <p>Loaded once at startup (after the seeder runs). After a configuration
 * change, {@link sciens.cyrodracs.appconfig.service.AppConfigChangeService}
 * swaps in the tree it built inside the change's transaction, once that
 * transaction has committed; a tree built before the live one is never swapped
 * in (the build number, {@link AppConfigTreeBuilder.BuildResult#sequence()}). Each swap increases the {@linkplain #getVersion()
 * version}, which open screens compare to notice a changed configuration.
 */
@Component
public class AppConfigStore {

    private static final Logger log = LoggerFactory.getLogger(AppConfigStore.class);

    private final AppConfigTreeBuilder treeBuilder;
    private final ConfigIntegrityChecker checker;
    // Injected only to guarantee the seeder runs before this bean's @PostConstruct
    @SuppressWarnings("unused")
    private final AppConfigTypeSeeder seeder;

    /** Differs per backend start, so versions from before a restart never match. */
    private final String startupId = UUID.randomUUID().toString().substring(0, 8);
    private final AtomicLong counter = new AtomicLong();

    private volatile AppConfig appConfig;
    private volatile List<ConfigIssue> issues = List.of();
    private volatile String version;
    private volatile ConfigReferenceIndex references = ConfigReferenceIndex.EMPTY;
    /** The build number of the live tree ({@link AppConfigTreeBuilder.BuildResult#sequence()}); 0 before the first swap. */
    private long liveSequence;

    public AppConfigStore(AppConfigTreeBuilder treeBuilder, ConfigIntegrityChecker checker,
                          AppConfigTypeSeeder seeder) {
        this.treeBuilder = treeBuilder;
        this.checker = checker;
        this.seeder = seeder;
    }

    @PostConstruct
    public void load() {
        reload();
    }

    /** Rebuilds from the database and swaps the result in. */
    public void reload() {
        AppConfigTreeBuilder.BuildResult result = treeBuilder.build();
        swap(result.withChecks(checker.check(result.config())));
    }

    /**
     * Makes a built configuration the live one, unless the live one was built
     * later (BUG-swap, decided A, phase 3-7): changes swap their trees in
     * {@code afterCommit}, and two of them may arrive in any order; a result
     * whose {@linkplain AppConfigTreeBuilder.BuildResult#sequence() build
     * number} is not higher than the live tree's is dropped (logged), so an
     * older tree never replaces a newer one. Returns true when swapped in.
     */
    public synchronized boolean swap(AppConfigTreeBuilder.BuildResult result) {
        if (result.sequence() <= liveSequence) {
            log.info("Configuration build {} not swapped in: the live tree is build {} (built later)",
                    result.sequence(), liveSequence);
            return false;
        }
        this.liveSequence = result.sequence();
        this.version = startupId + ":" + counter.incrementAndGet();
        if (result.config() != null) result.config().setVersion(version);
        this.appConfig = result.config();
        this.issues = result.all();
        this.references = result.references();
        for (ConfigIssue issue : issues) {
            log.warn("Configuration {} {}: {}", issue.severity(), issue.code(), issue.message());
        }
        return true;
    }

    public AppConfig getAppConfig() {
        return appConfig;
    }

    /** Problems found in the live configuration: skipped pieces and integrity warnings. */
    public List<ConfigIssue> getIssues() {
        return issues;
    }

    /**
     * Who points at which code in the live configuration (formDesigner.md
     * DS6.3; phase D1a): renewed with every swap.
     */
    public ConfigReferenceIndex getReferences() {
        return references;
    }

    /** "start id:counter"; changes with every swap, never repeats across restarts. */
    public String getVersion() {
        return version;
    }
}
