package sciens.cyrodracs.renderer;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.Expression;
import sciens.cyrodracs.expression.RendererInjectables;

/**
 * The render service as a Spring bean (renderables.md RN6.4, RN8; phase
 * 1b-7): on the {@link RendererPool}, with the live configuration's
 * renderers (the targets of Refs and Eaches) and expressions (Java pieces
 * and expression rules), both looked up in {@link AppConfigStore} at each
 * call, so a configuration change counts from the next render. The app's
 * default currency is {@link RenderService#DEFAULT_CURRENCY}.
 */
@Configuration
public class RenderServiceConfig {

    @Bean
    public RenderService renderService(AppConfigStore store, RendererPool pool, RendererInjectables injectables) {
        return new RenderService()
                .withRenderers(code -> renderer(store, code))
                .withInjectables(new InjectableSupport(pool, injectables, code -> expression(store, code)));
    }

    private static EntityRenderer renderer(AppConfigStore store, String code) {
        AppConfig config = store.getAppConfig();
        return config == null || config.getEntityRenderers() == null ? null : config.getEntityRenderers().get(code);
    }

    private static Expression expression(AppConfigStore store, String code) {
        AppConfig config = store.getAppConfig();
        return config == null || config.getExpressions() == null ? null : config.getExpressions().get(code);
    }
}
