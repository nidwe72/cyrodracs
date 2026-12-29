package sciens.cyrodracs.renderer;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.appconfig.EntityRenderer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static sciens.cyrodracs.renderer.BoxesTest.box;
import static sciens.cyrodracs.renderer.DisplayLeavesTest.badge;
import static sciens.cyrodracs.renderer.GroupsAndGridsTest.group;
import static sciens.cyrodracs.renderer.RefsTest.named;
import static sciens.cyrodracs.renderer.RefsTest.ref;
import static sciens.cyrodracs.renderer.RendererKindsTest.field;
import static sciens.cyrodracs.renderer.RendererKindsTest.literal;
import static sciens.cyrodracs.renderer.VisibilityRuleTest.rule;

/**
 * The trace of the render service (renderables.md RN7.3, RN8; phase 1b-7,
 * for the tree editor's preview of 1b-6, P131 A): every part of the filled
 * tree names the pieces of the rendered renderer that gave it ({@code pieces},
 * codes from the root down); runs become {@code run} nodes with one span per
 * piece; what a Ref brings is named by the Ref; a piece that draws nothing is
 * in no list; without the trace the tree and the plain string are unchanged.
 */
class TraceTest {

    private static final Locale GB = Locale.forLanguageTag("en-GB");

    private static GroupsAndGridsTest.Card card() {
        GroupsAndGridsTest.Card c = new GroupsAndGridsTest.Card(3, "Chess Club Graz");
        c.foundedYear = 1898;
        c.partOf = new GroupsAndGridsTest.Card(1, "Austrian Chess Federation");
        return c;
    }

    private final EntityRenderer cardName = named("cardName", "CARD", field("name", 90));

    private EntityRenderer renderer() {
        Field note = field("note", 7);
        note.setVisibilityRule(rule(70, "note", null)); // no note: hidden, so in no list
        return named("card", "CARD",
                box("header", null, field("name", 1),
                        RendererKindsTest.group("since", literal(" (since ", 2), field("foundedYear", 3), literal(")", 4))),
                group("org", null, DisplayTone.PRIMARY, "Organisation", ref("partOf", "partOf", "cardName")),
                badge("club", "club", DisplayTone.SUCCESS),
                note);
    }

    private RenderResult render(boolean trace) {
        Map<String, EntityRenderer> map = new LinkedHashMap<>();
        map.put("cardName", cardName);
        return new RenderService().withRenderers(map::get).withTrace(trace)
                .render(renderer(), card(), RenderContext.PAGE, GB);
    }

    @Test
    void everyPartNamesThePiecesThatGaveIt() {
        RenderResult traced = render(true);
        List<?> children = (List<?>) traced.filled().toJson().get("children");
        Map<?, ?> header = (Map<?, ?>) children.get(0);
        assertEquals(List.of("header"), header.get("pieces"));
        assertEquals(Map.of("kind", "run", "spans", List.of(
                        Map.of("text", "Chess Club Graz", "pieces", List.of("header", "name")),
                        Map.of("text", " (since ", "pieces", List.of("header", "since", "lit2")),
                        Map.of("text", "1898", "pieces", List.of("header", "since", "foundedYear")),
                        Map.of("text", ")", "pieces", List.of("header", "since", "lit4")))),
                ((List<?>) header.get("children")).get(0), "one span per piece, through the optional group (a run node itself names none)");

        Map<?, ?> org = (Map<?, ?>) children.get(1);
        assertEquals(List.of("org"), org.get("pieces"));
        Map<?, ?> title = (Map<?, ?>) ((List<?>) org.get("children")).get(0);
        assertEquals(List.of("org", "org_title"), title.get("pieces"), "a slot names itself");
        Map<?, ?> content = (Map<?, ?>) ((List<?>) org.get("children")).get(1);
        assertEquals(List.of("org", "org_content"), content.get("pieces"));
        Map<?, ?> partOf = (Map<?, ?>) ((List<?>) content.get("children")).get(0);
        assertEquals(List.of(Map.of("text", "Austrian Chess Federation", "pieces", List.of("org", "org_content", "partOf"))),
                partOf.get("spans"), "a Ref's words are named by the Ref, not by the target's pieces");

        Map<?, ?> badge = (Map<?, ?>) children.get(2);
        assertEquals(List.of("Badge", "club", List.of("club")), List.of(badge.get("kind"), badge.get("code"), badge.get("pieces")));
        assertEquals(3, children.size(), "the hidden note draws nothing and is in no list");
        assertFalse(traced.filled().toJson().toString().contains("note"));
    }

    @Test
    void withoutTheTraceTheTreeIsUnchangedAndThePlainStringIsTheSame() {
        RenderResult plain = render(false);
        RenderResult traced = render(true);
        assertEquals(plain.plain(), traced.plain());
        assertEquals("Chess Club Graz (since 1898) · Austrian Chess Federation · club", plain.plain());
        assertFalse(plain.filled().toJson().toString().contains("pieces"));
        assertEquals("Chess Club Graz (since 1898)",
                ((List<?>) ((Map<?, ?>) ((List<?>) plain.filled().toJson().get("children")).get(0)).get("children")).get(0),
                "a body run without the trace stays a JSON string");
        assertTrue(new RenderService().withTrace(true).isTrace());
        assertFalse(new RenderService().withTrace(true).withRenderers(c -> null).withTrace(false).isTrace());
    }
}
