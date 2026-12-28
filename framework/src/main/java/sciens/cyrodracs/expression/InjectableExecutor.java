package sciens.cyrodracs.expression;

import org.codehaus.janino.SimpleCompiler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.appconfig.ExpressionType;
import sciens.cyrodracs.appconfig.FilterNode;
import sciens.cyrodracs.appconfig.InjectableBaseClass;

import java.util.Map;
import java.util.concurrent.*;

/**
 * Compiles and runs injectable expressions (Janino).
 *
 * <p>Expressions are trusted code written by the administrator, with a
 * read-only contract: they answer a question and never change data
 * (bug-fix plan B4). The runner enforces what it can:
 * <ul>
 *   <li>It refuses to run outside a read-only transaction (checked on the
 *       calling thread): an expression that calls a setter on the record it
 *       is given can then never be written to the database.</li>
 *   <li>It runs each expression on a bounded pool of daemon threads with a
 *       time limit. An endless loop cannot be stopped (Java has no safe way
 *       to kill a thread); it keeps its thread, and when all threads are
 *       busy, further expressions fail at once with a message naming the
 *       expression instead of piling up threads.</li>
 * </ul>
 * There is no sandbox: an expression can call any class on the class path.
 */
@Component
public class InjectableExecutor {

    /** Threads for running expressions; also the most runaway expressions tolerated. */
    static final int POOL_SIZE = 4;
    /** Time limit of one run. */
    static final long TIMEOUT_MS = 100;

    private final Map<String, Class<?>> compilationCache = new ConcurrentHashMap<>();

    private final InjectableSourceBuilder sourceBuilder;

    /** Framework imports only (unit tests without application classes). */
    public InjectableExecutor() {
        this(new InjectableSourceBuilder());
    }

    /** The Spring bean: imports and class loader of the application's model (S3a). */
    @Autowired
    public InjectableExecutor(InjectableSourceBuilder sourceBuilder) {
        this.sourceBuilder = sourceBuilder;
    }

    private final ThreadPoolExecutor pool = new ThreadPoolExecutor(
            POOL_SIZE, POOL_SIZE, 30, TimeUnit.SECONDS, new SynchronousQueue<>(),
            runnable -> {
                Thread t = new Thread(runnable, "expression-runner");
                t.setDaemon(true);
                return t;
            });

    public String executeClass(Expression expr, ExpressionContext rawContext) {
        Class<?> compiled = getOrCompile(expr, true);
        return executeAndExtractString(expr, compiled, rawContext);
    }

    public String executeSnippet(Expression expr, ExpressionContext rawContext) {
        Class<?> compiled = getOrCompile(expr, false);
        return executeAndExtractString(expr, compiled, rawContext);
    }

    /**
     * Runs a LIST_VALUE expression and returns its list as it is (bug fix FB8): the values are not
     * joined, so a value may contain a comma. The operator IN of a filter condition reads it.
     */
    public java.util.List<String> executeList(Expression expr, ExpressionContext rawContext) {
        boolean isClassBody = (expr.getType() == ExpressionType.INJECTABLE_CLASS);
        Class<?> compiled = getOrCompile(expr, isClassBody);
        IInjectable injectable = instantiateAndExecute(expr, compiled, rawContext);
        if (injectable instanceof ListValueInjectable l) {
            return l.getResult();
        }
        throw new IllegalStateException(
            "Expression '" + expr.getCode() + "' is not a ListValueInjectable");
    }

    public FilterNode executeFilter(Expression expr, ExpressionContext rawContext) {
        boolean isClassBody = (expr.getType() == ExpressionType.INJECTABLE_CLASS);
        Class<?> compiled = getOrCompile(expr, isClassBody);
        IInjectable injectable = instantiateAndExecute(expr, compiled, rawContext);
        if (injectable instanceof FilterInjectable f) {
            return f.getResult();
        }
        throw new IllegalStateException(
            "Expression '" + expr.getCode() + "' is not a FilterInjectable");
    }

    public Boolean executeBoolean(Expression expr, ExpressionContext rawContext) {
        boolean isClassBody = (expr.getType() == ExpressionType.INJECTABLE_CLASS);
        Class<?> compiled = getOrCompile(expr, isClassBody);
        IInjectable injectable = instantiateAndExecute(expr, compiled, rawContext);
        if (injectable instanceof BooleanInjectable b) {
            return b.getResult();
        }
        throw new IllegalStateException(
            "Expression '" + expr.getCode() + "' is not a BooleanInjectable");
    }

    /**
     * Runs a BOOLEAN_VALUE expression as a validity rule: its result and its
     * {@link ValidityMessage#getMessage() message} (FC1). The message is read
     * after the run, on the caller's thread.
     */
    public ValidityOutcome executeValidity(Expression expr, ExpressionContext rawContext) {
        boolean isClassBody = (expr.getType() == ExpressionType.INJECTABLE_CLASS);
        Class<?> compiled = getOrCompile(expr, isClassBody);
        IInjectable injectable = instantiateAndExecute(expr, compiled, rawContext);
        if (injectable instanceof BooleanInjectable b) {
            return new ValidityOutcome(b.getResult(), b.getMessage());
        }
        throw new IllegalStateException(
            "Expression '" + expr.getCode() + "' is not a BooleanInjectable");
    }

    /**
     * The compiled class of an expression (compiled once and cached, as for
     * every run here), for runners that execute it on their own threads: the
     * renderer pool (renderables.md RN6.4; phase 1b-5). Compiles in the
     * caller's thread.
     *
     * @throws RuntimeException when the expression does not compile
     */
    public Class<?> compiledClass(Expression expr) {
        return getOrCompile(expr, expr.getType() == ExpressionType.INJECTABLE_CLASS);
    }

