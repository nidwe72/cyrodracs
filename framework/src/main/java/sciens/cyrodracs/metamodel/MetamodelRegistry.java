package sciens.cyrodracs.metamodel;

import sciens.cyrodracs.appconfig.value.ValueConverter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The descriptors of all configured kinds, by kind code and by class
 * (metamodel.md MM3). Built from an explicit list of {@link ConfigKind}
 * classes (classpath scanning comes later, MM11); refuses a broken
 * description with a {@link MetamodelException} naming the class and field.
 */
public final class MetamodelRegistry {

    /** The Java types a property value may have (besides enums). */
    private static final Set<Class<?>> VALUE_TYPES = Set.of(String.class, Boolean.class,
            Long.class, Integer.class, Short.class, Double.class, Float.class, BigDecimal.class);

    private final Map<String, KindDescriptor> byCode;
    private final Map<Class<?>, KindDescriptor> byClass;

    private MetamodelRegistry(Map<String, KindDescriptor> byCode) {
        this.byCode = Collections.unmodifiableMap(byCode);
        Map<Class<?>, KindDescriptor> classes = new LinkedHashMap<>();
        byCode.values().forEach(k -> classes.put(k.javaClass(), k));
        this.byClass = Collections.unmodifiableMap(classes);
    }

    public static MetamodelRegistry of(Class<?>... kindClasses) {
        return of(Arrays.asList(kindClasses));
    }

    /** Reads the descriptors of the given classes; throws {@link MetamodelException} on a broken description. */
    public static MetamodelRegistry of(Collection<Class<?>> kindClasses) {
        List<Class<?>> classes = List.copyOf(kindClasses);
        // Pass 1: kind codes, so relations can resolve allowed kinds
        Map<Class<?>, String> codeOfClass = new LinkedHashMap<>();
        Map<String, Class<?>> classOfCode = new LinkedHashMap<>();
        for (Class<?> c : classes) {
            ConfigKind kind = c.getAnnotation(ConfigKind.class);
            if (kind == null) throw new MetamodelException(c.getName() + ": not annotated with @ConfigKind");
            if (kind.value().isBlank()) throw new MetamodelException(c.getName() + ": @ConfigKind has an empty code");
            Class<?> other = classOfCode.putIfAbsent(kind.value(), c);
            if (other != null && other != c) {
                throw new MetamodelException("Kind code '" + kind.value() + "' is used by two classes: "
                        + other.getName() + " and " + c.getName());
            }
            codeOfClass.put(c, kind.value());
        }
        // Pass 2: descriptors
        Map<String, KindDescriptor> byCode = new LinkedHashMap<>();
        for (Class<?> c : codeOfClass.keySet()) {
            byCode.put(codeOfClass.get(c), describe(c, codeOfClass.get(c), codeOfClass));
        }
        checkTypeCodes(byCode);
        return new MetamodelRegistry(byCode);
    }

    public Optional<KindDescriptor> kind(String code) {
        return Optional.ofNullable(byCode.get(code));
    }

    public Optional<KindDescriptor> kindOf(Class<?> javaClass) {
        return Optional.ofNullable(byClass.get(javaClass));
    }

    /** All kinds, in registration order (an unmodifiable view). */
    public Collection<KindDescriptor> kinds() {
        return byCode.values();
    }

    /**
     * The property stored in rows of type {@code typeCode} below a node whose
     * row has the type {@code parentTypeCode} (a kind's code, or a legacy
     * relation's type code such as {@code EntityRendererSortField}, whose
     * properties carry the relation's prefix); empty when the registry does
     * not describe that pair (metamodel.md MM4; the write path, MM6, phase 1a-0b).
     */
    public Optional<PropertyDescriptor> property(String parentTypeCode, String typeCode) {
        return nodeKind(parentTypeCode).flatMap(n -> n.kind().properties().stream()
                .filter(p -> p.typeCodeUnder(n.prefix()).equals(typeCode)).findFirst());
    }

    /**
     * True when the descriptors allow a row of type {@code childTypeCode}
     * below a node row of type {@code parentTypeCode}: a property of the
     * parent's kind, or a kind allowed in one of its relations (by the
     * relation's legacy type code where it has one). False when the registry
     * does not know the parent; the caller then asks the type rows
     * ({@code AppConfigMutationService.fitsParent}, metamodel.md MM4, P48 A).
     */
    public boolean allowsChild(String parentTypeCode, String childTypeCode) {
        Optional<NodeKind> parent = nodeKind(parentTypeCode);
        if (parent.isEmpty()) return false;
        if (property(parentTypeCode, childTypeCode).isPresent()) return true;
        return parent.get().kind().relations().stream().anyMatch(r -> r.typeCode() != null
                ? r.typeCode().equals(childTypeCode) : r.allowedKinds().contains(childTypeCode));
    }

