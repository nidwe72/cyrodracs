package sciens.cyrodracs.appconfig.service;

import sciens.cyrodracs.appconfig.ContextBinding;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.appconfig.EditabilityRule;
import sciens.cyrodracs.appconfig.ValidityRule;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.service.AppConfigTreeBuilder.BuildContext;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The hand-written form builder as it was until phase 2 (flat forms only),
 * moved out of {@link AppConfigTreeBuilder} in phase 3-1: forms are loaded by
 * the generic loader now ({@code sciens.cyrodracs.form.FormLoader},
 * renderables.md RN15.7). Kept unchanged as the "before" of old = new
 * (RN15.12) through {@link AppConfigTreeBuilder#buildFormsWithOldBuilder()};
 * never used by the running app. Goes with the flat reading (after REL080).
 */
final class OldFormBuilder {

    private OldFormBuilder() {}

    static DataForm buildDataForm(AppConfigObjectEntity entity,
                                   BuildContext ctx) {
        DataForm form = new DataForm();
        form.setId(entity.getId());
        form.setCode(entity.getCode());

        Map<String, DataFormElement> elements = new LinkedHashMap<>();
        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            if ("DataFormElement".equals(ctx.typeOf(child))) {
                DataFormElement element = buildDataFormElement(child, ctx);
                ctx.putUnique(elements, element.getCode(), element,
                        "element of form '" + entity.getCode() + "'", child);
            } else if ("DataFormEntityType".equals(ctx.typeOf(child)) && child.getEnumValue() != null) {
                form.setEntity(ctx.entityTypeOf(child));
                form.setEntityNodeId(child.getId());
            } else if ("DataFormLabel".equals(ctx.typeOf(child))) {
                form.setLabel(child.getCode());
                form.setLabelNodeId(child.getId());
            }
        }
        form.setElements(elements);
        return form;
    }

    private static DataFormElement buildDataFormElement(AppConfigObjectEntity entity,
                                                 BuildContext ctx) {
        DataFormElement element = new DataFormElement();
        element.setId(entity.getId());
        element.setCode(entity.getCode());

        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            String childTypeCode = ctx.typeOf(child);
            if ("DataFormElementType".equals(childTypeCode) && child.getEnumValue() != null) {
                element.setType(ctx.enumOf(DataFormElementType.class, child));
                element.setTypeNodeId(child.getId());
            } else if ("DisplayTone".equals(childTypeCode) && child.getEnumValue() != null) {
                // the colour role of a display element (widgetLibrary.md WG8.1)
                element.setTone(ctx.enumOf(DisplayTone.class, child));
                element.setToneNodeId(child.getId());
            } else if ("GridDataFormRef".equals(childTypeCode)) {
                element.setDataFormRef(child.getCode());
                element.setDataFormRefNodeId(child.getId());
            } else if ("GridAllowAdd".equals(childTypeCode)) {
                element.setAllowAdd(!"false".equalsIgnoreCase(child.getCode()));
                element.setAllowAddNodeId(child.getId());
            } else if ("ParentReference".equals(childTypeCode)) {
                element.setParentReference(child.getCode());
                element.setParentReferenceNodeId(child.getId());
            } else if ("DataBinding".equals(childTypeCode)) {
                element.setDataBinding(child.getCode());
                element.setDataBindingNodeId(child.getId());
            } else if ("EntityProviderRef".equals(childTypeCode)) {
                element.setEntityProviderRef(child.getCode());
                element.setEntityProviderRefNodeId(child.getId());
            } else if ("EntityRendererRef".equals(childTypeCode)) {
                element.setEntityRendererRef(child.getCode());
                element.setEntityRendererRefNodeId(child.getId());
            } else if ("GridTableColumn".equals(childTypeCode)) {
                element.getTableColumns().add(AppConfigTreeBuilder.buildTableColumn(child, ctx,
                        "GridTableColumnKey", "GridTableColumnHeader", "GridTableColumnRendererRef",
                        "GridTableColumnRestrictByVisibleRows"));
            } else if ("ReloadOnChangeOf".equals(childTypeCode)) {
                element.getReloadOnChangeOf().add(child.getCode());
            } else if ("Mandatory".equals(childTypeCode)) {
                element.setMandatory("true".equalsIgnoreCase(child.getCode()));
                element.setMandatoryNodeId(child.getId());
            } else if ("VisibilityRule".equals(childTypeCode)) {
                element.setVisibilityRule(buildVisibilityRule(child, ctx));
            } else if ("Editable".equals(childTypeCode)) {
                element.setEditable("true".equalsIgnoreCase(child.getCode()));
                element.setEditableNodeId(child.getId());
            } else if ("EditabilityRule".equals(childTypeCode)) {
                EditabilityRule rule = new EditabilityRule();
                rule.setId(child.getId());
                rule.setCode(child.getCode());
                for (AppConfigObjectEntity ref : ctx.childrenOf(child.getId())) {
                    if ("EditabilityExpressionRef".equals(ctx.typeOf(ref))) {
                        rule.setExpressionRef(ref.getCode());
                        rule.setExpressionRefNodeId(ref.getId());
                    }
                }
                element.setEditabilityRule(rule);
            } else if ("ValidityRule".equals(childTypeCode)) {
                ValidityRule rule = new ValidityRule();
                rule.setId(child.getId());
                rule.setCode(child.getCode());
                for (AppConfigObjectEntity ref : ctx.childrenOf(child.getId())) {
                    if ("ValidityExpressionRef".equals(ctx.typeOf(ref))) {
                        rule.setExpressionRef(ref.getCode());
                        rule.setExpressionRefNodeId(ref.getId());
                    }
                }
                element.setValidityRule(rule);
            } else if ("ContextBinding".equals(childTypeCode)) {
                element.getContextBindings().add(buildContextBinding(child, ctx));
            }
        }
        return element;
    }

    private static ContextBinding buildContextBinding(AppConfigObjectEntity entity,
                                                BuildContext ctx) {
        ContextBinding binding = new ContextBinding();
        binding.setId(entity.getId());
        binding.setCode(entity.getCode());

        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            String childTypeCode = ctx.typeOf(child);
            if ("ContextBindingTarget".equals(childTypeCode)) {
                binding.setTarget(child.getCode());
                binding.setTargetNodeId(child.getId());
            } else if ("ContextBindingSource".equals(childTypeCode)) {
                binding.setSource(child.getCode());
                binding.setSourceNodeId(child.getId());
            }
        }
        return binding;
    }

    private static VisibilityRule buildVisibilityRule(AppConfigObjectEntity entity,
                                               BuildContext ctx) {
        VisibilityRule rule = new VisibilityRule();
        rule.setId(entity.getId());
        rule.setCode(entity.getCode());

        for (AppConfigObjectEntity child : ctx.childrenOf(entity.getId())) {
            String childTypeCode = ctx.typeOf(child);
            if ("VisibilityExpressionRef".equals(childTypeCode)) {
                rule.setExpressionRef(child.getCode());
                rule.setExpressionRefNodeId(child.getId());
            } else if ("VisibilityRulePath".equals(childTypeCode)) {
                // the path form is read only so the checker can refuse it on a
                // form element (renderables.md RN3.4, P7 A); forms evaluate the
                // expression form only until step 3
                rule.setPath(child.getCode());
                rule.setPathNodeId(child.getId());
            } else if ("VisibilityRuleNegate".equals(childTypeCode)) {
                rule.setNegate(Boolean.parseBoolean(child.getCode() == null ? null : child.getCode().strip()));
                rule.setNegateNodeId(child.getId());
            }
        }
        return rule;
    }
}
