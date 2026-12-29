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
 * Sends a rejected configuration change, an unknown entity type name, a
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
        return null;
    }
}
