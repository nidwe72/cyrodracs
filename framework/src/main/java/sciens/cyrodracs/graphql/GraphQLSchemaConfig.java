package sciens.cyrodracs.graphql;

import graphql.schema.idl.RuntimeWiring;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.graphql.execution.RuntimeWiringConfigurer;

import sciens.cyrodracs.appconfig.*;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.expression.CompileCheckService;
import sciens.cyrodracs.expression.ExpressionTypeResolver;

@Configuration
public class GraphQLSchemaConfig {

    private static final Logger log = LoggerFactory.getLogger(GraphQLSchemaConfig.class);

    @Bean
    public JavaSchemaGenerator javaSchemaGenerator() {
        var gen = new JavaSchemaGenerator();

        // Register all domain types that appear in query/mutation results
        gen.addType(AppConfig.class);
        gen.addType(sciens.cyrodracs.appconfig.ConfigIssue.class);
        gen.addType(DataForm.class);
        // named by UpdateDataFormElementFullInput only, since dataForms.elements is gone (phase RFLAT)
        gen.addType(DataFormElementType.class);
        gen.addType(EntityProvider.class);
        gen.addType(EntityRenderer.class);
        gen.addType(ViewNode.class);
        gen.addType(FilterNode.class);
        gen.addType(Expression.class);
        gen.addType(TableColumn.class);
        gen.addType(ContextBinding.class);
        gen.addType(VisibilityRule.class);
        gen.addType(SortField.class);
        gen.addType(ColumnFilterMeta.class);
        gen.addType(ColumnFilterType.class);
        gen.addType(PickerCandidate.class);
        gen.addType(PickerCandidatesPagedResult.class);
        gen.addType(ResolvedDotPathValue.class);
        gen.addType(EnumValuesResult.class);
        gen.addType(EntityOption.class);
        gen.addType(EntitySelectCandidates.class);
        gen.addType(ProviderListItem.class);
        gen.addType(ProviderListPage.class);
        gen.addType(ElementState.class);
        gen.addType(sciens.cyrodracs.appconfig.KindChange.class);
        gen.addType(BindingProposalResponse.class);
        gen.addType(BindingCompletion.class);
        // formDesigner.md DS6.2, DS6.3, phase D1a
        gen.addType(ReverseLinkProposal.class);
        gen.addType(ConfigReferenceIndex.ConfigUse.class);
        gen.addType(DataFormData.class);
        gen.addType(PendingChild.class);
        gen.addType(ParentLink.class);
        gen.addType(AppConfigTypeEntity.class);
        gen.addType(AppInfo.class);
        // renderables.md RN8, phase 1b-7: the render query's answers
        gen.addType(sciens.cyrodracs.renderer.RenderedRecord.class);
        gen.addType(sciens.cyrodracs.renderer.RenderedRecordPage.class);
        // phase 1b-6: an editor session (renderables.md RN7.3)
        gen.addType(sciens.cyrodracs.appconfig.service.ConfigEditLog.ConfigEditSession.class);
        // formDesigner.md DS5.4, phase D2a (a1): a step with its target
        gen.addType(sciens.cyrodracs.appconfig.service.ConfigEditLog.ConfigEditStep.class);
        // formDesigner.md DS4.19, phase D2a (a6)
        gen.addType(sciens.cyrodracs.appconfig.StepHurt.class);
        // formDesigner.md DS4.3, phase D3a (a6): the rule tidy-up
        gen.addType(sciens.cyrodracs.appconfig.RuleTidyUp.class);
        gen.addType(sciens.cyrodracs.appconfig.RuleTidyUp.TidyRow.class);
        // formDesigner.md DS4.9, DS4.10, DS4.21, phase D4a (K1): choices per property
        gen.addType(sciens.cyrodracs.appconfig.ConfigChoice.class);
        // formDesigner.md DS4.12, phase D4a (K2): the paste plan
        gen.addType(sciens.cyrodracs.appconfig.PastePlan.class);
        gen.addType(sciens.cyrodracs.appconfig.PastePlan.PasteLine.class);
        // formDesigner.md DS4.22, phase D4a (K6): the new wizard's proposal
        gen.addType(sciens.cyrodracs.appconfig.WizardProposal.class);
        gen.addType(sciens.cyrodracs.appconfig.WizardProposal.WizardStepProposal.class);
        gen.addType(sciens.cyrodracs.appconfig.WizardProposal.WizardPieceProposal.class);

        // Expression types
        gen.addType(ExpressionTypeResolver.MethodInfo.class);
        gen.addType(CompileCheckService.CompileCheckResult.class);
        gen.addType(CompileCheckService.CompileError.class);
        gen.addType(CompileCheckService.CompileWarning.class);

        return gen;
    }

