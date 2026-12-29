package sciens.cyrodracs.renderer;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.DisplayTone;
import sciens.cyrodracs.appconfig.EntityRenderer;
import sciens.cyrodracs.form.Input;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A form's display piece rendered alone (renderables.md RN10, RN15.4; phase
 * 3-6, {@link RenderService#renderFormPiece}): context page, coded as the
 * piece, its own rule left to the form; an Input inside a renderer draws
 * nothing.
 */
class FormPieceRenderTest {

    private static final Locale GB = Locale.forLanguageTag("en-GB");
    private final RenderService service = new RenderService();

    private static RenderServiceTest.Rec rec(String name) {
        RenderServiceTest.Rec r = new RenderServiceTest.Rec();
        r.name = name;
        return r;
    }

    @Test
    void aPieceIsRenderedAloneInContextPage() {
        Badge badge = DisplayLeavesTest.badge("kind", null, DisplayTone.PRIMARY);
        badge.setPath("name");
        RenderResult result = service.renderFormPiece(badge, "EVENT", rec("Jazz"), GB, RenderCollector.RecordLoader.IN_MEMORY);
        assertEquals(RenderContext.PAGE, result.context());
        assertEquals("Jazz", result.plain());
        assertEquals("kind", result.filled().getCode());
        @SuppressWarnings("unchecked")
        Map<String, Object> piece = (Map<String, Object>) ((List<Object>) result.filled().toJson().get("children")).get(0);
        assertEquals("Badge", piece.get("kind"));
        assertEquals("PRIMARY", piece.get("tone"));
    }

    @Test
    void theFormDecidesThePiecesOwnRule() {
        Badge badge = DisplayLeavesTest.badge("kind", null, null);
        badge.setPath("name");
        badge.setVisibilityRule(VisibilityRuleTest.rule(1, "year", null)); // year is not set: would hide it
        RenderResult result = service.renderFormPiece(badge, "EVENT", rec("Jazz"), GB, RenderCollector.RecordLoader.IN_MEMORY);
        assertEquals("Jazz", result.plain(), "the form evaluated the rule already; the piece is drawn");
    }

    @Test
    void anInputInARendererDrawsNothing() {
        EntityRenderer r = new EntityRenderer();
        r.setCode("r");
        Field f = new Field();
        f.setCode("n");
        f.setPath("name");
        Input input = new Input();
        input.setCode("stray");
        r.getChildren().add(f);
        r.getChildren().add(input);
        assertEquals("Jazz", service.render(r, rec("Jazz"), RenderContext.PAGE, GB).plain());
    }
}
