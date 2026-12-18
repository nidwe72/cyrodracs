package sciens.cyrodracs.appconfig.service;

import org.springframework.stereotype.Component;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.expression.ExpressionContext;

/**
 * The context of a GRID's visibility rule: the rule's context plus the
 * table's stored row count
 * ({@link sciens.cyrodracs.expression.InjectionContext#getGridRowCount()}),
 * counted here because expressions run without the database (BG1). One
 * place for the form's evaluation and for the check before a save, so the
 * screen and the save agree whether a table is shown (`gridElement.md`
 * G9.8.2). The count is of stored rows: 0 for an unsaved record.
 */
@Component
public class GridRowCounter {

    private final GridSurfaceResolver gridSurfaces;
    private final FilterExecutor filterExecutor;

    public GridRowCounter(GridSurfaceResolver gridSurfaces, FilterExecutor filterExecutor) {
        this.gridSurfaces = gridSurfaces;
        this.filterExecutor = filterExecutor;
    }

    /**
     * {@code ctx} with the row count of {@code el} for the record
     * {@code entityId}; {@code ctx} itself for an element that is not a
     * GRID, and for a table that cannot be read (the rule then gets no
     * count, null).
     */
    public ExpressionContext visibilityContext(ExpressionContext ctx, String dataFormCode,
                                               DataFormElement el, Long entityId) {
        if (el.getType() != DataFormElementType.GRID) return ctx;
        long rows;
        try {
            GridSurfaceResolver.GridSurface surface = gridSurfaces.resolveRows(dataFormCode, el.getCode(), entityId);
            rows = surface.noRows() ? 0
                    : filterExecutor.countMatching(surface.provider(), surface.entityClass(), ctx);
        } catch (RuntimeException e) {
            return ctx;
        }
        ExpressionContext gridCtx = new ExpressionContext();
        ctx.getAll().forEach(gridCtx::put);
        gridCtx.put(ExpressionContext.GRID_ROW_COUNT, rows);
        return gridCtx;
    }
}
