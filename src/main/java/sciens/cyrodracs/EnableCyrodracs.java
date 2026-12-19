package sciens.cyrodracs;

import org.springframework.context.annotation.Import;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Switches the cyrodracs framework on in an application (separation decision
 * R5-QA). Put it on the application class next to
 * {@code @SpringBootApplication}:
 *
 * <pre>
 * &#64;SpringBootApplication
 * &#64;EnableCyrodracs
 * public class BookApplication { ... }
 * </pre>
 *
 * <p>It imports two things, both processed as user configuration, so the
 * framework's configuration classes are registered before Boot's
 * auto-configurations decide (its own {@code DataSource} and
 * {@code GraphQlSource} make Boot's back off, as before):
 * <ul>
 *   <li>{@link CyrodracsConfiguration}: a component scan of the framework
 *       package {@code sciens.cyrodracs} with the exclude filters of
 *       {@code @SpringBootApplication};</li>
 *   <li>{@link CyrodracsPackagesRegistrar}: registers {@code sciens.cyrodracs}
 *       and the value of {@code cyrodracs.app.model-package} as
 *       auto-configuration packages. So the one setting drives the JPA
 *       entity scan, the Spring Data repositories, the
 *       {@code EntityTypeRegistry} and the formula import.</li>
 * </ul>
 * No {@code @EntityScan} or {@code @EnableJpaRepositories} is needed.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import({CyrodracsConfiguration.class, CyrodracsPackagesRegistrar.class})
public @interface EnableCyrodracs {
}