    @Bean
    public String graphqlSchemaSDL(JavaSchemaGenerator gen) {
        String sdl = gen.generateSDL(QUERY_SDL, MUTATION_SDL, INPUT_AND_HELPER_TYPES_SDL);
        long lines = sdl.lines().count();
        long types = sdl.lines().filter(l -> l.startsWith("type ") || l.startsWith("enum ") || l.startsWith("input ")).count();
        log.info("Generated GraphQL schema: {} lines, {} types/enums/inputs. Inspect via GraphiQL at /graphiql", lines, types);
        log.debug("Full GraphQL schema:\n{}", sdl);
        return sdl;
    }

    @Bean
    public RuntimeWiringConfigurer runtimeWiringConfigurer() {
        return builder -> builder
                .scalar(JsonScalar.INSTANCE)
                .scalar(YearMonthScalar.INSTANCE);
    }

    // ── Hand-written SDL for Query, Mutation, and Input types ──────────────

    private static final String QUERY_SDL = """
            type Query {
                appInfo: AppInfo!
                entityTypeNames: [String!]!
                appConfig: AppConfig
                configIssues: [ConfigIssue]
                appConfigTypes: [AppConfigTypeEntity]
                appConfigTypeEnumValues(typeCode: String!): [String]
                # metamodel.md MM8: the descriptors of the configured kinds
                configKinds: JSON
                dataFormData(dataFormCode: String!, entityId: Int!): DataFormData
                dataFormDefaults(dataFormCode: String!): DataFormData
                evaluateDataForm(input: EvaluateInput!): EvaluateResult
                checkDataForm(input: DataFormDataInput!): [ValidityResult!]!
                # formDesigner.md DS3.6, phase D1a: entityType or formCode
                bindingProposals(entityType: String, prefix: String, formCode: String): BindingProposalResponse
                # formDesigner.md DS3.5, DS6.2, phase D1a: the record picker
                records(entityType: String!, search: String, page: Int, size: Int,
                        renderer: String): ProviderListPage!
                # formDesigner.md DS6.3, phase D1a: who uses a code (formId:
                # a piece of that form)
                configUses(code: String!, formId: Int): [ConfigUse!]!
                # formDesigner.md DS4.19, phase D2a (a6): the stored records a
                # step (a move, an add, a container's new rule) would empty
                recordsAStepWouldHurt(input: StepHurtInput!): StepHurt!
                # formDesigner.md DS3.6, D2-19, phase D2a: the codes a property
                # naming a form / provider / renderer / expression may take
                configChoices(refersTo: String!, ownerId: Int): [String!]!
                # formDesigner.md DS4.9, DS4.10, DS4.21, phase D4a (K1): the
                # choices of one property, each offered or not, with a grey line
                configChoiceList(kind: String!, property: String!, formId: Int!, pieceId: Int,
                                 binding: String): [ConfigChoice!]!
                # formDesigner.md DS4.17, phase D2a: what changing a Table to
                # inline forms (kind FormRef) or back would do, without a write
                configKindChange(id: Int!, kind: String!): KindChange!
                # formDesigner.md DS4.3, phase D3a (a6): what the rule tidy-up
                # under a container would do, without a write
                configRuleTidyUp(containerId: Int!): RuleTidyUp!
                # formDesigner.md DS4.12, phase D4a (K2): what a paste would do,
                # with the "please check" lines per piece, without a write
                configPastePlan(ids: [Int!]!, parentId: Int!, slot: String, position: Int): PastePlan!
                # formDesigner.md DS4.22, phase D4a (K6): the proposal of "New
                # wizard from this form", without a write
                configWizardProposal(formId: Int!): WizardProposal!
                providerList(input: ProviderListInput!): ProviderListPage!
                entitySelectCandidates(input: EntitySelectCandidatesInput!): EntitySelectCandidates!
                viewData(viewNodeCode: String!, page: Int, size: Int,
                         userFilter: FilterNodeInput, userSort: [SortFieldInput!]): PagedResult
                gridData(input: GridDataInput!): PagedResult
                columnFilterMetadata(scope: ColumnFilterScopeInput!): [ColumnFilterMeta!]!
                entityRefPickerCandidates(input: PickerCandidatesInput!): PickerCandidatesPagedResult!
                resolveDotPathValues(input: ResolveDotPathValuesInput!): [ResolvedDotPathValue!]!
                enumValuesForColumn(input: EnumValuesInput!): EnumValuesResult!
                compileCheckExpression(input: CompileCheckInput!): CompileCheckResultView
                expressionImports: String!
                # renderables.md RN8, phase 1b-7: a stored renderer draws a
                # record (null: no such record); trace names the pieces behind
                # every part of the tree (the tree editor's preview)
                render(renderer: String!, recordId: Int!, context: RenderContext = PAGE,
                       trace: Boolean = false): RenderedRecord
                # the records of the renderer's entity type by id, drawn by it
                renderList(renderer: String!, context: RenderContext = PLAIN, page: Int = 0,
                           size: Int = 20): RenderedRecordPage!
                # renderables.md RN7.3, phase 1b-6: an editor session's copy
                # time and its undo and redo steps
                configEditSession(session: String!): ConfigEditSession!
            }
            """;

