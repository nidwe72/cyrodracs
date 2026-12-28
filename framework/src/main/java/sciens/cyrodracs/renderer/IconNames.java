package sciens.cyrodracs.renderer;

import sciens.cyrodracs.metamodel.ValueSet;

import java.util.List;
import java.util.Set;

/**
 * The framework's icon list (renderables.md RN14.8, parley P79 A; phase R2B):
 * Material icon names, the value set {@value #VALUE_SET_NAME} of the property
 * {@code icon} of {@link Icon} and the names the Java helper
 * {@code RendererInjectable.icon(...)} accepts. The list exists twice: here
 * and as the Dart table name → {@code IconData} in {@code cyrodracs_frontend}
 * ({@code lib/widgets/rendered/icon_names.dart}); a test of the library
 * compares the two (check, don't sync). Names are only ever added, always to
 * both lists. Apps may register more names later.
 */
public final class IconNames {

    /** The name of the value set (ConfigProperty.valueSet). */
    public static final String VALUE_SET_NAME = "icon";

    /** The names, in the order of RN14.8. */
    public static final List<String> NAMES = List.of(
            "person", "people", "group", "business", "badge",
            "account_circle", "mail", "phone", "smartphone", "fax", "language",
            "link", "chat", "place", "home", "location_city", "public", "flag",
            "event", "schedule", "calendar_today", "history", "timer", "euro",
            "payments", "shopping_cart", "receipt", "info", "check_circle",
            "warning", "error", "help", "block", "done", "close", "star",
            "favorite", "lock", "visibility", "photo_camera", "camera", "image",
            "broken_image", "description", "attach_file", "label", "sell",
            "category", "folder", "work", "school", "build", "settings", "notes",
            "edit_note", "directions_car", "flight", "hiking", "directions_walk");

    private static final Set<String> SET = Set.copyOf(NAMES);

    /** The value set of the loader: a name outside the list is the warning {@code UNKNOWN_ICON} and left unset. */
    public static final ValueSet VALUE_SET = new ValueSet() {
        @Override
        public boolean contains(String value) {
            return isKnown(value);
        }

        @Override
        public String issueCode() {
            return "UNKNOWN_ICON";
        }

        @Override
        public String describe() {
            return "a name of the framework's icon list";
        }
    };

    private IconNames() {}

    /** True for a name of the list. */
    public static boolean isKnown(String name) {
        return name != null && SET.contains(name);
    }
}
