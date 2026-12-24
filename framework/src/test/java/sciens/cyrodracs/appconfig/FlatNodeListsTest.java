package sciens.cyrodracs.appconfig;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The flat lists of the view tree and of a provider's filter (library gap
 * B3, `appConfig.md` AC1): every node at every depth, a node before its
 * children, siblings in their order.
 */
class FlatNodeListsTest {

    private static ViewNode view(long id, String code, ViewNode... children) {
        ViewNode v = new ViewNode();
        v.setId(id);
        v.setCode(code);
        for (ViewNode c : children) {
            c.setParentId(id);
            v.getChildren().add(c);
        }
        return v;
    }

    private static FilterNode filter(long id, String code, FilterNode... children) {
        FilterNode f = new FilterNode();
        f.setId(id);
        f.setCode(code);
        for (FilterNode c : children) {
            c.setParentId(id);
            f.getChildren().add(c);
        }
        return f;
    }

    @Test
    void viewNodesListEveryLevelInTreeOrder() {
        AppConfig config = new AppConfig();
        ViewNode deep = view(7, "l7");
        for (int level = 6; level >= 1; level--) deep = view(level, "l" + level, deep);
        config.getViewTree().put("l1", deep);
        config.getViewTree().put("top", view(20, "top", view(21, "a"), view(22, "b")));
        List<ViewNode> flat = config.getViewNodes();
        assertEquals(List.of("l1", "l2", "l3", "l4", "l5", "l6", "l7", "top", "a", "b"),
                flat.stream().map(ViewNode::getCode).toList());
        assertNull(flat.get(0).getParentId());
        assertEquals(6L, flat.get(6).getParentId());
        assertEquals(20L, flat.get(9).getParentId());
    }

    @Test
    void filterNodesListEveryLevel() {
        EntityProvider provider = new EntityProvider();
        assertEquals(List.of(), provider.getFilterNodes(), "no filter");
        FilterNode deep = filter(7, "condition");
        for (int level = 6; level >= 1; level--) deep = filter(level, "g" + level, deep);
        provider.setFilter(deep);
        assertEquals(List.of("g1", "g2", "g3", "g4", "g5", "g6", "condition"),
                provider.getFilterNodes().stream().map(FilterNode::getCode).toList());
    }
}
