package sciens.cyrodracs.metamodel;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.appconfig.SortField;
import sciens.cyrodracs.appconfig.VisibilityRule;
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
import java.util.List;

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
     * The renderer kinds of renderables.md step 1b built so far: the display
     * leaves Badge, Chip, StatusDot (phase 1b-1); Box with HBoxLayout and
     * VBoxLayout, LayoutHints, Stretch and Spacing (phase 1b-2); Ref (phase
     * 1b-3); Each with its slot EachEmpty (phase 1b-4); Injectable (phase
     * 1b-5). <b>Not</b> in
     * {@link #FRAMEWORK_KINDS}: they join it together with the V script of
     * their type rows (phase 1b-8 or a script of their own), so production
     * descriptors, {@code descriptors.json}, the type rows and the GraphQL
     * schema stay unchanged until then. Tests and previews use
     * {@link #withStep1bKinds()}.
     */
    public static final List<Class<?>> STEP_1B_KINDS = List.of(Badge.class, Chip.class, StatusDot.class,
            Box.class, HBoxLayout.class, VBoxLayout.class, LayoutHints.class, Stretch.class, Spacing.class,
            Ref.class, Each.class, EachEmpty.class, Injectable.class);

    /**
     * The renderer kinds of renderables.md step 2 built so far (phase R2A,
     * RN14): Group and Alert with their slot kinds GroupTitle, GroupContent,
     * AlertTitle, AlertContent; GridLayout; Separator (LayoutHints, a step-1b
     * kind, gains its column span); phase R2B: Icon, Image and the read-only
     * FormLayout (LayoutHints gains label and spanBothColumns; Text, Field,
     * Range and Literal gain the property {@code role}, described only while
     * GroupTitle is registered, {@code ConfigProperty.requires}). <b>Not</b> in {@link #FRAMEWORK_KINDS},
     * like {@link #STEP_1B_KINDS}: production descriptors,
     * {@code descriptors.json}, the type rows and the GraphQL schema stay
     * unchanged until their V script. Tests and previews use
     * {@link #withStep2Kinds()}.
     */
    public static final List<Class<?>> STEP_2_KINDS = List.of(Group.class, GroupTitle.class, GroupContent.class,
            Alert.class, AlertTitle.class, AlertContent.class, GridLayout.class, Separator.class,
            Icon.class, Image.class, FormLayout.class);

    /**
     * The configured kinds, listed by hand until scanning (MM11): the pilot
     * (MM9) and, since phase 1a-0, {@link #RENDERER_KINDS}.
     */
    public static final List<Class<?>> FRAMEWORK_KINDS = frameworkKinds();

    private static List<Class<?>> frameworkKinds() {
        List<Class<?>> kinds = new ArrayList<>(List.of(EntityRenderer.class, SortField.class));
        kinds.addAll(RENDERER_KINDS);
        return List.copyOf(kinds);
    }

    /** The registry of {@link #FRAMEWORK_KINDS}; also for unit tests that build services by hand. */
    public static MetamodelRegistry frameworkRegistry() {
        return MetamodelRegistry.of(FRAMEWORK_KINDS);
    }

    /**
     * The production kinds plus {@link #STEP_1B_KINDS}: for tests and previews
     * of the step-1b kinds, never for the application's registry.
     */
    public static MetamodelRegistry withStep1bKinds() {
        List<Class<?>> kinds = new ArrayList<>(FRAMEWORK_KINDS);
        kinds.addAll(STEP_1B_KINDS);
        return MetamodelRegistry.of(kinds);
    }

    /**
     * The production kinds plus {@link #STEP_1B_KINDS} and {@link #STEP_2_KINDS}:
     * for tests and previews of the step-2 kinds, never for the application's
     * registry.
     */
    public static MetamodelRegistry withStep2Kinds() {
        List<Class<?>> kinds = new ArrayList<>(FRAMEWORK_KINDS);
        kinds.addAll(STEP_1B_KINDS);
        kinds.addAll(STEP_2_KINDS);
        return MetamodelRegistry.of(kinds);
    }

    @Bean
    public MetamodelRegistry metamodelRegistry() {
        return frameworkRegistry();
    }
}
