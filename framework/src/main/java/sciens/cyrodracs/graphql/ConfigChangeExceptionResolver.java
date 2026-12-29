package sciens.cyrodracs.graphql;

import graphql.GraphQLError;
import graphql.GraphqlErrorBuilder;
import graphql.schema.DataFetchingEnvironment;
import org.springframework.graphql.execution.DataFetcherExceptionResolverAdapter;
import org.springframework.graphql.execution.ErrorType;
import org.springframework.stereotype.Component;
import sciens.cyrodracs.appconfig.EntityTypeRegistry.UnknownEntityTypeException;
import sciens.cyrodracs.appconfig.service.AppConfigChangeService.ConfigChangeRejectedException;

/**
 * Sends a rejected configuration change, an editor step on an old
 * configuration version (with the extension {@code reason: VERSION_CONFLICT}), an unknown entity type name, a
 * refused list of the generic list query and a refused render query,
 * to the client as a readable BAD_REQUEST error with the problems in its
 * message (instead of the generic INTERNAL_ERROR).
 */
@Component
public class ConfigChangeExceptionResolver extends DataFetcherExceptionResolverAdapter {

    @Override
    protected GraphQLError resolveToSingleError(Throwable ex, DataFetchingEnvironment env) {
        if (ex instanceof ConfigChangeRejectedException rejected) {
            return GraphqlErrorBuilder.newError(env)
                    .errorType(ErrorType.BAD_REQUEST)
                    .message(rejected.getMessage())
                    .build();
        }
        // An editor step made on an older configuration version (phase 1b-6,
        // formDesigner.md DS5.5, FD25 A): the editor reloads
        if (ex instanceof sciens.cyrodracs.appconfig.service.AppConfigChangeService.ConfigVersionConflictException conflict) {
            return GraphqlErrorBuilder.newError(env)
                    .errorType(ErrorType.BAD_REQUEST)
                    .message(conflict.getMessage())
                    .extensions(java.util.Map.of("reason", "VERSION_CONFLICT"))
                    .build();
        }
        // An entity type name the registry does not know, in a query or a
        // mutation (S2c: the names are text, no longer a GraphQL enum)
        if (ex instanceof UnknownEntityTypeException unknown) {
            return GraphqlErrorBuilder.newError(env)
                    .errorType(ErrorType.BAD_REQUEST)
                    .message(unknown.getMessage())
                    .build();
        }
        // A list asked by name that the server does not answer (WG5.2)
        if (ex instanceof sciens.cyrodracs.appconfig.service.ProviderListRefusedException refused) {
            return GraphqlErrorBuilder.newError(env)
                    .errorType(ErrorType.BAD_REQUEST)
                    .message(refused.getMessage())
                    .build();
        }
        // A render query for an unknown renderer or entity type (phase 1b-7)
        if (ex instanceof sciens.cyrodracs.renderer.RenderRefusedException refused) {
            return GraphqlErrorBuilder.newError(env)
                    .errorType(ErrorType.BAD_REQUEST)
                    .message(refused.getMessage())
                    .build();
        }
        // A refused mutation (wrong parent type, unknown node, empty code, …):
        // every mutation signals invalid input with IllegalArgumentException
        if (ex instanceof IllegalArgumentException bad
                && env.getParentType() instanceof graphql.schema.GraphQLObjectType parent
                && "Mutation".equals(parent.getName())) {
            return GraphqlErrorBuilder.newError(env)
                    .errorType(ErrorType.BAD_REQUEST)
                    .message(bad.getMessage())
                    .build();
        }
        // A designer query asked wrongly (formDesigner.md DS6.2, phase D1a): a form
        // of another entity type, neither an entity type nor a form
        if (ex instanceof IllegalArgumentException bad
                && env.getParentType() instanceof graphql.schema.GraphQLObjectType parent
                && "Query".equals(parent.getName()) && REFUSING_QUERIES.contains(env.getField().getName())) {
            return GraphqlErrorBuilder.newError(env)
                    .errorType(ErrorType.BAD_REQUEST)
                    .message(bad.getMessage())
                    .build();
        }
        return null;
    }

    /** Queries whose IllegalArgumentException means "asked wrongly". */
    static final java.util.Set<String> REFUSING_QUERIES = java.util.Set.of("bindingProposals", "records", "configUses");
}
