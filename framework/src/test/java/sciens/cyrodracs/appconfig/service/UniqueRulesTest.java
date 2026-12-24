package sciens.cyrodracs.appconfig.service;

import jakarta.persistence.Column;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.service.UniqueRules.MappedColumn;
import sciens.cyrodracs.appconfig.service.UniqueRules.Rule;
import sciens.cyrodracs.appconfig.service.UniqueRules.Unmapped;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The unique rules the save check reads (`gridElement.md` G9.8.6, FB4):
 * unique constraints, unique indexes and unique columns, mapped by the
 * physical column names of the metamodel (here a fixed map, as Hibernate
 * gives it). The mapping through Hibernate itself is tested in the demo
 * ({@code UniqueConstraintSaveTest}).
 */
class UniqueRulesTest {

    static class Base {
        @Column(unique = true)
        String code;
    }

    @Table(name = "THING",
            uniqueConstraints = @UniqueConstraint(name = "uk_thing_owner_name", columnNames = {"owner_id", "NAME"}),
            indexes = {
                    @Index(name = "idx_thing_name", columnList = "name"),
                    @Index(name = "uk_thing_owner_year", columnList = "owner_id, year DESC", unique = true),
                    @Index(name = "uk_thing_logical", columnList = "ownerId,sourceKey", unique = true),
                    @Index(name = "uk_thing_missing", columnList = "name,nowhere", unique = true)})
    static class Thing extends Base {
        @JoinColumn(unique = false)
        Object owner;
        String name;
        Integer year;
        String sourceKey;
    }

    /** As the metamodel maps Thing with Spring's default physical names. */
    static final Map<String, MappedColumn> COLUMNS = Map.of(
            "owner_id", new MappedColumn("owner", true),
            "name", new MappedColumn("name", false),
            "year", new MappedColumn("year", false),
            "source_key", new MappedColumn("sourceKey", false),
            "code", new MappedColumn("code", false));

    @Test
    void everyKindOfRuleIsReadAndMappedByItsColumns() {
        UniqueRules.Rules rules = UniqueRules.rulesOf(Thing.class, COLUMNS);
        assertEquals(List.of(
                new Rule("uk_thing_owner_name", List.of("owner", "name"), List.of(true, false)),
                new Rule("uk_thing_owner_year", List.of("owner", "year"), List.of(true, false)),
                new Rule("uk_thing_logical", List.of("owner", "sourceKey"), List.of(true, false)),
                new Rule("unique code", List.of("code"), List.of(false))), rules.rules());
        // a rule that names a column no attribute maps is listed, never silently dropped
        assertEquals(List.of(new Unmapped("uk_thing_missing", "nowhere")), rules.unmapped());
    }

    @Test
    void aClassWithoutRulesHasNone() {
        assertEquals(UniqueRules.Rules.NONE, UniqueRules.rulesOf(String.class, Map.of()));
    }

    @Test
    void indexColumnsDropTheSortOrder() {
        assertEquals(List.of("a_id", "b"), UniqueRules.indexColumns(" a_id ASC ,b DESC"));
        assertEquals("filter_system_id", UniqueRules.normalise("\"FILTER_SYSTEM_ID\""));
    }
}