    private static final String MUTATION_SDL = """
            type Mutation {
                addAppConfigNode(input: AddNodeInput!, edit: ConfigEditInput): AppConfig
                updateAppConfigNode(id: Int!, input: UpdateNodeInput!, edit: ConfigEditInput): AppConfig
                # newCode optional since phase D2a (Duplicate, FD75 A): without it
                # the smallest free number (capacity2), formDesigner.md DS4.12
                copyAppConfigNode(id: Int!, newCode: String, edit: ConfigEditInput): AppConfig
                deleteAppConfigNode(id: Int!, edit: ConfigEditInput): AppConfig
                setAppConfigChildValues(input: SetChildValuesInput!, edit: ConfigEditInput): AppConfig
                updateDataFormElementFull(input: UpdateDataFormElementFullInput!, edit: ConfigEditInput): AppConfig
                updateDataForm(input: UpdateDataFormInput!, edit: ConfigEditInput): AppConfig
                updateEntityProvider(input: UpdateEntityProviderInput!, edit: ConfigEditInput): AppConfig
                updateEntityRenderer(input: UpdateEntityRendererInput!, edit: ConfigEditInput): AppConfig
                # renderables.md RN7.3, phase 1b-6: the tree editor's steps and
                # the safety net (formDesigner.md DS5.3-DS5.5)
                insertConfigNode(input: InsertNodeInput!, edit: ConfigEditInput): AppConfig
                moveConfigNode(id: Int!, parentId: Int!, position: Int, edit: ConfigEditInput): AppConfig
                # formDesigner.md DS4.2, phase D2a (a3): pieces into a named
                # slot of the parent (created when missing), order kept, one step
                # formDesigner.md DS4.17, phase D2a: a Table to inline forms
                # (kind FormRef) or back, one step; refused with the reason
                changeConfigNodeKind(id: Int!, kind: String!, edit: ConfigEditInput): AppConfig
                moveConfigNodes(ids: [Int!]!, parentId: Int!, slot: String, position: Int,
                                edit: ConfigEditInput): AppConfig
                # formDesigner.md DS4.3, DS4.6, DS4.13, phase D3a: the designer's
                # D3 steps, one step each; values by property name
                deleteConfigNodes(ids: [Int!]!, edit: ConfigEditInput): AppConfig
                setConfigNodesValues(ids: [Int!]!, values: [ChildValueInput!]!, edit: ConfigEditInput): AppConfig
                wrapConfigNodes(ids: [Int!]!, kind: String!, code: String!, values: [ChildValueInput!],
                                edit: ConfigEditInput): AppConfig
                unwrapConfigNode(id: Int!, keepRule: Boolean, edit: ConfigEditInput): AppConfig
                setConfigLayout(ownerId: Int!, slot: String, kind: String!, values: [ChildValueInput!],
                                edit: ConfigEditInput): AppConfig
                setConfigNodeHints(id: Int!, values: [ChildValueInput!]!, edit: ConfigEditInput): AppConfig
                applyConfigRuleTidyUp(containerId: Int!, edit: ConfigEditInput): AppConfig
                # formDesigner.md DS4.9-DS4.12, DS4.21, DS4.22, phase D4a: the
                # designer's D4 steps, one step each
                pasteConfigNodes(ids: [Int!]!, parentId: Int!, slot: String, position: Int,
                                 edit: ConfigEditInput): AppConfig
                duplicateFormForPlace(useRowId: Int!, newCode: String, edit: ConfigEditInput): AppConfig
                createListFor(inputId: Int!, edit: ConfigEditInput): AppConfig
                newWizardFromForm(formId: Int!, code: String!, label: String, steps: [WizardStepInput!]!,
                                  edit: ConfigEditInput): AppConfig
                undoConfigEdit(edit: ConfigEditInput!): AppConfig
                redoConfigEdit(edit: ConfigEditInput!): AppConfig
                restoreConfigEditSession(edit: ConfigEditInput!): AppConfig
                endConfigEditSession(session: String!): Boolean
                saveDataFormData(input: DataFormDataInput!): DataFormDataResult
                deleteViewEntity(viewNodeCode: String!, id: Int!): Boolean
                deleteGridEntity(dataFormCode: String!, elementCode: String!, entityId: Int!): Boolean
            }
            """;

