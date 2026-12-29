package sciens.cyrodracs.metamodel;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import sciens.cyrodracs.appconfig.ContextBinding;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.EditabilityRule;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.SortField;
import sciens.cyrodracs.appconfig.TableColumn;
import sciens.cyrodracs.appconfig.ValidityRule;
import sciens.cyrodracs.appconfig.VisibilityRule;
import sciens.cyrodracs.form.FormActions;
import sciens.cyrodracs.form.FormContent;
import sciens.cyrodracs.form.FormMessage;
import sciens.cyrodracs.form.FormTitle;
import sciens.cyrodracs.form.Input;
import sciens.cyrodracs.form.Table;
import sciens.cyrodracs.renderer.Alert;
import sciens.cyrodracs.renderer.AlertContent;
import sciens.cyrodracs.renderer.AlertTitle;
import sciens.cyrodracs.renderer.Badge;
import sciens.cyrodracs.renderer.Box;
import sciens.cyrodracs.renderer.Chip;
import sciens.cyrodracs.renderer.Each;
import sciens.cyrodracs.renderer.EachEmpty;
import sciens.cyrodracs.renderer.Field;
import sciens.cyrodracs.renderer.FormLayout;
import sciens.cyrodracs.renderer.GridLayout;
import sciens.cyrodracs.renderer.Group;
import sciens.cyrodracs.renderer.GroupContent;
import sciens.cyrodracs.renderer.GroupTitle;
import sciens.cyrodracs.renderer.HBoxLayout;
import sciens.cyrodracs.renderer.Icon;
import sciens.cyrodracs.renderer.Image;
import sciens.cyrodracs.renderer.Injectable;
import sciens.cyrodracs.renderer.LayoutHints;
import sciens.cyrodracs.renderer.Literal;
import sciens.cyrodracs.renderer.OptionalGroup;
import sciens.cyrodracs.renderer.Range;
import sciens.cyrodracs.renderer.Ref;
import sciens.cyrodracs.renderer.Separator;
import sciens.cyrodracs.renderer.Spacing;
import sciens.cyrodracs.renderer.StatusDot;
import sciens.cyrodracs.renderer.Stretch;
import sciens.cyrodracs.renderer.Text;
import sciens.cyrodracs.renderer.VBoxLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The framework's metamodel as a Spring bean (metamodel.md MM3): a
 * {@link MetamodelRegistry} built from an explicit list of kind classes, the
 * interim form until classpath scanning (MM11). A broken description stops
 * the start with a {@link MetamodelException}.
 */
@Configuration(proxyBeanMethods = false)
public class MetamodelConfiguration {

    /**
     * The renderer kinds of renderables.md step 1a and the shared
     * {@link VisibilityRule} (RN3.1). Registered in production since phase
     * 1a-0, together with the V script of their type rows (V0069) and the
     * {@code position} column.
     */
    public static final List<Class<?>> RENDERER_KINDS = List.of(
            Text.class, Field.class, Literal.class, Range.class, OptionalGroup.class, VisibilityRule.class);

    /**
     * The renderer kinds of renderables.md step 1b: the display leaves Badge,
     * Chip, StatusDot (phase 1b-1); Box with HBoxLayout and VBoxLayout,
     * LayoutHints, Stretch and Spacing (phase 1b-2); Ref (phase 1b-3); Each
     * with its slot EachEmpty (phase 1b-4); Injectable (phase 1b-5). In
     * {@link #FRAMEWORK_KINDS} since phase 3-0 (renderables.md RN15.6, P107 B),
     * together with the V script of their type rows (V0072). They can be
     * stored and checked, but no place draws them yet: the checker warns
     * {@code NOT_DRAWN_YET} ({@link #NOT_DRAWN_IN_CELL}, {@link #NOT_DRAWN_IN_SELECT}).
     */
    public static final List<Class<?>> STEP_1B_KINDS = List.of(Badge.class, Chip.class, StatusDot.class,
            Box.class, HBoxLayout.class, VBoxLayout.class, LayoutHints.class, Stretch.class, Spacing.class,
            Ref.class, Each.class, EachEmpty.class, Injectable.class);

    /**
     * The renderer kinds of renderables.md step 2 (phase R2A, RN14): Group and
     * Alert with their slot kinds GroupTitle, GroupContent, AlertTitle,
     * AlertContent; GridLayout; Separator (LayoutHints, a step-1b kind, gains
     * its column span); phase R2B: Icon, Image and the read-only FormLayout
     * (LayoutHints gains label and spanBothColumns; Text, Field, Range and
     * Literal gain the property {@code role}, described only while GroupTitle
     * is registered, {@code ConfigProperty.requires}). In
     * {@link #FRAMEWORK_KINDS} since phase 3-0 with {@link #STEP_1B_KINDS}
     * (V0072, the four role rows included).
     */
    public static final List<Class<?>> STEP_2_KINDS = List.of(Group.class, GroupTitle.class, GroupContent.class,
            Alert.class, AlertTitle.class, AlertContent.class, GridLayout.class, Separator.class,
            Icon.class, Image.class, FormLayout.class);

