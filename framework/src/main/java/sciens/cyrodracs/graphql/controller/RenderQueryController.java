package sciens.cyrodracs.graphql.controller;

import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;
import sciens.cyrodracs.renderer.RenderContext;
import sciens.cyrodracs.renderer.RenderQueryService;
import sciens.cyrodracs.renderer.RenderedRecord;
import sciens.cyrodracs.renderer.RenderedRecordPage;

/**
 * The render query (renderables.md RN8; phase 1b-7): {@code render} draws
 * one record with a stored renderer, {@code renderList} a page of the
 * records of its entity type ({@link RenderQueryService}).
 */
@Controller
public class RenderQueryController {

    private final RenderQueryService service;

    public RenderQueryController(RenderQueryService service) {
        this.service = service;
    }

    @QueryMapping
    public RenderedRecord render(@Argument String renderer, @Argument Integer recordId,
                                 @Argument RenderContext context, @Argument Boolean trace) {
        return service.render(renderer, recordId, context, Boolean.TRUE.equals(trace));
    }

    @QueryMapping
    public RenderedRecordPage renderList(@Argument String renderer, @Argument RenderContext context,
                                         @Argument Integer page, @Argument Integer size) {
        return service.renderList(renderer, context, page, size);
    }
}
