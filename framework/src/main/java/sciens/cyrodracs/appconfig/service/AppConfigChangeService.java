package sciens.cyrodracs.appconfig.service;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.expression.InjectableExecutor;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Runs one configuration change as a unit (bug-fix plan B1).
 *
 * <p>Inside one transaction: the change is written, the tree is built
 * from the changed rows, and the change is rejected (rolled back) if the
 * build shows a problem that was not there before. Only after the commit
 * is the new tree swapped into {@link AppConfigStore}. So the database
 * and the live configuration never diverge, and a change can never leave
 * a configuration the backend cannot load.
 *
 * <p>Problems that already existed (e.g. an old duplicate row) never
 * block a change: only new ones count.
 */
@Service
public class AppConfigChangeService {

    private final AppConfigTreeBuilder treeBuilder;
    private final AppConfigStore store;
    private final EntityManager entityManager;
    private final InjectableExecutor injectableExecutor;
    private final ConfigIntegrityChecker checker;

    public AppConfigChangeService(AppConfigTreeBuilder treeBuilder, AppConfigStore store,
                                  EntityManager entityManager, InjectableExecutor injectableExecutor,
                                  ConfigIntegrityChecker checker) {
        this.checker = checker;
        this.treeBuilder = treeBuilder;
        this.store = store;
        this.entityManager = entityManager;
        this.injectableExecutor = injectableExecutor;
    }

    /**
     * Applies {@code change} and returns the new live configuration.
     *
     * @throws ConfigChangeRejectedException when the change introduces a
     *         configuration problem; nothing is written then
     */
    @Transactional
    public AppConfig apply(Runnable change) {
        Set<String> before = store.getIssues().stream()
                .map(ConfigIssue::key).collect(Collectors.toSet());
        change.run();
        entityManager.flush();
        AppConfigTreeBuilder.BuildResult result = treeBuilder.build();
        List<ConfigIssue> introduced = result.issues().stream()
                .filter(issue -> !before.contains(issue.key()))
                .toList();
        if (result.config() == null) {
            throw new ConfigChangeRejectedException(List.of(ConfigIssue.warning(
                    "NO_ROOT", null, "The change removes the configuration root")));
        }
        if (!introduced.isEmpty()) {
            throw new ConfigChangeRejectedException(introduced);
        }
        AppConfigTreeBuilder.BuildResult checked = result.withChecks(checker.check(result.config()));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                store.swap(checked);
                injectableExecutor.invalidateCache();
            }
        });
        return result.config();
    }

    /** A configuration change that would introduce problems; rolled back. */
    public static class ConfigChangeRejectedException extends RuntimeException {
        private final List<ConfigIssue> issues;

        public ConfigChangeRejectedException(List<ConfigIssue> issues) {
            super("Change rejected: " + issues.stream()
                    .map(ConfigIssue::message).collect(Collectors.joining("; ")));
            this.issues = issues;
        }

        public List<ConfigIssue> getIssues() {
            return issues;
        }
    }
}