    /**
     * The kinds of a form tree (renderables.md RN15.2, step 3's storage part):
     * the Form ({@link DataForm}, annotated in place) with its slot kinds
     * {@link FormTitle}, {@link FormContent}, {@link FormMessage},
     * {@link FormActions}, and the pieces {@link Input} (code
     * {@code DataFormElement}) and {@link Table}; since phase 3-1 also the
     * old classes of their children {@link ValidityRule},
     * {@link EditabilityRule}, {@link ContextBinding} and {@link TableColumn}
     * (old codes, old places). <b>Not in the production descriptors</b> until
     * V0073 converts the forms (P112 A): the type rows are still the flat
     * ones, so the descriptors, {@code descriptors.json}, the type-row check
     * and the schema leave them out. Since phase 3-1 the form loader
     * ({@code sciens.cyrodracs.form.FormLoader}) reads every form with them
     * ({@link #formRegistry}), in both shapes (renderables.md RN15.7). V0072
     * wrote the type rows of the new codes already (the slots, {@code Table}
     * and its three new properties); the kept codes move to their new place
     * with V0073. Tests use {@link #withStep3Kinds()}.
     */
    public static final List<Class<?>> STEP_3_KINDS = List.of(DataForm.class, FormTitle.class, FormContent.class,
            FormMessage.class, FormActions.class, Input.class, Table.class,
            ValidityRule.class, EditabilityRule.class, ContextBinding.class, TableColumn.class);

    /**
     * The configured kinds, listed by hand until scanning (MM11): the pilot
     * (MM9), since phase 1a-0 {@link #RENDERER_KINDS}, since phase 3-0
     * {@link #STEP_1B_KINDS} and {@link #STEP_2_KINDS} (renderables.md RN15.6).
     */
    public static final List<Class<?>> FRAMEWORK_KINDS = frameworkKinds();

    private static List<Class<?>> frameworkKinds() {
        List<Class<?>> kinds = new ArrayList<>(List.of(EntityRenderer.class, SortField.class));
        kinds.addAll(RENDERER_KINDS);
        kinds.addAll(STEP_1B_KINDS);
        kinds.addAll(STEP_2_KINDS);
        return List.copyOf(kinds);
    }

    /**
     * Kinds that a list cell does not draw yet (renderables.md RN15.3, P109 A):
     * the checker warns {@code NOT_DRAWN_YET} on every stored renderer node of
     * one of them. Phase 1b-8 (the places switch) empties it.
     */
    public static final Set<Class<?>> NOT_DRAWN_IN_CELL = notDrawn(STEP_1B_KINDS, STEP_2_KINDS);

    /** Kinds that a select (plain text) does not draw yet (RN15.3); phase 1b-8 empties it. */
    public static final Set<Class<?>> NOT_DRAWN_IN_SELECT = notDrawn(STEP_1B_KINDS, STEP_2_KINDS);

    /**
     * Kinds that a form does not draw yet in its content slot (RN15.3): every
     * renderer kind except the FormLayout, the content slot's default layout
     * (Input and Table are drawn). Phase 3-6 (display pieces in forms) shrinks
     * it. Checked once forms are trees (phase 3-1 onwards).
     */
    public static final Set<Class<?>> NOT_DRAWN_IN_FORM = notDrawnInForm();

    @SafeVarargs
    private static Set<Class<?>> notDrawn(List<Class<?>>... lists) {
        Set<Class<?>> out = new LinkedHashSet<>();
        for (List<Class<?>> l : lists) out.addAll(l);
        return Collections.unmodifiableSet(out);
    }

    private static Set<Class<?>> notDrawnInForm() {
        Set<Class<?>> out = new LinkedHashSet<>(STEP_1B_KINDS);
        out.addAll(STEP_2_KINDS);
        out.remove(FormLayout.class);
        return Collections.unmodifiableSet(out);
    }

    /** The registry of {@link #FRAMEWORK_KINDS}; also for unit tests that build services by hand. */
    public static MetamodelRegistry frameworkRegistry() {
        return MetamodelRegistry.of(FRAMEWORK_KINDS);
    }

    /**
     * The production registry: the step-1b kinds joined production in phase
     * 3-0. Kept for the tests written for step 1b.
     */
    public static MetamodelRegistry withStep1bKinds() {
        return frameworkRegistry();
    }

    /**
     * The production registry: the step-2 kinds joined production in phase
     * 3-0. Kept for the tests written for step 2.
     */
    public static MetamodelRegistry withStep2Kinds() {
        return frameworkRegistry();
    }

    /**
     * The production kinds plus {@link #STEP_3_KINDS}: for tests of the form
     * kinds, never for the application's registry.
     */
    public static MetamodelRegistry withStep3Kinds() {
        List<Class<?>> kinds = new ArrayList<>(FRAMEWORK_KINDS);
        kinds.addAll(STEP_3_KINDS);
        return MetamodelRegistry.of(kinds);
    }

    /**
     * The registry the form loader reads forms with (renderables.md RN15.7,
     * phase 3-1): the given one when it describes forms already (from V0073
     * on), else its kinds plus {@link #STEP_3_KINDS}. Never used for the
     * descriptors, the type rows or the schema.
     */
    public static MetamodelRegistry formRegistry(MetamodelRegistry production) {
        if (production.kindOf(DataForm.class).isPresent()) return production;
        List<Class<?>> kinds = new ArrayList<>();
        production.kinds().forEach(k -> kinds.add(k.javaClass()));
        STEP_3_KINDS.stream().filter(k -> !kinds.contains(k)).forEach(kinds::add);
        return MetamodelRegistry.of(kinds);
    }

    @Bean
    public MetamodelRegistry metamodelRegistry() {
        return frameworkRegistry();
    }
}
