package sciens.cyrodracs.metamodel;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The type rows the descriptors stand for (metamodel.md MM7): the truth the
 * seeder checks {@code app_config_type} against and creates on a fresh
 * database, and the rows the docs show ({@code descriptors.json}, S0-5).
 *
 * <p>Per kind, in this order:
 * <ul>
 *   <li>the kind's row: its code, the legacy place of {@link ConfigKind}
 *       (parent type, {@code field_name}, collection flag; none for a kind
 *       without a legacy place), not an enum, the class name;</li>
 *   <li>a row per property: its type code, parent the kind, {@code field_name}
 *       the field's name, collection for a multi-valued property, enum when
 *       the value is stored in {@code enum_value} (an enum, or a text with a
 *       value set: {@code EntityRendererEntityType} is {@code is_enum = 1}
 *       with {@code java.lang.String}), the Java type of one value (a
 *       multi-valued property names its element type);</li>
 *   <li>per relation with a legacy type code (MM2): the relation's own row
 *       (its type code, parent the kind, {@code field_name} the relation's
 *       name, collection for an ordered relation, the child's class) and the
 *       child's properties under it with their prefixed codes
 *       ({@code EntityRendererSortFieldDirection}).</li>
 * </ul>
 * Relations without a legacy type code add no row: the child kind has its
 * own. This reproduces the rows the seeder's {@code ensureType} calls wrote
 * for the pilot, quirks included (checked against the apps' databases, S0-3).
 */
public final class TypeRowView {

    private TypeRowView() {}

    /** The expected rows of all kinds, kind by kind in registration order. */
    public static List<TypeRow> of(MetamodelRegistry registry) {
        List<TypeRow> rows = new ArrayList<>();
        registry.kinds().forEach(k -> rows.addAll(ofKind(registry, k)));
        return rows;
    }

    /** The rows of all kinds as {@link TypeRow#line()} (called by name from the apps' tests). */
    public static List<String> lines(MetamodelRegistry registry) {
        return of(registry).stream().map(TypeRow::line).toList();
    }

    /** The expected rows of one kind: its own row, its properties, its legacy relations. */
    public static List<TypeRow> ofKind(MetamodelRegistry registry, KindDescriptor kind) {
        List<TypeRow> rows = new ArrayList<>();
        rows.add(new TypeRow(kind.code(), kind.legacyParent(), kind.fieldName(), kind.collection(), false,
                kind.javaClass().getName()));
        for (PropertyDescriptor p : kind.properties()) {
            rows.add(propertyRow(p, p.typeCode(), kind.code()));
        }
        for (RelationDescriptor r : kind.relations()) {
            if (r.typeCode() == null) continue;
            KindDescriptor child = registry.kind(r.allowedKinds().get(0)).orElseThrow();
            rows.add(new TypeRow(r.typeCode(), kind.code(), r.name(), r.multiple(), false,
                    child.javaClass().getName()));
            for (PropertyDescriptor p : child.properties()) {
                rows.add(propertyRow(p, p.typeCodeUnder(r.propertyPrefix()), r.typeCode()));
            }
        }
        return rows;
    }

    private static TypeRow propertyRow(PropertyDescriptor p, String code, String parent) {
        return new TypeRow(code, parent, p.name(), p.multiValued(), p.enumValued(), p.valueType().getName());
    }

    /**
     * Where the stored rows differ from the expected ones: a readable line per
     * expected row that is missing or differs (rows of other types are not
     * looked at). Empty when they match.
     */
    public static List<String> differences(List<TypeRow> expected, Collection<TypeRow> stored) {
        Map<String, TypeRow> byCode = new LinkedHashMap<>();
        stored.forEach(r -> byCode.put(r.code(), r));
        List<String> out = new ArrayList<>();
        for (TypeRow want : expected) {
            TypeRow have = byCode.get(want.code());
            if (have == null) {
                out.add("type row " + want.code() + " is missing (expected " + want.describe() + ")");
            } else if (!Objects.equals(want, have)) {
                out.add("type row " + want.code() + " differs from the descriptors: expected "
                        + want.describe() + ", found " + have.describe());
            }
        }
        return out;
    }
}
