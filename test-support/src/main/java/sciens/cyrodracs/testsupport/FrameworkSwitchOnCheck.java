package sciens.cyrodracs.testsupport;

import graphql.GraphQL;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.context.ApplicationContext;
import org.springframework.data.repository.Repository;
import org.springframework.graphql.execution.GraphQlSource;
import sciens.cyrodracs.CyrodracsConfiguration;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;

import javax.sql.DataSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The framework switched on once by {@code @EnableCyrodracs} in an
 * application's Spring context (separation phase S4b1, R5-QA): the check of
 * {@code EnableCyrodracsTest} with the app's counts as parameters, part of
 * {@code cyrodracs-test-support} since playground phase D2b (model v5 4.5).
 */
public final class FrameworkSwitchOnCheck {

    private FrameworkSwitchOnCheck() {
    }

    /**
     * Framework and model package registered once each (not nested, not
     * repeated), {@code entityTypes} entity types in the registry,
     * {@code repositories} Spring Data repositories (the app's plus the
     * framework's), one data source and the framework's own GraphQL source.
     */
    public static void assertSwitchedOn(ApplicationContext context, int entityTypes, int repositories) {
        EntityTypeRegistry registry = context.getBean(EntityTypeRegistry.class);

        List<String> packages = AutoConfigurationPackages.get(context.getAutowireCapableBeanFactory());
        assertTrue(covered(packages, CyrodracsConfiguration.FRAMEWORK_PACKAGE), packages.toString());
        assertTrue(covered(packages, registry.modelPackage()), packages.toString());
        // Spring Data scans each package on its own: nested or repeated packages would give repositories twice
        for (String p : packages) {
            assertEquals(1, packages.stream().filter(q -> q.equals(p) || p.startsWith(q + ".")).count(),
                    "package " + p + " registered twice or inside another: " + packages);
        }

        assertEquals(entityTypes, registry.names().size(), registry.names().toString());

        String[] repositoryBeans = context.getBeanNamesForType(Repository.class);
        assertEquals(repositories, repositoryBeans.length, String.join(", ", repositoryBeans));

        assertEquals(1, context.getBeanNamesForType(DataSource.class).length,
                String.join(", ", context.getBeanNamesForType(DataSource.class)));
        assertEquals(1, context.getBeanNamesForType(GraphQlSource.class).length,
                String.join(", ", context.getBeanNamesForType(GraphQlSource.class)));
        // the framework's own GraphQlSource (generated SDL), not Boot's
        GraphQL graphQl = context.getBean(GraphQlSource.class).graphQl();
        assertNotNull(graphQl.getGraphQLSchema().getQueryType().getFieldDefinition("entityTypeNames"));
    }

    static boolean covered(List<String> packages, String pkg) {
        return packages.stream().anyMatch(p -> pkg.equals(p) || pkg.startsWith(p + "."));
    }
}
