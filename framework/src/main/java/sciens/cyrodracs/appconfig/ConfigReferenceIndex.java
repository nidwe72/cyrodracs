package sciens.cyrodracs.appconfig;

import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.metamodel.ConfigProperty;
import sciens.cyrodracs.metamodel.MetamodelRegistry;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Who points at a code (formDesigner.md DS6.3, DS4.4, DS4.8; phase D1a): a
 * small index built in memory from the configuration rows with every
 * configuration build, so the live one is renewed at every swap
 * ({@link AppConfigStore#getReferences()}).
 *
 * <p>A use is a row whose value names another configuration object:
 * <ul>
 *   <li>a property whose descriptor says what it names
 *       ({@link ConfigProperty#refersTo()}): a form ({@code GridDataFormRef},
 *       a table's row form), a provider, a renderer (a select's, a column's,
 *       a Ref's or Each's) or an expression (a visibility, validity or
 *       editability rule, a Java piece). A new property that names a form
 *       (3-10's FormRef, 3-11's wizard) is a form use without a change here;</li>
 *   <li>the rows of the older kinds the metamodel does not describe yet
 *       ({@link #LEGACY_REFS}: a menu entry's form and provider, a filter's
 *       expressions);</li>
 *   <li>a reload entry (every kind's {@code …ReloadOnChangeOf}, read from the
 *       descriptions since phase D2a, D2-23): the code of a piece of the same
 *       form, removed together with a delete of that piece or of a container
 *       holding it ({@link ConfigUse#cleanedUp()}).</li>
 * </ul>
 * Translation keys join with T1; Java and tests are not visible here.
 */
public final class ConfigReferenceIndex {

    /** What a use points at. */
    public static final String FORM = "FORM";
    public static final String PROVIDER = "PROVIDER";
    public static final String RENDERER = "RENDERER";
    public static final String EXPRESSION = "EXPRESSION";
    /** A reload entry naming a piece of the same form. */
    public static final String RELOAD = "RELOAD";

    /** The empty index (no configuration loaded). */
    public static final ConfigReferenceIndex EMPTY = new ConfigReferenceIndex(List.of());

    /** Reference rows of kinds the metamodel does not describe (yet): type code to what it names. */
    static final Map<String, String> LEGACY_REFS = Map.of(
            "ViewNodeDataFormRef", FORM,
            "ViewNodeAddFormRef", FORM,
            "ViewNodeProviderRef", PROVIDER,
            "FilterExpressionRef", EXPRESSION,
            "FilterInjectableRef", EXPRESSION);

    /** The reload entries without descriptions (no registry): those of Inputs and Tables. */
    static final Set<String> RELOAD_TYPES = Set.of("ReloadOnChangeOf", "TableReloadOnChangeOf");

    /** The reload entry types: every kind's {@code …ReloadOnChangeOf} (phase D2a, D2-23). */
    public static Set<String> reloadTypes(MetamodelRegistry metamodel) {
        return metamodel == null ? RELOAD_TYPES : metamodel.reloadTypes();
    }

    /**
     * The reload row type of kind {@code kindCode} (formDesigner.md DS4.3;
     * phase D3a, item a0): its property {@code reloadOnChangeOf}, e.g. Group
     * → {@code GroupReloadOnChangeOf}, an Input ({@code DataFormElement}) →
     * {@code ReloadOnChangeOf}; null for a kind without one (an Alert, a Text).
     */
    public static String reloadTypeOf(MetamodelRegistry metamodel, String kindCode) {
        if (metamodel == null || kindCode == null) return null;
        return metamodel.kind(kindCode).flatMap(k -> k.property("reloadOnChangeOf"))
                .map(p -> p.typeCode()).orElse(null);
    }

    /** The configuration objects a use belongs to (its owner). */
    static final Set<String> OWNER_TYPES = Set.of("DataForm", "EntityRenderer", "EntityProvider", "ViewNode", "Expression");

    /** Rows that hold a reference for people: besides the pieces, a table column and a filter node. */
    static final Set<String> HOLDER_TYPES = Set.of("GridTableColumn", "TableColumn", "FilterNode");

    private final List<ConfigUse> uses;
    private final Map<String, List<ConfigUse>> byCode = new HashMap<>();
    /** Per form id and piece code: the codes of the pieces below that piece (phase D2a). */
    private final Map<Long, Map<String, List<String>>> inside;

    private ConfigReferenceIndex(List<ConfigUse> uses) {
        this(uses, Map.of());
    }

    private ConfigReferenceIndex(List<ConfigUse> uses, Map<Long, Map<String, List<String>>> inside) {
        this.inside = inside;
        this.uses = List.copyOf(uses);
        for (ConfigUse u : this.uses) byCode.computeIfAbsent(u.code(), k -> new ArrayList<>()).add(u);
    }

    /**
     * The index of the rows {@code all}; {@code typeOf} gives a row's type
     * code (null: none), {@code isPiece} tells the pieces (Inputs, Tables,
     * renderer pieces), {@code metamodel} the descriptors.
     */
    public static ConfigReferenceIndex build(Collection<AppConfigObjectEntity> all,
                                             Function<AppConfigObjectEntity, String> typeOf,
                                             Function<String, Boolean> isPiece,
                                             MetamodelRegistry metamodel) {
        Map<Long, AppConfigObjectEntity> byId = new HashMap<>();
        for (AppConfigObjectEntity r : all) byId.put(r.getId(), r);
        Set<String> reloadTypes = reloadTypes(metamodel);
        // the pieces below each piece of a form (configUses of a container, phase D2a)
        Map<Long, Map<String, List<String>>> inside = new HashMap<>();
        for (AppConfigObjectEntity row : all) {
            String type = typeOf.apply(row);
            if (type == null || row.getCode() == null || !Boolean.TRUE.equals(isPiece.apply(type))) continue;
            AppConfigObjectEntity form = null;
            List<AppConfigObjectEntity> above = new ArrayList<>();
            for (AppConfigObjectEntity r = byId.get(row.getParentObjectId()); r != null; r = byId.get(r.getParentObjectId())) {
                String t = typeOf.apply(r);
                if ("DataForm".equals(t)) { form = r; break; }
                if (t != null && r.getCode() != null && Boolean.TRUE.equals(isPiece.apply(t))) above.add(r);
            }
            if (form == null) continue;
            for (AppConfigObjectEntity a : above) {
                inside.computeIfAbsent(form.getId(), k -> new HashMap<>())
                        .computeIfAbsent(a.getCode(), k -> new ArrayList<>()).add(row.getCode());
            }
        }
        List<ConfigUse> uses = new ArrayList<>();
        for (AppConfigObjectEntity row : all) {
            String type = typeOf.apply(row);
            if (type == null || row.getParentObjectId() == null) continue;
            AppConfigObjectEntity parent = byId.get(row.getParentObjectId());
            if (parent == null) continue;
            String what = reloadTypes.contains(type) ? RELOAD : refersTo(metamodel, typeOf.apply(parent), type);
            if (what == null) continue;
            String code = row.getEnumValue() != null && !row.getEnumValue().isBlank() ? row.getEnumValue() : row.getCode();
            if (code == null || code.isBlank()) continue;
            AppConfigObjectEntity owner = null;
            AppConfigObjectEntity holder = null;
            for (AppConfigObjectEntity r = parent; r != null; r = byId.get(r.getParentObjectId())) {
                String t = typeOf.apply(r);
                if (holder == null && t != null && (HOLDER_TYPES.contains(t) || Boolean.TRUE.equals(isPiece.apply(t)))) holder = r;
                if (t != null && OWNER_TYPES.contains(t)) { owner = r; break; }
                if (r.getParentObjectId() == null) break;
            }
            if (holder == null) holder = owner != null ? owner : parent;
            uses.add(new ConfigUse(code, what, row.getId(), type,
                    holder.getId(), holder.getCode(), typeOf.apply(holder),
                    owner == null ? null : owner.getId(), owner == null ? null : owner.getCode(),
                    owner == null ? null : typeOf.apply(owner), RELOAD.equals(what)));
        }
        return new ConfigReferenceIndex(uses, inside);
    }

    private static String refersTo(MetamodelRegistry metamodel, String parentType, String type) {
        String legacy = LEGACY_REFS.get(type);
        if (legacy != null) return legacy;
        if (metamodel == null || parentType == null) return null;
        return metamodel.property(parentType, type).map(p -> p.refersTo()).map(ConfigReferenceIndex::word).orElse(null);
    }

    private static String word(String refersTo) {
        return switch (refersTo) {
            case ConfigProperty.FORM -> FORM;
            case ConfigProperty.PROVIDER -> PROVIDER;
            case ConfigProperty.RENDERER -> RENDERER;
            case ConfigProperty.EXPRESSION -> EXPRESSION;
            default -> null;
        };
    }

    /**
     * The uses of {@code code}. With {@code formId} the code is a piece of
     * that form (an Input's or Table's code): its reload entries in that form;
     * for a container (a Group, Box, Tab …; phase D2a) also those naming any
     * piece inside it ({@link ConfigUse#code()} names the inner piece).
     * Without it the code is a form's, provider's, renderer's or expression's:
     * every use that names such an object (not the reload entries).
     */
    public List<ConfigUse> uses(String code, Long formId) {
        List<ConfigUse> out = new ArrayList<>();
        List<String> codes = new ArrayList<>();
        codes.add(code);
        if (formId != null) codes.addAll(inside.getOrDefault(formId, Map.of()).getOrDefault(code, List.of()));
        for (String c : codes) {
            for (ConfigUse u : byCode.getOrDefault(c, List.of())) {
                boolean piece = RELOAD.equals(u.kind());
                if (formId != null ? piece && Objects.equals(formId, u.ownerId()) : !piece) out.add(u);
            }
        }
        return out;
    }

    /** The forms some row opens (a menu entry, a table's row form, any form use). */
    public boolean isFormUsed(String formCode) {
        return byCode.getOrDefault(formCode, List.of()).stream().anyMatch(u -> FORM.equals(u.kind()));
    }

    /** Every use, in row order. */
    public List<ConfigUse> all() {
        return uses;
    }

    /**
     * One use of a code.
     *
     * @param code       the code pointed at ({@code addressForm}, {@code isOrganisation}, {@code kind})
     * @param kind       what it names: {@link #FORM}, {@link #PROVIDER}, {@link #RENDERER},
     *                   {@link #EXPRESSION}, or {@link #RELOAD} (a piece of the same form)
     * @param nodeId     the row that holds the code
     * @param typeCode   that row's type ({@code GridDataFormRef}, {@code ViewNodeDataFormRef} …)
     * @param holderId   the piece, column or filter node it belongs to (else the owner)
     * @param holderCode its code ({@code addresses}, {@code founded})
     * @param holderType its type
     * @param ownerId    the form, renderer, provider, menu entry or expression it belongs to
     * @param ownerCode  its code
     * @param ownerType  its type ({@code DataForm}, {@code ViewNode} …)
     * @param cleanedUp  removed together with a delete of what it names (a reload entry);
     *                   the other uses are only shown
     */
    public record ConfigUse(String code, String kind, Long nodeId, String typeCode,
                            Long holderId, String holderCode, String holderType,
                            Long ownerId, String ownerCode, String ownerType, boolean cleanedUp) {}
}
