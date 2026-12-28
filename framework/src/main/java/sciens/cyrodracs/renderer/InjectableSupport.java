package sciens.cyrodracs.renderer;

import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.expression.RendererInjectables;

import java.util.function.Function;

/**
 * What the render service needs to run Java pieces and expression rules
 * (renderables.md RN3.1, RN6; phase 1b-5): the renderer pool, the runner of
 * the expressions and the configuration's expressions by code. Given with
 * {@link RenderService#withInjectables(InjectableSupport)}; in the backend
 * the beans {@link RendererPool} and {@link RendererInjectables} and
 * {@code config.getExpressions()::get}.
 */
public record InjectableSupport(RendererPool pool, RendererInjectables injectables,
                                Function<String, Expression> expressions) {
}