    public void invalidateCache() {
        compilationCache.clear();
    }

    public void invalidateCache(String expressionCode) {
        compilationCache.keySet().removeIf(key -> key.startsWith(expressionCode + "#"));
    }

    /**
     * The cache key is the code plus a fingerprint of everything that is
     * compiled (type, base class, body): a changed expression is compiled
     * again even if a request still running on the old configuration
     * filled the cache after a clear (bug-fix plan B1).
     */
    static String cacheKey(Expression expr) {
        return expr.getCode() + "#" + java.util.Objects.hash(
                expr.getType(), expr.getBaseClass(), expr.getExpression());
    }

    private Class<?> getOrCompile(Expression expr, boolean isClassBody) {
        return compilationCache.computeIfAbsent(cacheKey(expr), key ->
            isClassBody
                ? compileClassBody(expr.getCode(), expr.getBaseClass(), expr.getExpression())
                : compileSnippetBody(expr.getCode(), expr.getBaseClass(), expr.getExpression())
        );
    }

    private Class<?> compileClassBody(String code, InjectableBaseClass baseClass, String classBody) {
        String className = "Injectable_" + sanitize(code);
        String source = sourceBuilder.buildClassSource(className, baseClass, classBody);
        return compileSource(className, source);
    }

    private Class<?> compileSnippetBody(String code, InjectableBaseClass baseClass, String methodBody) {
        String className = "Snippet_" + sanitize(code);
        String source = sourceBuilder.buildSnippetSource(className, baseClass, methodBody);
        return compileSource(className, source);
    }

    private Class<?> compileSource(String className, String source) {
        try {
            SimpleCompiler compiler = new SimpleCompiler();
            compiler.setParentClassLoader(sourceBuilder.classLoader());
            compiler.cook(source);
            return compiler.getClassLoader().loadClass(
                InjectableSourceBuilder.GENERATED_PACKAGE + "." + className);
        } catch (Exception e) {
            throw new RuntimeException(
                "Failed to compile injectable '" + className + "': " + e.getMessage(), e);
        }
    }

    /**
     * Refuses to run an expression outside a read-only transaction. Every
     * caller in the framework runs in one (form evaluation, grids, selects,
     * pickers, the check before a save).
     */
    static void assertReadOnlyTransaction(Expression expr) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Expression '" + expr.getCode()
                    + "' may only run in a read-only transaction; it was called from code that can write data");
        }
    }

    private IInjectable instantiateAndExecute(Expression expr, Class<?> compiled, ExpressionContext rawContext) {
        assertReadOnlyTransaction(expr);
        try {
            IInjectable injectable = (IInjectable) compiled
                .getDeclaredConstructor().newInstance();

            InjectionContext ctx = buildInjectionContext(rawContext);
            injectContext(injectable, ctx);

            executeWithTimeout(expr, injectable);
            return injectable;
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to execute injectable: " + compiled.getName(), e);
        }
    }

    private String executeAndExtractString(Expression expr, Class<?> compiled, ExpressionContext rawContext) {
        IInjectable injectable = instantiateAndExecute(expr, compiled, rawContext);
        if (injectable instanceof ScalarValueInjectable s) return s.getResult();
        if (injectable instanceof BooleanInjectable b) return String.valueOf(b.getResult());
        if (injectable instanceof ListValueInjectable l) return String.join(",", l.getResult());
        throw new IllegalStateException("Cannot extract String from " + injectable.getClass());
    }

    private void injectContext(IInjectable injectable, InjectionContext ctx) {
        if (injectable instanceof ScalarValueInjectable s) s.setInjectionContext(ctx);
        else if (injectable instanceof BooleanInjectable b) b.setInjectionContext(ctx);
        else if (injectable instanceof ListValueInjectable l) l.setInjectionContext(ctx);
        else if (injectable instanceof FilterInjectable f) f.setInjectionContext(ctx);
    }

    @SuppressWarnings("unchecked")
    private InjectionContext buildInjectionContext(ExpressionContext rawContext) {
        Object editorEntity = rawContext.get("editor");
        Map<String, String> formState = (Map<String, String>) rawContext.get("formState");
        Map<String, String> routeParams = (Map<String, String>) rawContext.get("routeParams");
        Map<String, String> sessionData = (Map<String, String>) rawContext.get("sessionData");
        Long gridRowCount = (Long) rawContext.get(ExpressionContext.GRID_ROW_COUNT);
        return new InjectionContextImpl(editorEntity, formState, routeParams, sessionData, gridRowCount);
    }

    private void executeWithTimeout(Expression expr, IInjectable injectable) {
        Future<?> future;
        try {
            future = pool.submit(injectable::execute);
        } catch (RejectedExecutionException e) {
            throw new RuntimeException("All expression threads are busy (earlier runs did not end, "
                    + "maybe an endless loop); expression '" + expr.getCode() + "' could not run");
        }
        try {
            future.get(TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new RuntimeException("Expression '" + expr.getCode() + "' took longer than "
                    + TIMEOUT_MS + " ms; its result is not used (the thread was interrupted, a loop that ignores this keeps running)");
        } catch (ExecutionException e) {
            throw new RuntimeException("Expression '" + expr.getCode() + "' failed: "
                    + e.getCause().getMessage(), e.getCause());
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new RuntimeException("Expression '" + expr.getCode() + "' was interrupted", e);
        }
    }

    private String sanitize(String code) {
        return code.replaceAll("[^a-zA-Z0-9_]", "_");
    }
}
