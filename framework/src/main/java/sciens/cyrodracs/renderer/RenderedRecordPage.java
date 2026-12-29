package sciens.cyrodracs.renderer;

import java.util.List;

/**
 * One page of the records of a renderer's entity type, each drawn by the
 * renderer (phase 1b-7; GraphQL type {@code RenderedRecordPage}): for a
 * record picker (the playground, the editor's preview).
 *
 * @param items      the records of the page, by id
 * @param totalCount all records of the entity type
 * @param page       the page (from 0)
 * @param pageSize   the page size used
 */
public record RenderedRecordPage(List<RenderedRecord> items, Integer totalCount, Integer page, Integer pageSize) {
}
