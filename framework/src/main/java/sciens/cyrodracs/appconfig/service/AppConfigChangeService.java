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
import java.util.Map;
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
 * a configuration the backend cannot load. Two changes may reach their
 * {@code afterCommit} in either order; the store swaps in only a tree built
 * after the live one (BUG-swap, decided A, phase 3-7:
 * {@link AppConfigTreeBuilder.BuildResult#sequence()}), so the later change's
 * tree stays live.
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
    private final ConfigEditLog editLog;

    public AppConfigChangeService(AppConfigTreeBuilder treeBuilder, AppConfigStore store,
                                  EntityManager entityManager, InjectableExecutor injectableExecutor,
                                  ConfigIntegrityChecker checker, ConfigEditLog editLog) {
        this.checker = checker;
        this.editLog = editLog;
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
        return applyChecked(change);
    }

    /**
     * {@link #apply(Runnable)} as one step of an editor session
     * (renderables.md RN7.3, formDesigner.md DS5.3–DS5.5; phase 1b-6): the
     * version the step was made on must be the live one (FD25 A, else
     * {@link ConfigVersionConflictException}); before the session's first
     * change its copy is taken (FD23 A); the rows the change wrote become one
     * step of the session's undo log (FD24 A). Without {@code edit} (or
     * without a session in it) it is {@link #apply(Runnable)}.
     */
    @Transactional
    public AppConfig apply(Runnable change, ConfigEdit edit) {
        if (edit == null) return applyChecked(change);
        checkVersion(edit);
        editLog.touch(edit.session());
        Map<Long, ConfigEditLog.Row> before = editLog.rows();
        AppConfig config = applyChecked(change);
        editLog.record(edit.session(), edit.step(), before, editLog.rows());
        return config;
    }

    /**
     * Undoes ({@code undo}) or redoes the next step of the session's undo log
     * (FD24 A) as one change: checked like any change, not logged itself.
     */
    @Transactional
    public AppConfig undoOrRedo(ConfigEdit edit, boolean undo) {
        checkVersion(edit);
        return applyChecked(() -> {
            entityManager.flush();
            editLog.undoOrRedo(edit.session(), undo);
            entityManager.clear();
        });
    }

    /** Puts the configuration back to the session's copy (FD23 A), checked like any change. */
    @Transactional
    public AppConfig restore(ConfigEdit edit) {
        checkVersion(edit);
        return applyChecked(() -> {
            entityManager.flush();
            editLog.restore(edit.session());
            entityManager.clear();
        });
    }

    private void checkVersion(ConfigEdit edit) {
        if (edit.version() != null && !edit.version().equals(store.getVersion())) {
            throw new ConfigVersionConflictException(edit.version(), store.getVersion());
        }
    }

    private AppConfig applyChecked(Runnable change) {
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

    /**
     * An edit made on an older configuration version than the live one
     * (formDesigner.md DS5.5, FD25 A): changed elsewhere (another tab or
     * editor, a backend restart). Nothing is written; the editor reloads.
     */
    public static class ConfigVersionConflictException extends RuntimeException {
        public ConfigVersionConflictException(String sent, String live) {
            super("The configuration was changed elsewhere (another tab, another editor or a backend restart):"
                    + " this step was made on version " + sent + ", the live one is " + live
                    + ". Nothing was saved; reload, then repeat the step.");
        }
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
