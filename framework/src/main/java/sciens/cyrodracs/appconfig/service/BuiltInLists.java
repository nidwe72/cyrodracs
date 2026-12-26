package sciens.cyrodracs.appconfig.service;

import sciens.cyrodracs.appconfig.ColumnFilterType;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.appconfig.ExpressionType;
import sciens.cyrodracs.appconfig.FilterNodeType;
import sciens.cyrodracs.appconfig.FilterOperator;
import sciens.cyrodracs.appconfig.InjectableBaseClass;
import sciens.cyrodracs.appconfig.ProviderListItem;
import sciens.cyrodracs.appconfig.SortDirection;
import sciens.cyrodracs.appconfig.ViewNodeType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The framework's built-in lists of the generic list query
 * (`widgetLibrary.md` WG5.2, WG5.3): fixed lists from the code, no
 * records. Their names carry the reserved prefix {@value #PREFIX}, which
 * an application's provider and renderer codes may not use (the checker
 * warns, {@code RESERVED_PREFIX}).
 *
 * <ul>
 *   <li>{@code cy:elementTypes}: the form element types; renderer
 *       {@code elementType} (label "Entity select") or {@code code}
 *       (label = the constant).</li>
 *   <li>{@code cy:enumValues:<Enum>}: the values of one of the
 *       configuration's enums ({@link #ENUMS}); renderer {@code code}.</li>
 * </ul>
 * Later lists (texts, T1) come here too.
 */
public final class BuiltInLists {

    public static final String PREFIX = "cy:";
    public static final String ELEMENT_TYPES = PREFIX + "elementTypes";
    public static final String ENUM_VALUES = PREFIX + "enumValues:";

    /** The renderer that shows a value as its constant. */
    public static final String CODE_RENDERER = "code";
    /** The renderer that shows an element type in words. */
    public static final String ELEMENT_TYPE_RENDERER = "elementType";

    /** The enums whose values {@code cy:enumValues:<Enum>} lists: fixed codes of the configuration. */
    static final Map<String, Class<? extends Enum<?>>> ENUMS = enums(
            ColumnFilterType.class, DataFormElementType.class, DisplayTone.class, ExpressionType.class, FilterNodeType.class,
            FilterOperator.class, InjectableBaseClass.class, SortDirection.class, ViewNodeType.class);

    private BuiltInLists() {}

    /** Does {@code code} carry the reserved prefix? */
    public static boolean isReserved(String code) {
        return code != null && code.startsWith(PREFIX);
    }

    /** All entries of built-in list {@code name} as {@code renderer} draws them. */
    static List<ProviderListItem> entries(String name, String renderer) {
        if (ELEMENT_TYPES.equals(name)) {
            fits(name, renderer, Set.of(ELEMENT_TYPE_RENDERER, CODE_RENDERER));
            List<ProviderListItem> items = new ArrayList<>();
            for (DataFormElementType t : DataFormElementType.values()) {
                items.add(ProviderListItem.entry(t.name(),
                        ELEMENT_TYPE_RENDERER.equals(renderer) ? words(t.name()) : t.name()));
            }
            return items;
        }
        if (name.startsWith(ENUM_VALUES)) {
            Class<? extends Enum<?>> type = ENUMS.get(name.substring(ENUM_VALUES.length()));
            if (type == null) {
                throw new ProviderListRefusedException("Unknown built-in list '" + name
                        + "'; enum values are listed for " + ENUMS.keySet());
            }
            fits(name, renderer, Set.of(CODE_RENDERER));
            return Arrays.stream(type.getEnumConstants())
                    .map(c -> ProviderListItem.entry(c.name(), c.name())).toList();
        }
        throw new ProviderListRefusedException("Unknown built-in list '" + name + "'; the prefix '"
                + PREFIX + "' is reserved for the framework's lists (" + ELEMENT_TYPES + ", "
                + ENUM_VALUES + "<Enum>)");
    }

    /** "ENTITY_SELECT" as "Entity select", "DATE_PICKER__YEAR_MONTH" as "Date picker year month". */
    static String words(String constant) {
        String text = constant.replaceAll("_+", " ").trim().toLowerCase(Locale.ROOT);
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static void fits(String name, String renderer, Set<String> renderers) {
        if (!renderers.contains(renderer)) {
            throw new ProviderListRefusedException("Renderer '" + renderer + "' does not fit the list '"
                    + name + "'; it is drawn by " + renderers.stream().sorted().toList());
        }
    }

    @SafeVarargs
    private static Map<String, Class<? extends Enum<?>>> enums(Class<? extends Enum<?>>... types) {
        Map<String, Class<? extends Enum<?>>> byName = new LinkedHashMap<>();
        for (Class<? extends Enum<?>> t : types) byName.put(t.getSimpleName(), t);
        return java.util.Collections.unmodifiableMap(byName);
    }
}
