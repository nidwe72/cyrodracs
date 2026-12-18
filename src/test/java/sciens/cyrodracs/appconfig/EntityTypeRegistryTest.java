package sciens.cyrodracs.appconfig;

import jakarta.persistence.Table;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The entity-type registry finds exactly the types of the enum
 * DataFormEntityType (separation phase S2a1; golden test until the enum is
 * deleted in S2c).
 */
@SpringBootTest
class EntityTypeRegistryTest {

    @Autowired EntityTypeRegistry registry;

    @Test
    void registryNamesEqualTheEnumNames() {
        List<String> enumNames = Arrays.stream(DataFormEntityType.values()).map(Enum::name).sorted().toList();
        assertEquals(45, enumNames.size());
        assertEquals(enumNames, registry.names());
    }

    @Test
    void namesAreSortedAlphabetically() {
        List<String> names = registry.names();
        assertEquals(names.stream().sorted().toList(), names);
    }

    @Test
    void everyEnumConstantMapsToTheSameClass() throws ClassNotFoundException {
        for (DataFormEntityType type : DataFormEntityType.values()) {
            Class<?> expected = Class.forName(type.getFqcn());
            assertEquals(expected, registry.classOf(type.name()), type.name());
            assertEquals(type.name(), registry.nameOf(expected), type.name());
            assertTrue(registry.contains(type.name()), type.name());
        }
    }

    @Test
    void derivedNameEqualsTheTableName() {
        for (String name : registry.names()) {
            Table table = registry.classOf(name).getAnnotation(Table.class);
            assertNotNull(table, name + " has no @Table");
            assertEquals(table.name(), name, registry.classOf(name).getName());
        }
    }

    @Test
    void frameworkEntitiesAreNotEntityTypes() {
        assertFalse(registry.contains("APP_CONFIG_OBJECT"));
        assertFalse(registry.contains("USER"));
        assertFalse(registry.contains(null));
        assertThrows(IllegalArgumentException.class, () -> registry.classOf("NO_SUCH_TYPE"));
        assertThrows(IllegalArgumentException.class,
                () -> registry.nameOf(sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity.class));
    }

    @Test
    void nameRuleSplitsAtCaseAndDigitBoundaries() {
        assertEquals("CAMERA_LENS_MOUNT_2_CAMERA_PRODUCER", EntityTypeRegistry.nameFor("CameraLensMount2CameraProducer"));
        assertEquals("CAMERA", EntityTypeRegistry.nameFor("Camera"));
        assertEquals("SOURCE_KEY_HISTORY", EntityTypeRegistry.nameFor("SourceKeyHistory"));
        assertEquals("A_2_B", EntityTypeRegistry.nameFor("A2B"));
    }
}
