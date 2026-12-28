package sciens.cyrodracs.appconfig;

import sciens.cyrodracs.graphql.GraphQLInternal;

public enum InjectableBaseClass {

    SCALAR_VALUE("sciens.cyrodracs.expression.ScalarValueInjectable"),
    BOOLEAN_VALUE("sciens.cyrodracs.expression.BooleanInjectable"),
    LIST_VALUE("sciens.cyrodracs.expression.ListValueInjectable"),
    FILTER("sciens.cyrodracs.expression.FilterInjectable"),
    /**
     * A renderer injectable (renderables.md RN5, RN6.1; phase 1b-5): it extends
     * {@code RendererInjectable} and returns renderer pieces. Used by the kind
     * {@code Injectable}, which is not in the production registry yet
     * ({@code MetamodelConfiguration.STEP_1B_KINDS}); until it is, the
     * constant is not offered: it is left out of the GraphQL schema, the
     * built-in list {@code cy:enumValues:InjectableBaseClass} and the editor's
     * enum values ({@link sciens.cyrodracs.graphql.EnumConstants#offered}), so
     * production is unchanged. The marker goes when the kind joins production.
     */
    @GraphQLInternal
    RENDERER("sciens.cyrodracs.expression.RendererInjectable");

    private final String fqcn;

    InjectableBaseClass(String fqcn) { this.fqcn = fqcn; }
    public String getFqcn() { return fqcn; }
}
