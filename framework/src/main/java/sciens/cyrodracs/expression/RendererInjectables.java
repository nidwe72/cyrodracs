package sciens.cyrodracs.expression;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.renderer.IRenderer;
import sciens.cyrodracs.renderer.RenderContext;
import sciens.cyrodracs.renderer.format.Formats;

import java.util.List;
import java.util.Map;

/**
 * Compiles and runs the expressions of renderer pieces (renderables.md RN3.1,
 * RN6; phase 1b-5): renderer injectables (base class {@code RENDERER}) and
 * expression rules on pieces ({@code BOOLEAN_VALUE}). The two halves run on
 * different threads:
 *
 * <ul>
 *   <li>{@link #compile} in the request thread (Janino, cached by
 *       {@link InjectableExecutor}, the same cache and imports as every
 *       expression), so compiling never eats a run's time limit;</li>
 *   <li>{@link #runPieces} and {@link #runRule} on a worker of the renderer
 *       pool ({@code RendererPool}): they make the instance (its constructor
 *       is administrator code too), give it its context on the isolated copy
 *       of the record and run it. They touch no database and no shared
 *       state.</li>
 * </ul>
 *
 * Unlike {@link InjectableExecutor} it does not ask for a read-only
 * transaction: the code sees only an isolated copy, so nothing it changes can
 * reach the database (RN6.2), and the worker thread has no session.
 */
@Component
public class RendererInjectables {

    private final InjectableExecutor executor;

    /** The Spring bean: the executor's compile cache, imports and class loader. */
    @Autowired
    public RendererInjectables(InjectableExecutor executor) {
        this.executor = executor;
    }

    /** Framework imports only (unit tests without application classes). */
    public RendererInjectables() {
        this(new InjectableExecutor());
    }

    /**
     * The compiled class of an expression (cached), in the caller's thread.
     *
     * @throws RuntimeException when it does not compile
     */
    public Class<?> compile(Expression expr) {
        return executor.compiledClass(expr);
    }

    /**
     * Runs a renderer injectable on a record copy (worker thread) and returns
     * the pieces it added.
     *
     * @throws IllegalStateException when the class is not a {@link RendererInjectable}
     */
    public List<IRenderer> runPieces(Class<?> compiled, String code, Object recordCopy, RenderContext context,
                                     Formats formats) throws Exception {
        Object instance = compiled.getDeclaredConstructor().newInstance();
        if (!(instance instanceof RendererInjectable injectable)) {
            throw new IllegalStateException("the expression '" + code + "' is not a RENDERER expression");
        }
        injectable.setInjectionContext(context(recordCopy));
        injectable.setRendering(context, formats);
        injectable.execute();
        return injectable.getResult();
    }

    /**
     * Runs a BOOLEAN_VALUE expression as a visibility rule on a record copy
     * (worker thread). {@code getRecord()} and {@code getEditorEntity()} give
     * the same copy, so a rule written for a form works on a renderer piece.
     *
     * @return its result; null when it set none
     * @throws IllegalStateException when the class is not a {@link BooleanInjectable}
     */
    public Boolean runRule(Class<?> compiled, String code, Object recordCopy) throws Exception {
        Object instance = compiled.getDeclaredConstructor().newInstance();
        if (!(instance instanceof BooleanInjectable rule)) {
            throw new IllegalStateException("the expression '" + code + "' is not a BOOLEAN_VALUE expression");
        }
        rule.setInjectionContext(context(recordCopy));
        rule.execute();
        return rule.getResult();
    }

    private static InjectionContext context(Object recordCopy) {
        return new InjectionContextImpl(recordCopy, Map.of(), Map.of(), Map.of(), null);
    }
}