    private static final String INPUT_AND_HELPER_TYPES_SDL = """
            # formDesigner.md DS4.19, phase D2a (a6): the fields (nodeIds of
            # pieces moved, or bindings of a piece being added) and the target
            # (parentId, slot), or a container (containerId) with its new rule
            # formDesigner.md DS4.22, phase D4a (K6): a step of a new wizard
            input WizardStepInput {
                label: String
                ids: [Int!]!
            }
            input StepHurtInput {
                formCode: String!
                nodeIds: [Int!]
                bindings: [String!]
                parentId: Int
                slot: String
                containerId: Int
                expressionRef: String
                path: String
                not: Boolean
                # formDesigner.md DS4.21, FD60 A, phase D4a (K5): the limit
                # mode: records outside new limits of inline forms
                formRefId: Int
                min: Int
                max: Int
            }
            input EvaluateInput {
                dataFormCode: String!
                entityId: Int
                changedElement: String
                formState: [MapEntryInput!]
                lockedElements: [String!]
            }
            # filteredEntitySelect.md F9: the matches of a searchable
            # reference field, with the unsaved form values as context
            input EntitySelectCandidatesInput {
                dataFormCode: String!
                elementCode: String!
                entityId: Int
                formState: [MapEntryInput!]
                term: String
                size: Int
            }
            # widgetLibrary.md WG5.2: a list asked by name (provider and
            # renderer codes), search over the whole
            # table, page from 0, size capped by the server
            input ProviderListInput {
                provider: String!
                renderer: String!
                search: String
                page: Int
                size: Int
            }
            input GridDataInput {
                dataFormCode: String!
                elementCode: String!
                entityId: Int!
                formState: [MapEntryInput!]
                page: Int
                size: Int
                userFilter: FilterNodeInput
                userSort: [SortFieldInput!]
            }
            input FilterNodeInput {
                type: FilterNodeType!
                field: String
                operator: FilterOperator
                value: String
                values: [String!]
                children: [FilterNodeInput!]
            }
            input SortFieldInput {
                field: String!
                direction: SortDirection!
            }
            input ColumnFilterScopeInput {
                viewNodeCode: String
                dataFormCode: String
                elementCode: String
            }
            input PickerCandidatesInput {
                scope: ColumnFilterScopeInput!
                columnKey: String!
                term: String
                page: Int
                size: Int
                userFilter: FilterNodeInput
                editorEntityId: Int
                # CF3.4.4 — pending-row direct field values for picker
                # candidate augmentation in create-new mode. Null/empty
                # → no augmentation (CF3.4.3 behaviour).
                pendingRowDirectValues: [PendingRowDirectValueInput!]
            }
            input PendingRowDirectValueInput {
                # Name of a DIRECT field on the row entity (no dots).
                fieldName: String!
                # Ids of the entities referenced from each pending row's
                # value for this field (frontend dedupes and drops nulls).
                ids: [Int!]!
            }
            # G7.8 — Pending-row dot-path resolution. Backend resolves the
            # row entity type from (dataFormCode, elementCode) — frontend
            # doesn't need to know the FQCN.
            input ResolveDotPathValuesInput {
                dataFormCode: String!
                elementCode: String!
                # Direct field IDs the frontend captured at child-editor
                # save time, one entry per (pendingRowIndex, fieldName).
                directValues: [DirectFieldValueInput!]!
                # Which dot-path columns to resolve, with optional renderer
                # refs for display rendering.
                dotPathColumns: [DotPathColumnInput!]!
            }
            input DirectFieldValueInput {
                pendingRowIndex: Int!
                fieldName: String!
                id: Int
            }
            input DotPathColumnInput {
                columnKey: String!
                rendererRef: String
            }
            # CF3.4.5 — ENUM dropdown options request. Backend handles the
            # restrictByVisibleRows flag (uniform frontend code path).
            input EnumValuesInput {
                scope: ColumnFilterScopeInput!
                columnKey: String!
                userFilter: FilterNodeInput
                editorEntityId: Int
                # CF3.4.6 — pending row enum values to OR-union into the
                # restricted result. One entry per direct ENUM field on
                # the row entity. Null/empty → no augmentation.
                pendingRowEnumValues: [PendingRowEnumValueInput!]
            }
            input PendingRowEnumValueInput {
                # Direct field name on the row entity (no dots).
                fieldName: String!
                # Enum constant names from pending rows.
                values: [String!]!
            }
            input MapEntryInput {
                key: String!
                value: String!
            }
            input DataFormDataInput {
                dataFormCode: String!
                entityId: Int
                values: JSON
                pendingChildren: [PendingChildInput]
                "The table this form was opened from (G9): its parentReference is set by the server"
                parent: ParentLinkInput
            }
            input ParentLinkInput {
                dataFormCode: String!
                elementCode: String!
                entityId: Int
            }
            input PendingChildInput {
                dataFormCode: String!
                "The parent form's GRID element the row was added in; the server sets the row's parentReference (G9)"
                sourceElementCode: String!
                values: JSON
                pendingChildren: [PendingChildInput]
                "A stored child of a FormRef (renderables.md phase 3-10): its values are written with the save"
                entityId: Int
                "With entityId: the stored child of a FormRef is deleted with the save (phase 3-10)"
                remove: Boolean
            }
            input ChildValueInput {
                typeCode: String!
                code: String
                enumValue: String
            }
            input SetChildValuesInput {
                id: Int!
                code: String
                values: [ChildValueInput!]!
            }
            # phase 1b-6: what an editor sends with a step (formDesigner.md
            # DS5.5, DS5.8): its session, the configuration version the step
            # was made on (an older one is refused), the step's name
            input ConfigEditInput {
                session: String!
                version: String
                step: String
            }
            # phase 1b-6: a new node at a position (position from 0 among the
            # pieces; none: the end), into the slot of the parent when given
            input InsertNodeInput {
                parentId: Int!
                slot: String
                typeCode: String!
                code: String!
                position: Int
                values: [ChildValueInput!]
                # formDesigner.md DS6.2, phase D1a: children inserted in the
                # same change (one undo step), e.g. a Table's columns
                children: [InsertChildInput!]
            }
            input InsertChildInput {
                typeCode: String!
                code: String!
                values: [ChildValueInput!]
                children: [InsertChildInput!]
            }
            input AddNodeInput {
                parentObjectId: Int
                typeCode: String!
                code: String!
                enumValue: String
            }
            input UpdateNodeInput {
                code: String
                enumValue: String
            }
            input UpdateDataFormElementFullInput {
                elementId: Int!
                code: String
                type: DataFormElementType
                dataBinding: String
                entityProviderRef: String
                entityRendererRef: String
            }
            input UpdateDataFormInput {
                formId: Int!
                code: String
                entity: String
            }
            input UpdateEntityProviderInput {
                providerId: Int!
                code: String
                entityType: String
            }
            input UpdateEntityRendererInput {
                rendererId: Int!
                code: String
                entityType: String
            }
            input CompileCheckInput {
                type: String!
                baseClass: String!
                expression: String!
                expectedEntityType: String
            }

            type EvaluateResult {
                elements: [ElementStateEntry]
            }
            # validity.md VR3: one message of the check of a form; a pending
            # row's message names the table element and starts with the row
            type ValidityResult {
                element: String!
                message: String!
            }
            type ElementStateEntry {
                key: String!
                value: ElementState
            }
            type PagedResult {
                items: [JSON]
                totalCount: Int
                page: Int
                pageSize: Int
                totalPages: Int
                # Count of rows matching the effective filter with userFilter
                # stripped — drives the embedded-GRID row-count badge per
                # gridElement.md G1.6.9. Populated only by gridData; null on
                # ENTITY_LIST viewData responses.
                baselineTotal: Int
            }
            type DataFormDataResult {
                success: Boolean!
                error: String
                dataFormCode: String
                data: DataFormData
            }
            type CompileCheckResultView {
                valid: Boolean
                errors: [CompileError]
                warnings: [CompileWarning]
                typeContext: TypeContextView
            }
            type TypeContextView {
                variables: [StringMapEntry]
                methods: [MethodInfoListEntry]
            }
            type StringMapEntry {
                key: String!
                value: String!
            }
            type MethodInfoListEntry {
                key: String!
                value: [MethodInfo]
            }
            """;
}
