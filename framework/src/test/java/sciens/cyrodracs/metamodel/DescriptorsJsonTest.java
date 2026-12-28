package sciens.cyrodracs.metamodel;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The committed descriptor JSON equals the registry (metamodel.md MM7, S0-5;
 * check, don't sync). The docs tools read the file without a Maven run, so a
 * kind change must come with the file written anew: {@code tools/write-descriptors.sh}
 * (this test with {@code -Dmetamodel.write=true}).
 */
class DescriptorsJsonTest {

    static final String REGENERATE = "regenerate it: cyrodracs/tools/write-descriptors.sh"
            + " (./mvnw -q test -pl framework -Dtest=DescriptorsJsonTest -Dmetamodel.write=true"
            + " -Dsurefire.failIfNoSpecifiedTests=false), then commit it";

    @Test
    void theCommittedFileEqualsTheRegistry() throws Exception {
        String json = DescriptorsJson.of(MetamodelConfiguration.frameworkRegistry());
        Path file = Path.of(DescriptorsJson.COMMITTED_FILE);
        if (Boolean.getBoolean("metamodel.write")) {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(file, json, StandardCharsets.UTF_8);
            System.out.println("Wrote " + file.toAbsolutePath());
            return;
        }
        assertTrue(Files.exists(file), DescriptorsJson.COMMITTED_FILE + " is missing; " + REGENERATE);
        assertEquals(json, Files.readString(file, StandardCharsets.UTF_8),
                DescriptorsJson.COMMITTED_FILE + " differs from the registry; " + REGENERATE);
    }

    @Test
    void theOutputIsStable() {
        assertEquals(DescriptorsJson.of(MetamodelConfiguration.frameworkRegistry()),
                DescriptorsJson.of(MetamodelConfiguration.frameworkRegistry()));
    }
}