    /**
     * The type codes of every reload entry (formDesigner.md DS4.4, D2-23;
     * phase D2a): the type code of each kind's property named
     * {@code reloadOnChangeOf} ({@code ReloadOnChangeOf},
     * {@code TableReloadOnChangeOf}, {@code GroupReloadOnChangeOf} …), so a
     * new kind with reload entries needs no hand-written list.
     */
    public java.util.Set<String> reloadTypes() {
        java.util.Set<String> out = new java.util.TreeSet<>();
        for (KindDescriptor k : kinds()) {
            for (PropertyDescriptor p : k.properties()) {
                if (RELOAD_PROPERTY.equals(p.name())) out.add(p.typeCode());
            }
        }
        return java.util.Collections.unmodifiableSet(out);
    }

    /** The property name of reload entries ({@link #reloadTypes()}). */
    public static final String RELOAD_PROPERTY = "reloadOnChangeOf";

    /** The kind of a node row's type code and the legacy prefix of its property codes (null: none). */
    private record NodeKind(KindDescriptor kind, String prefix) {}

    private Optional<NodeKind> nodeKind(String typeCode) {
        if (typeCode == null) return Optional.empty();
        KindDescriptor own = byCode.get(typeCode);
        if (own != null) return Optional.of(new NodeKind(own, null));
        for (KindDescriptor k : byCode.values()) {
            for (RelationDescriptor r : k.relations()) {
                if (typeCode.equals(r.typeCode())) {
                    return Optional.of(new NodeKind(byCode.get(r.allowedKinds().get(0)), r.propertyPrefix()));
                }
            }
        }
        return Optional.empty();
    }

    // ---- reading one class ----

    private static KindDescriptor describe(Class<?> c, String code, Map<Class<?>, String> codeOfClass) {
        if (Modifier.isAbstract(c.getModifiers()) || c.isInterface()) {
            throw new MetamodelException(c.getName() + ": a kind must be a concrete class");
        }
        if (!Modifier.isPublic(c.getModifiers())) {
            throw new MetamodelException(c.getName() + ": a kind class must be public");
        }
        if (c.getEnclosingClass() != null && !Modifier.isStatic(c.getModifiers())) {
            throw new MetamodelException(c.getName() + ": a nested kind class must be static");
        }
        Constructor<?> ctor;
        try {
            ctor = c.getDeclaredConstructor();
        } catch (NoSuchMethodException e) {
            throw new MetamodelException(c.getName() + ": a kind needs a public no-argument constructor");
        }
        if (!Modifier.isPublic(ctor.getModifiers())) {
            throw new MetamodelException(c.getName() + ": the no-argument constructor of a kind must be public");
        }
        List<PropertyDescriptor> properties = new ArrayList<>();
        List<RelationDescriptor> relations = new ArrayList<>();
        for (Field f : fieldsOf(c)) {
            int annotations = (f.isAnnotationPresent(ConfigProperty.class) ? 1 : 0)
                    + (f.isAnnotationPresent(ConfigChildren.class) ? 1 : 0)
                    + (f.isAnnotationPresent(ConfigChild.class) ? 1 : 0);
            if (annotations > 1) {
                throw new MetamodelException(where(c, f) + ": more than one of @ConfigProperty, @ConfigChildren, @ConfigChild");
            }
            if (annotations == 0) continue;
            if (Modifier.isStatic(f.getModifiers()) || Modifier.isFinal(f.getModifiers())) {
                throw new MetamodelException(where(c, f) + ": a configured field must be neither static nor final");
            }
            f.setAccessible(true);
            if (f.isAnnotationPresent(ConfigProperty.class)) {
                ConfigProperty a = f.getAnnotation(ConfigProperty.class);
                // a property of a later step: left out until its kind is registered (ConfigProperty.requires)
                if (a.requires() != Void.class && !codeOfClass.containsKey(a.requires())) continue;
                properties.add(property(c, code, f, a));
            } else if (f.isAnnotationPresent(ConfigChildren.class)) {
                ConfigChildren a = f.getAnnotation(ConfigChildren.class);
                if (f.getType() != List.class) {
                    throw new MetamodelException(where(c, f) + ": @ConfigChildren needs a List field");
                }
                RelationDescriptor r = relation(c, f, true, a.ordered(), a.allowed(), a.typeCode(), a.propertyPrefix(),
                        listElementType(c, f), codeOfClass);
                if (r != null) {
                    // what the place holds (formDesigner.md DS3.8; phase D2a): the field's
                    // value, for a slot kind's children its class's PlaceHolds
                    PlaceHolds ph = "children".equals(f.getName()) ? c.getAnnotation(PlaceHolds.class) : null;
                    Holds holds = ph != null ? ph.value() : a.holds();
                    String[] types = ph != null ? ph.actionTypes() : a.actionTypes();
                    r = new RelationDescriptor(r.name(), r.multiple(), r.allowedKinds(), r.typeCode(), r.propertyPrefix(),
                            r.ordered(), r.field(), holds, Arrays.asList(types));
                    relations.add(r);
                }
            } else {
                ConfigChild a = f.getAnnotation(ConfigChild.class);
                if (f.getType() == List.class) {
                    throw new MetamodelException(where(c, f) + ": @ConfigChild is for a single child; use @ConfigChildren on a List");
                }
                RelationDescriptor r = relation(c, f, false, false, a.allowed(), a.typeCode(), a.propertyPrefix(),
                        f.getType(), codeOfClass);
                if (r != null) relations.add(r);
            }
        }
        checkAmbiguousRelations(c, relations);
        ConfigKind kind = c.getAnnotation(ConfigKind.class);
        return new KindDescriptor(code, c, properties, relations, ctor,
                plainField(c, "id", Long.class), plainField(c, "code", String.class),
                emptyToNull(kind.legacyParent()), emptyToNull(kind.fieldName()), kind.collection());
    }

