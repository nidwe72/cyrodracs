package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.Test;
import sciens.cyrodracs.appconfig.service.AppConfigTreeBuilder.BuildResult;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * BUG-swap (decided A, phase 3-7; renderables.md RN15.16 "3-7 built"): two
 * configuration changes swap their trees in {@code afterCommit}, with no
 * order between the two threads. The store must never put an older tree live
 * over a newer one: it swaps a build in only when its build number is higher
 * than the live tree's.
 */
class AppConfigStoreSwapOrderTest {

    private static AppConfig config(String code) {
        AppConfig c = new AppConfig();
        c.setCode(code);
        return c;
    }

    private static AppConfigStore store() {
        return new AppConfigStore(null, null, null);
    }

    @Test
    void theOlderSwapArrivingLastLeavesTheNewerTreeLive() {
        AppConfigStore store = store();
        // two builds: the first change's tree, then the second change's (built later)
        BuildResult older = new BuildResult(config("older"), List.of()).withChecks(List.of());
        BuildResult newer = new BuildResult(config("newer"), List.of()).withChecks(List.of());
        assertTrue(older.sequence() < newer.sequence());
        // the afterCommit of the second change runs first, the first change's last
        assertTrue(store.swap(newer));
        String version = store.getVersion();
        assertFalse(store.swap(older), "an older build is not swapped in");
        assertEquals("newer", store.getAppConfig().getCode());
        assertEquals(version, store.getVersion(), "the dropped swap leaves the version as it is");
    }

    @Test
    void swapsInTheRightOrderBothGoLive() {
        AppConfigStore store = store();
        BuildResult first = new BuildResult(config("first"), List.of());
        BuildResult second = new BuildResult(config("second"), List.of());
        assertTrue(store.swap(first));
        String v1 = store.getVersion();
        assertTrue(store.swap(second));
        assertEquals("second", store.getAppConfig().getCode());
        assertNotEquals(v1, store.getVersion());
    }

    @Test
    void theCheckedResultKeepsItsBuildNumber() {
        BuildResult built = new BuildResult(config("x"), List.of());
        assertEquals(built.sequence(), built.withChecks(List.of()).sequence());
        assertTrue(BuildResult.nextSequence() > built.sequence());
    }
}
