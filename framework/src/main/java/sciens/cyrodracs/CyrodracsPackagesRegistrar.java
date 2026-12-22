package sciens.cyrodracs;

import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.util.ClassUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Imported by {@link EnableCyrodracs}: registers the framework package and
 * the application's model package (setting {@value #MODEL_PACKAGE_SETTING})
 * as auto-configuration packages. Boot's JPA entity scan and its Spring Data
 * repository scan read these packages, so the application needs no
 * {@code @EntityScan} or {@code @EnableJpaRepositories}, and its boot class
 * may lie in any package.
 *
 * <p>Spring Data scans every registered package on its own, so a package that
 * lies inside another registered one would give each of its repositories
 * twice. A package is therefore left out when another one covers it: the
 * framework package, the model package, or the package of the annotated boot
 * class, which {@code @SpringBootApplication} registers itself (for example
 * a boot class in {@code com.example} with the model in
 * {@code com.example.model}). A boot class must not lie inside the framework
 * or model package next to repositories of its own.
 */
public class CyrodracsPackagesRegistrar implements ImportBeanDefinitionRegistrar, EnvironmentAware {

    /** The setting that names the application's model package. */
    public static final String MODEL_PACKAGE_SETTING = "cyrodracs.app.model-package";

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void registerBeanDefinitions(AnnotationMetadata importingClassMetadata,
                                        BeanDefinitionRegistry registry) {
        String modelPackage = environment.getProperty(MODEL_PACKAGE_SETTING, "").trim();
        if (modelPackage.isEmpty()) {
            throw new IllegalStateException("@EnableCyrodracs: the setting " + MODEL_PACKAGE_SETTING
                    + " is missing or empty; it must name the application's model package");
        }
        List<String> registered = new ArrayList<>();
        if (importingClassMetadata.isAnnotated(AutoConfigurationPackage.class.getName())) {
            registered.add(ClassUtils.getPackageName(importingClassMetadata.getClassName()));
        }
        List<String> wanted = List.of(CyrodracsConfiguration.FRAMEWORK_PACKAGE, modelPackage);
        List<String> all = new ArrayList<>(registered);
        all.addAll(wanted);
        String[] packages = packagesToRegister(wanted, all);
        if (packages.length > 0) {
            AutoConfigurationPackages.register(registry, packages);
        }
    }

    /** The wanted packages that no other package of {@code all} covers (duplicates kept once). */
    static String[] packagesToRegister(List<String> wanted, List<String> all) {
        return wanted.stream()
                .distinct()
                .filter(p -> all.stream().noneMatch(q -> p.startsWith(q + ".")))
                .toArray(String[]::new);
    }
}