    private static PropertyDescriptor property(Class<?> c, String kindCode, Field f, ConfigProperty a) {
        boolean multi = f.getType() == List.class;
        Class<?> valueType = multi ? listElementType(c, f) : f.getType();
        if (!VALUE_TYPES.contains(valueType) && !valueType.isEnum()) {
            throw new MetamodelException(where(c, f) + ": a property value cannot be a " + valueType.getName()
                    + " (allowed: String, Boolean, boxed numbers, enums, or a List of these)");
        }
        String valueSet = a.valueSet().isEmpty() ? null : a.valueSet();
        if (valueSet != null && valueType != String.class) {
            throw new MetamodelException(where(c, f) + ": a value set needs a String property");
        }
        String defaultValue = a.defaultValue().isEmpty() ? null : a.defaultValue();
        Object defaultObject = null;
        if (defaultValue != null) {
            if (multi) throw new MetamodelException(where(c, f) + ": a multi-valued property cannot have a default");
            try {
                defaultObject = convertValue(defaultValue, valueType);
            } catch (RuntimeException e) {
                defaultObject = null;
            }
            if (defaultObject == null) {
                throw new MetamodelException(where(c, f) + ": default '" + defaultValue + "' is not a "
                        + valueType.getSimpleName() + " value");
            }
        }
        String typeCode = a.typeCode().isEmpty() ? kindCode + capitalize(f.getName()) : a.typeCode();
        Field nodeIdField = multi ? null : plainField(c, f.getName() + "NodeId", Long.class);
        if (nodeIdField != null) nodeIdField.setAccessible(true);
        return new PropertyDescriptor(f.getName(), kindCode, typeCode, valueType, multi, defaultValue, defaultObject,
                a.required(), valueSet, f, nodeIdField);
    }

    /**
     * The relation of a field, or null when it is left out: every allowed
     * entry is a marker (an interface or an abstract class) that no registered
     * kind implements yet. Such a relation joins the descriptor when its kinds
     * are registered (the EntityRenderer's {@code children} before the piece
     * kinds, renderables.md step 1a). A concrete class that is not registered
     * is refused.
     */
    private static RelationDescriptor relation(Class<?> c, Field f, boolean multiple, boolean ordered, Class<?>[] allowed,
                                               String typeCode, String propertyPrefix, Class<?> fieldType,
                                               Map<Class<?>, String> codeOfClass) {
        List<Class<?>> wanted = allowed.length == 0 ? List.of(fieldType) : Arrays.asList(allowed);
        List<String> kinds = new ArrayList<>();
        boolean onlyUnusedMarkers = true;
        for (Class<?> w : wanted) {
            if (!fieldType.isAssignableFrom(w)) {
                throw new MetamodelException(where(c, f) + ": allowed " + w.getName()
                        + " does not fit the field type " + fieldType.getName());
            }
            List<String> matching = codeOfClass.entrySet().stream()
                    .filter(e -> w.isAssignableFrom(e.getKey()))
                    .map(Map.Entry::getValue).toList();
            boolean marker = w.isInterface() || Modifier.isAbstract(w.getModifiers());
            if (matching.isEmpty() && !marker) {
                throw new MetamodelException(where(c, f) + ": allowed " + w.getName()
                        + " is not a registered kind and no registered kind implements it");
            }
            if (!matching.isEmpty()) onlyUnusedMarkers = false;
            matching.stream().filter(k -> !kinds.contains(k)).forEach(kinds::add);
        }
        if (onlyUnusedMarkers) return null;
        String legacyCode = typeCode.isEmpty() ? null : typeCode;
        String prefix = propertyPrefix.isEmpty() ? null : propertyPrefix;
        if (legacyCode != null && kinds.size() != 1) {
            throw new MetamodelException(where(c, f) + ": a legacy typeCode needs exactly one allowed kind, found " + kinds);
        }
        if (prefix != null && legacyCode == null) {
            throw new MetamodelException(where(c, f) + ": propertyPrefix needs a legacy typeCode");
        }
        return new RelationDescriptor(f.getName(), multiple, kinds, legacyCode, prefix, ordered, f);
    }

