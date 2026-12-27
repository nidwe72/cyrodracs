package sciens.cyrodracs.metamodel;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.SortField;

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

    /** The registry of {@link #FRAMEWORK_KINDS}; also for unit tests that build services by hand. */
    public static MetamodelRegistry frameworkRegistry() {
        return MetamodelRegistry.of(FRAMEWORK_KINDS);
    }

    @Bean
    public MetamodelRegistry metamodelRegistry() {
        return frameworkRegistry();
    }
}
