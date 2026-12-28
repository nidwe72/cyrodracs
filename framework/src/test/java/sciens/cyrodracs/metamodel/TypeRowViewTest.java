package sciens.cyrodracs.metamodel;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The type rows the descriptors stand for (metamodel.md MM7, S0-3). The
 * expected lines are the pilot's rows as they are in the photracs snapshot,
 * its dev database and the demo dump (compared once, 2026-12-28: no difference),
 * quirks included: {@code EntityRendererEntityType} an enum row of a String
 * with a value set, {@code EntityRendererSearchField} a collection naming its
 * element type, {@code SortDirection} outside the prefix pattern.
 */
class TypeRowViewTest {

    static final List<String> PILOT_ROWS = List.of(
            "EntityRenderer|AppConfig|entityRenderers|1|0|sciens.cyrodracs.appconfig.EntityRenderer",
            "EntityRendererEntityType|EntityRenderer|entityType|0|1|java.lang.String",
            "EntityRendererTemplate|EntityRenderer|template|0|0|java.lang.String",
            "EntityRendererSearchField|EntityRenderer|searchFields|1|0|java.lang.String",
            "EntityRendererSortField|EntityRenderer|sortFields|1|0|sciens.cyrodracs.appconfig.SortField",
            "EntityRendererSortFieldField|EntityRendererSortField|field|0|0|java.lang.String",
            "EntityRendererSortFieldDirection|EntityRendererSortField|direction|0|1|sciens.cyrodracs.appconfig.SortDirection",
            "SortField|EntityProvider|sortFields|1|0|sciens.cyrodracs.appconfig.SortField",
            "SortFieldField|SortField|field|0|0|java.lang.String",
            "SortDirection|SortField|direction|0|1|sciens.cyrodracs.appconfig.SortDirection");

    @Test
    void thePilotsRowsAreTheOldRows() {
        assertEquals(PILOT_ROWS, TypeRowView.lines(MetamodelConfiguration.frameworkRegistry()).subList(0, PILOT_ROWS.size()));
    }

    /**
     * Descriptors = rows of the migration (renderables.md phase 1a-0, P57 A):
     * the type rows V0069 writes are exactly the rows of the kinds registered
     * after the pilot, in the same order. The script is the copy the
     * databases get; a kind changed without a new script fails here.
     */
    @Test
    void theRowsOfV0069AreTheRendererKindsRows() throws Exception {
        Path script = Path.of("src/main/resources/db/migrations/V0069__renderer_types_and_position.py");
        String text = Files.readString(script);
        String rows = text.substring(text.indexOf("ROWS = ["), text.indexOf("]\n", text.indexOf("ROWS = [")));
        Matcher m = Pattern.compile("\\(\\s*'([^']*)',\\s*(None|'[^']*'),\\s*(None|'[^']*'),\\s*(\\d),\\s*(\\d),\\s*'([^']*)'\\)")
                .matcher(rows);
        List<String> fromScript = new ArrayList<>();
        while (m.find()) {
            fromScript.add(String.join("|", m.group(1), unquote(m.group(2)), unquote(m.group(3)), m.group(4),
                    m.group(5), m.group(6)));
        }
        List<String> all = TypeRowView.lines(MetamodelConfiguration.frameworkRegistry());
        assertEquals(all.subList(PILOT_ROWS.size(), all.size()), fromScript);
    }

    private static String unquote(String s) {
        return s.equals("None") ? "-" : s.substring(1, s.length() - 1);
    }

    @ConfigKind("Box")
    public static class Box {
        @ConfigProperty Integer depth;
    }

    @Test
    void aKindWithoutLegacyPlaceHasNoParent() {
        assertEquals(List.of("Box|-|-|0|0|" + Box.class.getName(), "BoxDepth|Box|depth|0|0|java.lang.Integer"),
                TypeRowView.lines(MetamodelRegistry.of(Box.class)));
    }

    @Test
    void differencesNameMissingAndChangedRowsOnly() {
        List<TypeRow> expected = TypeRowView.of(MetamodelConfiguration.frameworkRegistry());
        assertEquals(List.of(), TypeRowView.differences(expected, expected));

        List<TypeRow> stored = new ArrayList<>(expected);
        stored.removeIf(r -> r.code().equals("SortFieldField"));
        stored.replaceAll(r -> r.code().equals("EntityRendererEntityType")
                ? new TypeRow(r.code(), r.parentCode(), r.fieldName(), r.collection(), false, r.javaType()) : r);
        stored.add(new TypeRow("Other", null, null, false, false, "x"));

        List<String> d = TypeRowView.differences(expected, stored);
        assertEquals(2, d.size(), d.toString());
        assertTrue(d.get(0).startsWith("type row EntityRendererEntityType differs from the descriptors: expected"
                + " parent=EntityRenderer, field_name=entityType, is_collection=0, is_enum=1"), d.get(0));
        assertTrue(d.get(0).contains("found parent=EntityRenderer, field_name=entityType, is_collection=0, is_enum=0"));
        assertTrue(d.get(1).startsWith("type row SortFieldField is missing"), d.get(1));
    }
}
