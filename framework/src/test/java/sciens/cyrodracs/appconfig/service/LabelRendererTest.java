package sciens.cyrodracs.appconfig.service;

import com.samskivert.mustache.MustacheException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The shared label renderer (`viewIntegration.md` V6): no HTML escaping, the
 * template runs on the record (getters, methods, real yes/no), one compiled
 * template per text, an empty value as empty text (BF1b). The places that use it are
 * tested in the demo ({@code LabelRenderingTest}).
 */
class LabelRendererTest {

    public static class Company {
        private final String name;
        private final Company parent;
        private final Boolean listed;
        public Company(String name, Company parent, Boolean listed) {
            this.name = name;
            this.parent = parent;
            this.listed = listed;
        }
        public String getName() { return name; }
        public Company getParent() { return parent; }
        public Boolean getListed() { return listed; }
        public String shortName() { return name.substring(0, 6); }
    }

    private final LabelRenderer renderer = new LabelRenderer();

    @Test
    void noHtmlEscaping() {
        assertEquals("Bausch & Lomb · objectif d'artiste <1>",
                renderer.render("{{name}} · objectif d'artiste <1>", new Company("Bausch & Lomb", null, false)));
        assertEquals("Bausch & Lomb", renderer.render("{{name}}", new Company("Bausch & Lomb", null, false)));
    }

    @Test
    void runsOnTheRecord() {
        Company parent = new Company("Zeiss Group", null, true);
        Company zeiss = new Company("Zeiss Jena", parent, false);
        assertEquals("Zeiss Jena (Zeiss Group ★)",
                renderer.render("{{name}}{{#listed}} ★{{/listed}} ({{parent.name}}{{#parent.listed}} ★{{/parent.listed}})", zeiss));
        assertEquals("Zeiss ", renderer.render("{{shortName}}", zeiss), "a method that is no getter");
    }

    @Test
    void oneCompiledTemplatePerText() {
        assertSame(renderer.compile("{{name}}"), renderer.compile("{{name}}"));
        assertNull(renderer.compile((sciens.cyrodracs.appconfig.EntityRenderer) null));
    }

    @Test
    void anEmptyValueIsEmptyTextAndEmptyInASection() {
        Company alone = new Company("Alone", null, null);
        assertEquals("Alone ()", renderer.render("{{name}} ({{parent.name}})", alone), "behind an empty reference");
        assertEquals("Alone: ", renderer.render("{{name}}: {{listed}}", alone), "an empty value");
        assertEquals("Alone (no parent)",
                renderer.render("{{name}}{{#parent}} ({{name}}){{/parent}}{{^parent}} (no parent){{/parent}}", alone));
    }

    @Test
    void aNameTheRecordDoesNotHaveStillThrows() {
        Company alone = new Company("Alone", null, null);
        assertThrows(MustacheException.class, () -> renderer.render("{{nmae}}", alone));
    }
}
