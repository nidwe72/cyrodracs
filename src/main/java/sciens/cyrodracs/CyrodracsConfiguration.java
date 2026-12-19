package sciens.cyrodracs;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationExcludeFilter;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

/**
 * The framework's configuration, imported by {@link EnableCyrodracs}: a
 * component scan of {@code sciens.cyrodracs} with the exclude filters of
 * {@code @SpringBootApplication} ({@link TypeExcludeFilter},
 * {@link AutoConfigurationExcludeFilter}) plus every
 * {@link SpringBootConfiguration}, so an application or test boot class that
 * lies in the framework package is not picked up as configuration.
 *
 * <p>Deliberately not a {@code @Configuration}: only the import registers it,
 * a component scan never finds it.
 */
@ComponentScan(basePackages = CyrodracsConfiguration.FRAMEWORK_PACKAGE,
        excludeFilters = {
                @ComponentScan.Filter(type = FilterType.CUSTOM, classes = TypeExcludeFilter.class),
                @ComponentScan.Filter(type = FilterType.CUSTOM, classes = AutoConfigurationExcludeFilter.class),
                @ComponentScan.Filter(type = FilterType.ANNOTATION, classes = SpringBootConfiguration.class)
        })
public class CyrodracsConfiguration {

    /** The framework's root package. */
    public static final String FRAMEWORK_PACKAGE = "sciens.cyrodracs";
}
