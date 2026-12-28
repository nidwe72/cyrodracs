package sciens.cyrodracs.renderer;

/**
 * Where a box layout places its children across its direction (renderables.md
 * RN4; phase 1b-2), and the hint that overrides it for one child: in an
 * {@link HBoxLayout} {@code start} is the top and {@code end} the bottom (RN4's
 * top / center / bottom / baseline), in a {@link VBoxLayout} start and end
 * follow the reading direction (start / center / end / stretch). One word set
 * for both, so a hint keeps its meaning when the parent changes from HBox to
 * VBox; {@code baseline} only means something in an HBoxLayout (the checker
 * warns elsewhere).
 */
public enum Alignment {
    start, center, end, stretch, baseline
}
