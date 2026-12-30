package sciens.cyrodracs.appconfig.persistence;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * A moved row's parent id follows at once (phase 3-11): the build that checks
 * a move reads {@link AppConfigObjectEntity#getParentObjectId()}, which
 * before kept the id loaded from the database until the row was read again.
 */
class AppConfigObjectEntityTest {

    private static AppConfigObjectEntity row(long id) {
        AppConfigObjectEntity e = new AppConfigObjectEntity();
        ReflectionTestUtils.setField(e, "id", id);
        return e;
    }

    @Test
    void theParentIdFollowsANewParent() {
        AppConfigObjectEntity oldParent = row(1);
        AppConfigObjectEntity newParent = row(2);
        AppConfigObjectEntity moved = row(3);
        moved.setParentObject(oldParent);
        ReflectionTestUtils.setField(moved, "parentObjectId", 1L); // as loaded from the database
        moved.setParentObject(newParent);
        assertEquals(2L, moved.getParentObjectId());
        moved.setParentObject(null);
        assertNull(moved.getParentObjectId());
    }
}