    /** Without a legacy type code, a child kind is placed by its code: only one relation may allow it. */
    private static void checkAmbiguousRelations(Class<?> c, List<RelationDescriptor> relations) {
        Map<String, String> relationOfKind = new LinkedHashMap<>();
        for (RelationDescriptor r : relations) {
            if (r.typeCode() != null) continue;
            for (String kind : r.allowedKinds()) {
                String other = relationOfKind.putIfAbsent(kind, r.name());
                if (other != null) {
                    throw new MetamodelException(c.getName() + ": kind " + kind + " is allowed in two relations, "
                            + other + " and " + r.name() + "; the loader could not tell them apart");
                }
            }
        }
    }

    /**
     * Every type code names one thing: a kind, a property of a kind, or (legacy)
     * a relation's child type and the child's prefixed property codes.
     */
    private static void checkTypeCodes(Map<String, KindDescriptor> byCode) {
        Map<String, String> meaning = new LinkedHashMap<>();
        for (KindDescriptor k : byCode.values()) claim(meaning, k.code(), "kind " + k.javaClass().getName());
        for (KindDescriptor k : byCode.values()) {
            for (PropertyDescriptor p : k.properties()) {
                claim(meaning, p.typeCode(), "property " + k.javaClass().getName() + "." + p.name());
            }
            for (RelationDescriptor r : k.relations()) {
                if (r.typeCode() == null) continue;
                String where = k.javaClass().getName() + "." + r.name();
                claim(meaning, r.typeCode(), "relation " + where);
                KindDescriptor child = byCode.get(r.allowedKinds().get(0));
                for (PropertyDescriptor p : child.properties()) {
                    String code = p.typeCodeUnder(r.propertyPrefix());
                    if (r.propertyPrefix() != null) {
                        claim(meaning, code, "property " + p.name() + " of relation " + where);
                    }
                }
            }
        }
    }

    private static void claim(Map<String, String> meaning, String code, String what) {
        String other = meaning.putIfAbsent(code, what);
        if (other != null) {
            throw new MetamodelException("Type code '" + code + "' is used twice: by " + other + " and by " + what);
        }
    }

    // ---- helpers ----

    /**
     * A stored text as a property value: {@link ValueConverter}, except that a
     * Boolean is only {@code true} or {@code false} (any case, trimmed); other
     * text throws {@link IllegalArgumentException} (metamodel.md MM4).
     */
    static Object convertValue(String raw, Class<?> valueType) {
        if (valueType == Boolean.class) {
            String s = raw.trim();
            if (s.equalsIgnoreCase("true")) return Boolean.TRUE;
            if (s.equalsIgnoreCase("false")) return Boolean.FALSE;
            throw new IllegalArgumentException("'" + raw + "' is not a Boolean value");
        }
        return ValueConverter.convert(raw, valueType);
    }

    private static String emptyToNull(String s) {
        return s.isEmpty() ? null : s;
    }

    private static Class<?> listElementType(Class<?> c, Field f) {
        Type t = f.getGenericType();
        if (t instanceof ParameterizedType pt && pt.getActualTypeArguments()[0] instanceof Class<?> e) return e;
        throw new MetamodelException(where(c, f) + ": a List field needs a plain element type (List<X>)");
    }

    /** Declared fields of the class and its superclasses, superclass fields first. */
    private static List<Field> fieldsOf(Class<?> c) {
        List<Class<?>> chain = new ArrayList<>();
        for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) chain.add(0, k);
        List<Field> fields = new ArrayList<>();
        chain.forEach(k -> fields.addAll(Arrays.asList(k.getDeclaredFields())));
        return fields;
    }

    /** The non-static field {@code name} of the given type (own or inherited), accessible, or null. */
    private static Field plainField(Class<?> c, String name, Class<?> type) {
        for (Field f : fieldsOf(c)) {
            if (f.getName().equals(name) && f.getType() == type && !Modifier.isStatic(f.getModifiers())) {
                f.setAccessible(true);
                return f;
            }
        }
        return null;
    }

    private static String where(Class<?> c, Field f) {
        return c.getName() + "." + f.getName();
    }

    static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
