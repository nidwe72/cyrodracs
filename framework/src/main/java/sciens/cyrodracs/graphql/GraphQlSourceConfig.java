package sciens.cyrodracs.graphql;

import graphql.GraphQL;
import graphql.schema.GraphQLSchema;
import graphql.schema.idl.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.graphql.execution.GraphQlSource;
import org.springframework.graphql.execution.RuntimeWiringConfigurer;

import graphql.GraphqlErrorBuilder;
import org.springframework.graphql.execution.DataFetcherExceptionResolver;
import org.springframework.graphql.execution.DataFetcherExceptionResolverAdapter;
import org.springframework.graphql.execution.ErrorType;

import java.util.ArrayList;
import java.util.List;

/**
 * Provides a custom {@link GraphQlSource} bean that uses the generated SDL string
 * instead of .graphqls files. This makes Spring for GraphQL's auto-configuration
 * back off ({@code @ConditionalOnMissingBean}).
 */
@Configuration
public class GraphQlSourceConfig {

    @Bean
    public GraphQlSource graphQlSource(@Qualifier("graphqlSchemaSDL") String graphqlSchemaSDL,
                                        List<RuntimeWiringConfigurer> configurers,
                                        List<DataFetcherExceptionResolver> resolvers) {
        // Parse SDL
        SchemaParser parser = new SchemaParser();
        TypeDefinitionRegistry registry = parser.parse(graphqlSchemaSDL);

        // Build runtime wiring (custom scalars, etc.)
        RuntimeWiring.Builder wiringBuilder = RuntimeWiring.newRuntimeWiring();
        for (var configurer : configurers) {
            configurer.configure(wiringBuilder);
        }
        RuntimeWiring wiring = wiringBuilder.build();

        // Generate executable schema
        SchemaGenerator generator = new SchemaGenerator();
        GraphQLSchema schema = generator.makeExecutableSchema(registry, wiring);

        // The exception resolvers (e.g. ConfigChangeExceptionResolver) must be
        // wired in by hand: this bean replaces Spring's auto-configured source.
        // Last comes a fallback that keeps the exception's message for the
        // client (Spring's default would replace it by "INTERNAL_ERROR for …").
        List<DataFetcherExceptionResolver> all = new ArrayList<>(resolvers);
        all.add(new DataFetcherExceptionResolverAdapter() {
            @Override
            protected graphql.GraphQLError resolveToSingleError(Throwable ex, graphql.schema.DataFetchingEnvironment env) {
                return GraphqlErrorBuilder.newError(env)
                        .errorType(ErrorType.INTERNAL_ERROR)
                        .message(ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName())
                        .build();
            }
        });
        GraphQL graphQL = GraphQL.newGraphQL(schema)
                .defaultDataFetcherExceptionHandler(DataFetcherExceptionResolver.createExceptionHandler(all))
                .build();

        return new GraphQlSource() {
            @Override
            public GraphQL graphQl() { return graphQL; }

            @Override
            public GraphQLSchema schema() { return schema; }
        };
    }
}
