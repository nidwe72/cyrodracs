package sciens.cyrodracs.metamodel;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.SortField;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.renderer.Field;
import sciens.cyrodracs.renderer.Literal;
import sciens.cyrodracs.renderer.OptionalGroup;
import sciens.cyrodracs.renderer.Range;
import sciens.cyrodracs.renderer.Text;

import java.util.ArrayList;
import java.util.List;

/**
 * The framework's metamodel as a Spring bean (metamodel.md MM3): a
 * {@link MetamodelRegistry} built from an explicit list of kind classes, the
 * interim form until classpath scanning (MM11). A broken description stops
 * the start with a {@link MetamodelException}.
 */
@Configuration(proxyBeanMethods = false)
public class MetamodelConfiguration {

    /** The configured kinds, listed by hand until scanning (MM11): the pilot (MM9). */
    public static final List<Class<?>> FRAMEWORK_KINDS = List.of(EntityRenderer.class, SortField.class);

    /**
     * The renderer kinds of renderables.md step 1a and the shared
     * {@link VisibilityRule} (RN3.1), not registered in production yet: they
     * join {@link #FRAMEWORK_KINDS} in phase 1a-0 together with the V script of
     * their type rows (the rule's path form needs two new ones), since the seeder's check (MM7) would report
     * every kind without type rows at each start. Until then only tests use
     * them, through {@link #rendererRegistry()}.
     */
    public static final List<Class<?>> RENDERER_KINDS = List.of(
            Text.class, Field.class, Literal.class, Range.class, OptionalGroup.class, VisibilityRule.class);

    /** The framework kinds plus {@link #RENDERER_KINDS}: the registry of step 1a, for tests until phase 1a-0. */
    public static MetamodelRegistry rendererRegistry() {
        List<Class<?>> kinds = new ArrayList<>(FRAMEWORK_KINDS);
        kinds.addAll(RENDERER_KINDS);
        return MetamodelRegistry.of(kinds);
    }

    /** The registry of {@link #FRAMEWORK_KINDS}; also for unit tests that build services by hand. */
    public static MetamodelRegistry frameworkRegistry() {
        return MetamodelRegistry.of(FRAMEWORK_KINDS);
    }

    @Bean
    public MetamodelRegistry metamodelRegistry() {
        return frameworkRegistry();
    }
}
