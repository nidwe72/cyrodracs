package sciens.cyrodracs.renderer;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The renderer pool (renderables.md RN6.4, parley P26 A, P39 A, P53 A; phase
 * 1b-5): the threads that run Java pieces and expression rules of renderer
 * pieces, separate from the form rules' {@code InjectableExecutor} (4
 * threads, no queue, 100 ms), so renderers never starve form rules.
 *
 * <ul>
 *   <li><b>Pool and queue</b>: {@code pool-size} worker threads (daemons)
 *       and a queue of {@code queue-size}. A run waits in the queue instead
 *       of failing at once; a full queue gives "renderer pool busy".</li>
 *   <li><b>Coordinator and watchdog</b>: the request thread hands each run
 *       to a worker ({@link #run}) and waits at most {@code run-timeout-ms}
 *       from the moment the run starts, and never beyond the call's
 *       {@link RenderBudget} ({@code page-budget-ms}). A run that waited in
 *       the queue until the budget ran out never starts.</li>
 *   <li><b>Abandoned threads</b>: a run that overruns its limit is
 *       interrupted and its thread <i>abandoned</i> (Java cannot stop it);
 *       the pool adds a thread in its place, up to {@code max-abandoned}
 *       abandoned threads. When an abandoned run ends at last, its slot frees
 *       and the pool shrinks back.</li>
 *   <li><b>At the cap</b> (P53 A): every run gives an error piece at once
 *       ("renderer pool exhausted"), an ERROR log line (once per render
 *       call) and the {@link #health() health flag} turns unhealthy until a
 *       slot frees.</li>
 *   <li><b>Failing expressions are marked</b>: each failure (throws,
 *       overruns, returns what it may not) is counted per expression code in
 *       {@link #health()}.</li>
 * </ul>
 *
 * Settings (Spring properties, P39 A): {@code cyrodracs.renderer.run-timeout-ms}
 * (250), {@code page-budget-ms} (2000), {@code max-abandoned} (4),
 * {@code pool-size} (4), {@code queue-size} (100), and the output cap of one
 * run {@code max-pieces} (200) and {@code max-chars} (10000). Threads are
 * made only when a run needs one, so an app that renders no Java piece has
 * none.
 */
@Component
public class RendererPool {

    private static final Logger log = LoggerFactory.getLogger(RendererPool.class);

    /**
     * The pool's settings.
     *
     * @param runTimeoutMs time limit of one run, from its start
     * @param pageBudgetMs time budget of one render call
     * @param maxAbandoned the most abandoned threads before every run fails at once
     * @param poolSize     worker threads
     * @param queueSize    runs that may wait for a worker
     * @param maxPieces    the most pieces one run may return (nested pieces counted)
     * @param maxChars     the most characters of words one run may return
     */
    public record Settings(long runTimeoutMs, long pageBudgetMs, int maxAbandoned, int poolSize, int queueSize,
                           int maxPieces, int maxChars) {
        /** The defaults of the Spring properties. */
        public static final Settings DEFAULTS = new Settings(250, 2000, 4, 4, 100, 200, 10_000);

        public Settings {
            if (poolSize < 1 || queueSize < 1 || maxAbandoned < 0 || runTimeoutMs < 1 || pageBudgetMs < 1) {
                throw new IllegalArgumentException("invalid renderer pool settings: " + this);
            }
        }
    }

    /**
     * What one run gave: its value, or a failure with a short word for the
     * error piece ({@code shown}) and a message for the log line.
     */
    public record Run<T>(T value, String shown, String message) {
        public boolean ok() { return shown == null; }

        static <T> Run<T> done(T value) { return new Run<>(value, null, null); }

        static <T> Run<T> failed(String shown, String message) { return new Run<>(null, shown, message); }
    }

    /**
     * The health flag (P53 A) and the marked expressions: healthy while fewer
     * than {@code maxAbandoned} threads are abandoned; the last problem; per
     * expression code the number of failed runs.
     */
    public record Health(boolean healthy, int abandoned, int maxAbandoned, String lastProblem,
                         Map<String, Integer> failingExpressions) {}

    private final Settings settings;
    private final ThreadPoolExecutor executor;
    private final AtomicInteger abandoned = new AtomicInteger();
    private final AtomicInteger threadNumber = new AtomicInteger();
    private final Map<String, Integer> failures = new ConcurrentHashMap<>();
    private volatile String lastProblem;

    /** The Spring bean, from the properties {@code cyrodracs.renderer.*}. */
    @Autowired
    public RendererPool(@Value("${cyrodracs.renderer.run-timeout-ms:250}") long runTimeoutMs,
                        @Value("${cyrodracs.renderer.page-budget-ms:2000}") long pageBudgetMs,
                        @Value("${cyrodracs.renderer.max-abandoned:4}") int maxAbandoned,
                        @Value("${cyrodracs.renderer.pool-size:4}") int poolSize,
                        @Value("${cyrodracs.renderer.queue-size:100}") int queueSize,
                        @Value("${cyrodracs.renderer.max-pieces:200}") int maxPieces,
                        @Value("${cyrodracs.renderer.max-chars:10000}") int maxChars) {
        this(new Settings(runTimeoutMs, pageBudgetMs, maxAbandoned, poolSize, queueSize, maxPieces, maxChars));
    }

    public RendererPool(Settings settings) {
        this.settings = settings;
        this.executor = new ThreadPoolExecutor(settings.poolSize(), settings.poolSize(), 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(settings.queueSize()), runnable -> {
                    Thread t = new Thread(runnable, "renderer-runner-" + threadNumber.incrementAndGet());
                    t.setDaemon(true);
                    return t;
                });
        executor.allowCoreThreadTimeOut(true);
    }

    public Settings settings() { return settings; }

    /** A budget for one render call ({@code page-budget-ms}). */
    public RenderBudget newBudget() {
        return new RenderBudget(settings.pageBudgetMs());
    }

    /** The health flag and the marked expressions (P53 A). */
    public Health health() {
        int now = abandoned.get();
        return new Health(now < settings.maxAbandoned(), now, settings.maxAbandoned(), lastProblem,
                Map.copyOf(new TreeMap<>(failures)));
    }

    /** Marks an expression as failing (counted in {@link #health()}). */
    void markFailure(String expressionCode, String message) {
        if (expressionCode != null) failures.merge(expressionCode, 1, Integer::sum);
        lastProblem = message;
    }

    /** The worker threads right now (abandoned ones included). */
    int threads() {
        return executor.getPoolSize();
    }

    /**
     * Runs a task on a worker under the watchdog (the coordinator's hand-off).
     *
     * @param what   names the run in messages ("Java piece 'price' (expression 'eventPrice')")
     * @param budget the call's budget; null: one {@code page-budget-ms} for this run alone
     */
    public <T> Run<T> run(String what, Callable<T> task, RenderBudget budget) {
        RenderBudget b = budget == null ? newBudget() : budget;
        if (b.isCancelled()) {
            return Run.failed("page budget used up", what + ": the request was dropped, the rest of its budget is cancelled");
        }
        int abandonedNow = abandoned.get();
        if (abandonedNow >= settings.maxAbandoned()) {
            String message = what + ": the renderer pool is exhausted (" + abandonedNow
                    + " abandoned threads, the cap is " + settings.maxAbandoned()
                    + "); Java pieces give error pieces until an abandoned run ends";
            lastProblem = message;
            if (b.firstExhaustion()) log.error(message);
            return Run.failed("renderer pool exhausted", message);
        }
        long remaining = b.remainingMs();
        if (remaining <= 0) {
            return Run.failed("page budget used up", what + ": the render call's budget of " + b.budgetMs()
                    + " ms ran out before this run");
        }
        Job<T> job = new Job<>(task);
        Future<T> future;
        try {
            future = executor.submit(job);
        } catch (RejectedExecutionException e) {
            String message = what + ": the renderer pool is busy (" + settings.poolSize() + " threads, "
                    + settings.queueSize() + " waiting runs)";
            lastProblem = message;
            return Run.failed("renderer pool busy", message);
        }
        boolean budgetCut = false;
        try {
            if (!job.started.await(remaining, TimeUnit.MILLISECONDS) && job.abortBeforeStart()) {
                future.cancel(false);
                if (future instanceof Runnable r) executor.remove(r);
                return Run.failed("page budget used up", what + ": waited for a free thread until the render call's"
                        + " budget of " + b.budgetMs() + " ms ran out");
            }
            long limit = settings.runTimeoutMs();
            long left = Math.min(limit, Math.max(1, b.remainingMs()));
            budgetCut = left < limit;
            return Run.done(future.get(left, TimeUnit.MILLISECONDS));
        } catch (TimeoutException e) {
            abandon(job, future);
            if (budgetCut) {
                return Run.failed("page budget used up", what + ": the render call's budget of " + b.budgetMs()
                        + " ms ran out during this run; its thread is abandoned");
            }
            return Run.failed("took longer than " + settings.runTimeoutMs() + " ms", what + " took longer than "
                    + settings.runTimeoutMs() + " ms; its result is not used, its thread is abandoned (an interrupt"
                    + " was sent; code that ignores it keeps the thread)");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            return Run.failed("failed", what + " failed: " + cause);
        } catch (InterruptedException e) {
            abandon(job, future);
            Thread.currentThread().interrupt();
            return Run.failed("interrupted", what + ": the request thread was interrupted");
        }
    }

    /** Abandons a run that overran: counted, its thread replaced, then interrupted. */
    private void abandon(Job<?> job, Future<?> future) {
        if (job.abandon()) {
            int now = abandoned.incrementAndGet();
            resize();
            log.warn("Renderer pool: a run overran its limit; its thread is abandoned ({} of at most {})", now,
                    settings.maxAbandoned());
        }
        future.cancel(true);
    }

    /** An abandoned run ended at last: its slot frees, the pool shrinks back. */
    private void released() {
        int now = abandoned.decrementAndGet();
        resize();
        log.info("Renderer pool: an abandoned run ended; {} abandoned threads left", now);
    }

    /** Keeps {@code pool-size} live workers beside the abandoned ones. */
    private synchronized void resize() {
        int target = settings.poolSize() + abandoned.get();
        if (target > executor.getMaximumPoolSize()) {
            executor.setMaximumPoolSize(target);
            executor.setCorePoolSize(target);
        } else {
            executor.setCorePoolSize(target);
            executor.setMaximumPoolSize(target);
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    /** One run: knows whether it started, finished or was abandoned. */
    private final class Job<T> implements Callable<T> {
        final Callable<T> task;
        final CountDownLatch started = new CountDownLatch(1);
        private boolean running;
        private boolean finished;
        private boolean abandonedRun;
        private boolean aborted;

        Job(Callable<T> task) {
            this.task = task;
        }

        @Override
        public T call() throws Exception {
            synchronized (this) {
                if (aborted) return null;
                running = true;
            }
            started.countDown();
            try {
                return task.call();
            } finally {
                boolean release;
                synchronized (this) {
                    finished = true;
                    release = abandonedRun;
                }
                if (release) released();
            }
        }

        /** True when the run had not started and now never will. */
        synchronized boolean abortBeforeStart() {
            if (running) return false;
            aborted = true;
            return true;
        }

        /** True when the run is still going and is now abandoned. */
        synchronized boolean abandon() {
            if (finished || !running) return false;
            abandonedRun = true;
            return true;
        }
    }
}
