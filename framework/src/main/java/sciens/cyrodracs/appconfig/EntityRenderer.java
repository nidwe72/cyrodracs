package sciens.cyrodracs.appconfig;

import sciens.cyrodracs.graphql.GraphQLInternal;
import sciens.cyrodracs.metamodel.ConfigChild;
import sciens.cyrodracs.metamodel.ConfigChildren;
import sciens.cyrodracs.metamodel.ConfigKind;
import sciens.cyrodracs.metamodel.ConfigProperty;
import sciens.cyrodracs.renderer.HBoxLayout;
import sciens.cyrodracs.renderer.ILayout;
import sciens.cyrodracs.renderer.IPiece;
import sciens.cyrodracs.renderer.IRenderer;

import java.util.ArrayList;
import java.util.List;

/**
 * A named text representation of an entity (template, search and sort fields).
 * The pilot kind of the metamodel (metamodel.md MM9): annotated with its
 * existing type codes, so no data moves. Its type row keeps its legacy place
 * (under {@code AppConfig}, field {@code entityRenderers}, a collection;
 * MM2, parley P68 A) until AppConfig is annotated.
 *
 * <p>The root {@link IRenderer} of renderables.md (RN1): its ordered relation
 * {@code children} allows every registered {@link IPiece} kind (RN5); its
 * rows carry a position (MM4, since phase 1a-0). Not part of the GraphQL type
 * yet (trees travel as JSON, MM8); the type only tells whether there is a tree
 * ({@link #isHasTree()}, phase 1a-8).
 */
@ConfigKind(value = "EntityRenderer", legacyParent = "AppConfig", fieldName = "entityRenderers", collection = true)
public class EntityRenderer implements Coded, IRenderer {

    private Long id;
    private String code;
    @ConfigProperty(typeCode = "EntityRendererEntityType", valueSet = "entityType")
    private String entityType;
    private Long entityTypeNodeId;
    @ConfigProperty(typeCode = "EntityRendererTemplate")
    private String template;
    private Long templateNodeId;
    @ConfigProperty(typeCode = "EntityRendererSearchField")
    private List<String> searchFields = new ArrayList<>();
    @ConfigChildren(typeCode = "EntityRendererSortField", propertyPrefix = "EntityRendererSortField")
    private List<SortField> sortFields = new ArrayList<>();
    @GraphQLInternal
    @ConfigChild(allowed = ILayout.class)
    private ILayout layout;
    @GraphQLInternal
    @ConfigChildren(allowed = IPiece.class, ordered = true)
    private List<IPiece> children = new ArrayList<>();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    @Override
    public String getCode() { return code; }
    @Override
    public void setCode(String code) { this.code = code; }

    public String getEntityType() { return entityType; }
    public void setEntityType(String entityType) { this.entityType = entityType; }

    public Long getEntityTypeNodeId() { return entityTypeNodeId; }
    public void setEntityTypeNodeId(Long entityTypeNodeId) { this.entityTypeNodeId = entityTypeNodeId; }

    public String getTemplate() { return template; }
    public void setTemplate(String template) { this.template = template; }

    public Long getTemplateNodeId() { return templateNodeId; }
    public void setTemplateNodeId(Long templateNodeId) { this.templateNodeId = templateNodeId; }

    public List<String> getSearchFields() { return searchFields; }
    public void setSearchFields(List<String> searchFields) { this.searchFields = searchFields; }

    public List<SortField> getSortFields() { return sortFields; }
    public void setSortFields(List<SortField> sortFields) { this.sortFields = sortFields; }

    /**
     * The root's layout node (renderables.md RN1, RN4, RN14.2; phase 1b-2);
     * null: the default HBoxLayout with default settings (no row stored). Left
     * out of the descriptors while no layout kind is registered.
     */
    public ILayout getLayout() { return layout; }
    public void setLayout(ILayout layout) { this.layout = layout; }

    /** The layout to use: the stored one, else the default HBoxLayout. */
    public ILayout layoutOrDefault() { return layout != null ? layout : new HBoxLayout(); }

    /** The pieces of the tree, in sibling order (renderables.md RN5). */
    public List<IPiece> getChildren() { return children; }
    public void setChildren(List<IPiece> children) { this.children = children; }

    /**
     * True when the renderer has a tree (converted, renderables.md RN11): the
     * GraphQL field {@code hasTree} (phase 1a-8, parley P60 A, P113 A). The
     * config editor then shows the template read-only, and the server refuses
     * a change of it (P121 B, {@code AppConfigMutationService}).
     */
    public boolean isHasTree() { return children != null && !children.isEmpty(); }

    /**
     * The renderer as one JSON tree in the shape of the descriptors (GraphQL
     * {@code entityRenderers.tree}, {@link sciens.cyrodracs.metamodel.ConfigTreeJson},
     * {@code "v": 1}; phase 1b-6): the tree editor shows and edits its pieces
     * by their node ids (renderables.md RN7.3). Null for a renderer without a
     * tree.
     */
    public java.util.Map<String, Object> getTree() {
        if (!isHasTree() && layout == null) return null;
        return sciens.cyrodracs.metamodel.ConfigTreeJson.of(Kinds.REGISTRY, this);
    }

    /** The registry of the renderer kinds, read once (framework kinds). */
    private static final class Kinds {
        static final sciens.cyrodracs.metamodel.MetamodelRegistry REGISTRY =
                sciens.cyrodracs.metamodel.MetamodelConfiguration.frameworkRegistry();
    }
}
