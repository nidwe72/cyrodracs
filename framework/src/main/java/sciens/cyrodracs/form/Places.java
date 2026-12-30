package sciens.cyrodracs.form;

import sciens.cyrodracs.metamodel.ConfigChild;
import sciens.cyrodracs.metamodel.ConfigChildren;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.Holds;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import sciens.cyrodracs.metamodel.PlaceHolds;
import sciens.cyrodracs.renderer.Slot;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a place holds (formDesigner.md DS3.8; phase D2a, item a2): one helper
 * for the three readers of the rule, the structure rule of the tree editor
 * ({@code AppConfigMutationService.checkPlacement}, BUG-place's chain check),
 * the loader ({@link FormLoader#drawnIn}) and the checker
 * ({@link FormChecks}). It reads the kind descriptions: a kind's
 * {@code children} relation ({@link ConfigChildren#holds()}), for a slot kind
 * its class's {@link PlaceHolds}. Before D2a the rule was written out by hand
 * in each of them ({@code FIELD_PLACES}, {@code ACTION_PLACES}, the Tabs and
 * Wizard special cases, the button types of a table's slots).
 */
public final class Places {

    private Places() {}

    private static final Map<Class<?>, Holds> HOLDS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, List<String>> ACTION_TYPES = new ConcurrentHashMap<>();
    private static volatile Map<String, Class<?>> byCode;

    /** What the children of a kind hold; {@link Holds#NONE} for a kind without pieces (a Group: its slots hold them). */
    public static Holds holds(Class<?> kind) {
        if (kind == null) return Holds.NONE;
        return HOLDS.computeIfAbsent(kind, k -> {
            PlaceHolds ph = k.getAnnotation(PlaceHolds.class);
            if (ph != null) return ph.value();
            ConfigChildren a = childrenOf(k);
            return a == null ? Holds.NONE : a.holds();
        });
    }

    /** {@link #holds(Class)} by kind code ({@code GroupContent}, {@code Tabs} …); NONE for an unknown code. */
    public static Holds holds(String kindCode) {
        return holds(kindClass(kindCode));
    }

    /** For a place that holds {@link Holds#ACTIONS}: the action types it runs ({@code ADD} …); empty otherwise. */
    public static List<String> actionTypes(Class<?> kind) {
        if (kind == null) return List.of();
        return ACTION_TYPES.computeIfAbsent(kind, k -> {
            PlaceHolds ph = k.getAnnotation(PlaceHolds.class);
            if (ph != null) return List.of(ph.actionTypes());
            ConfigChildren a = childrenOf(k);
            return a == null ? List.of() : List.of(a.actionTypes());
        });
    }

    public static List<String> actionTypes(String kindCode) {
        return actionTypes(kindClass(kindCode));
    }

    /** True when the kind's place draws fields (FormContent, GroupContent, Box, TabContent, StepContent). */
    public static boolean isFieldPlace(String kindCode) {
        return holds(kindCode) == Holds.FIELDS;
    }

    /** True for a slot kind (GroupContent, TableActions …): the implicit box of a composite (RN2.8). */
    public static boolean isSlot(String kindCode) {
        Class<?> c = kindClass(kindCode);
        return c != null && Slot.class.isAssignableFrom(c);
    }

    /**
     * What the place inside a container holds, for the loaded form tree: a
     * Box, a Tabs or a Wizard hold their children themselves; a Group, a Tab
     * or a Step through their {@code content} slot.
     */
    public static Holds holdsInside(Object container) {
        if (container == null) return Holds.NONE;
        Holds own = holds(container.getClass());
        if (own != Holds.NONE) return own;
        Field content = field(container.getClass(), "content");
        if (content != null && content.isAnnotationPresent(ConfigChild.class)) return holds(content.getType());
        return Holds.NONE;
    }

    /** The kind class of a framework kind code; null when unknown. */
    public static Class<?> kindClass(String kindCode) {
        if (kindCode == null) return null;
        Map<String, Class<?>> m = byCode;
        if (m == null) {
            m = new HashMap<>();
            for (Class<?> c : MetamodelConfiguration.FRAMEWORK_KINDS) {
                ConfigKind k = c.getAnnotation(ConfigKind.class);
                if (k != null) m.put(k.value(), c);
            }
            byCode = m;
        }
        return m.get(kindCode);
    }

    private static ConfigChildren childrenOf(Class<?> k) {
        Field f = field(k, "children");
        return f == null ? null : f.getAnnotation(ConfigChildren.class);
    }

    private static Field field(Class<?> k, String name) {
        for (Class<?> c = k; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) if (f.getName().equals(name)) return f;
        }
        return null;
    }

    /** For tests and the docs: every kind code with what its children hold. */
    static Map<String, Holds> all() {
        Map<String, Holds> out = new java.util.TreeMap<>();
        kindClass("");
        for (var e : byCode.entrySet()) out.put(e.getKey(), holds(e.getValue()));
        return out;
    }
}
