package sciens.cyrodracs.appconfig.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.SingularAttribute;
import org.springframework.stereotype.Service;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.BindingCompletion;
import sciens.cyrodracs.appconfig.BindingProposalResponse;
import sciens.cyrodracs.appconfig.DataForm;
import sciens.cyrodracs.appconfig.DataFormElement;
import sciens.cyrodracs.appconfig.DataFormElementType;
import sciens.cyrodracs.appconfig.EntityProvider;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.ReverseLinkProposal;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The binding proposals of an entity ({@code bindingProposals}): its plain
 * fields and many-to-one links with a suggested editor. Since phase D1a
 * (formDesigner.md DS3.6, DS6.2, DS8) for a form too: which fields an Input
 * of the form is bound to already, the label a new Input gets, the reverse
 * links (candidates for a table, with their entity and that entity's forms),
 * and a better editor guess ({@link #suggestEditor}).
 */
@Service
public class DataBindingService {

    private final EntityManager entityManager;

    private static final Map<Class<?>, String> TYPE_TO_ELEMENT = Map.ofEntries(
            Map.entry(String.class, "INPUT_STRING"),
            Map.entry(Long.class, "INPUT_NUMBER"),
            Map.entry(long.class, "INPUT_NUMBER"),
            Map.entry(Integer.class, "INPUT_NUMBER"),
            Map.entry(int.class, "INPUT_NUMBER"),
            Map.entry(Double.class, "INPUT_NUMBER"),
            Map.entry(double.class, "INPUT_NUMBER"),
            Map.entry(Float.class, "INPUT_NUMBER"),
            Map.entry(float.class, "INPUT_NUMBER"),
            Map.entry(Boolean.class, "CHECKBOX"),
            Map.entry(boolean.class, "CHECKBOX"),
            Map.entry(YearMonth.class, "DATE_PICKER__YEAR_MONTH"),
            Map.entry(LocalDate.class, "DATE_PICKER"),
            Map.entry(LocalDateTime.class, "DATE_TIME_PICKER"),
            Map.entry(LocalTime.class, "TIME_PICKER")
    );

    private final EntityTypeRegistry entityTypes;
    private final AppConfigStore store;

    /** An enum with at most this many values is proposed as radio buttons, a longer one as a select (DS8). */
    static final int RADIO_LIMIT = 4;

    /** The number of columns proposed for a table from a reverse link. */
    static final int SUGGESTED_COLUMNS = 4;

    private static final Set<Class<?>> WHOLE_NUMBERS = Set.of(Integer.class, int.class, Long.class, long.class,
            Short.class, short.class);

    public DataBindingService(EntityManager entityManager,
                              EntityTypeRegistry entityTypes,
                              AppConfigStore store) {
        this.entityTypes = entityTypes;
        this.entityManager = entityManager;
        this.store = store;
    }

    /** Fails with {@link EntityTypeRegistry.UnknownEntityTypeException} for a name that is not an entity type. */
    public BindingProposalResponse getProposals(String entityType, String prefix) {
        return getProposals(entityType, prefix, null);
    }

    /**
     * The proposals for {@code entityType}, or for the entity of form
     * {@code formCode} when no entity type is given; {@code prefix} walks
     * many-to-one links first ({@code partOf.nationality}). With a form, a
     * field an Input of the form is bound to (the path {@code prefix.field})
     * and a reverse link a Table of the form shows are marked {@code bound}.
     * Refused: neither an entity type nor a known form, or a form of another
     * entity type than the one given.
     */
    public BindingProposalResponse getProposals(String entityType, String prefix, String formCode) {
        DataForm form = null;
        if (formCode != null && !formCode.isBlank()) {
            AppConfig config = store == null ? null : store.getAppConfig();
            form = config == null ? null : config.getDataForms().get(formCode);
            if (form == null) throw new IllegalArgumentException("Unknown form '" + formCode + "'");
            if (entityType == null || entityType.isBlank()) entityType = form.getEntity();
            else if (form.getEntity() != null && !form.getEntity().equals(entityType)) {
                throw new IllegalArgumentException("Form '" + formCode + "' edits " + form.getEntity()
                        + ", not " + entityType);
            }
        }
        if (entityType == null || entityType.isBlank()) {
            throw new IllegalArgumentException("bindingProposals needs an entity type or a form with one");
        }
        Class<?> rootClass = resolveClass(entityType);
        Class<?> targetClass = walkPrefix(rootClass, prefix);
        String path = prefix == null || prefix.isBlank() ? "" : prefix.replaceAll("\\.+$", "") + ".";
        Set<String> boundPaths = form == null ? Set.of() : boundPaths(form);
        Set<String> editedPaths = form == null ? Set.of() : editedPaths(form);

        EntityType<?> metamodel = entityManager.getMetamodel().entity(targetClass);
        List<BindingCompletion> completions = new ArrayList<>();

        for (SingularAttribute<?, ?> attr : metamodel.getSingularAttributes()) {
            if ("id".equals(attr.getName())) continue;

            Attribute.PersistentAttributeType pat = attr.getPersistentAttributeType();
            BindingCompletion completion = null;
            if (pat == Attribute.PersistentAttributeType.BASIC) {
                Class<?> javaType = attr.getJavaType();
                completion = new BindingCompletion(
                        attr.getName(),
                        javaType.getSimpleName(),
                        true,
                        suggestEditor(attr.getName(), javaType),
                        null
                );
            } else if (pat == Attribute.PersistentAttributeType.MANY_TO_ONE) {
                Class<?> javaType = attr.getJavaType();
                String referencedEntityType = resolveEntityTypeName(javaType);
                completion = new BindingCompletion(
                        attr.getName(),
                        javaType.getSimpleName(),
                        false,
                        "ENTITY_SELECT",
                        referencedEntityType
                );
            }
            if (completion != null) {
                completion.setBound(boundPaths.contains(path + attr.getName()));
                completion.setEdited(editedPaths.contains(path + attr.getName()));
                completion.setSuggestedLabel(FieldLabels.fromFieldName(attr.getName()));
                completions.add(completion);
            }
        }

        // in the entity's declaration order (the metamodel's set has none: the
        // designer's field list changed its order from one start to the next)
        List<String> declared = declaredFields(targetClass).stream().map(Field::getName).toList();
        completions.sort(java.util.Comparator.comparingInt(c -> {
            int i = declared.indexOf(c.getSegment());
            return i < 0 ? Integer.MAX_VALUE : i;
        }));

        BindingProposalResponse response = new BindingProposalResponse(targetClass.getSimpleName(), completions);
        response.setReverseLinks(reverseLinks(targetClass, path.isEmpty() ? form : null));
        return response;
    }

    /**
     * The editor a new Input bound to a plain field gets (formDesigner.md
     * DS3.6, DS8; phase D1a): a whole number whose name ends in {@code Year}
     * a YEAR_PICKER, an enum RADIO_GROUP with at most {@link #RADIO_LIMIT}
     * values, else SELECT; a text named {@code email} or ending in
     * {@code Email} INPUT_EMAIL; otherwise by its type (INPUT_STRING when
     * the type is not known). Never a display editor (DS4.5).
     */
    public static String suggestEditor(String name, Class<?> javaType) {
        DataFormElementType editor;
        if (javaType.isEnum()) {
            editor = javaType.getEnumConstants().length <= RADIO_LIMIT
                    ? DataFormElementType.RADIO_GROUP : DataFormElementType.SELECT;
        } else if (WHOLE_NUMBERS.contains(javaType) && name.endsWith("Year")) {
            editor = DataFormElementType.YEAR_PICKER;
        } else if (javaType == String.class && (name.equals("email") || name.endsWith("Email"))) {
            editor = DataFormElementType.INPUT_EMAIL;
        } else {
            editor = DataFormElementType.valueOf(TYPE_TO_ELEMENT.getOrDefault(javaType, "INPUT_STRING"));
        }
        return editor.display() ? DataFormElementType.INPUT_STRING.name() : editor.name();
    }

    /**
     * What the form shows already (the ✓ of the Fields tab): the bindings of
     * its Inputs (not its Tables) and, since phase D2a (formDesigner.md DS3.6,
     * item a5), the paths of its display pieces (a Field's, Badge's, Chip's,
     * StatusDot's path, a Range's second path, an Image's source), each by its
     * whole path ({@code nationality.name} marks {@code name} below the link
     * {@code nationality}, not the link itself, as in D1a).
     */
    private static Set<String> boundPaths(DataForm form) {
        Set<String> out = new HashSet<>();
        for (DataFormElement e : form.getElements().values()) {
            if (e.getType() != DataFormElementType.GRID && e.getDataBinding() != null) out.add(e.getDataBinding());
        }
        List<Object> nodes = new ArrayList<>();
        if (form.getContent() != null) nodes.addAll(sciens.cyrodracs.renderer.RendererChecks.nodesBelow(form.getContent()));
        if (form.getTitle() != null) nodes.addAll(sciens.cyrodracs.renderer.RendererChecks.nodesBelow(form.getTitle()));
        for (Object node : nodes) {
            List<String> paths = new ArrayList<>();
            if (node instanceof sciens.cyrodracs.renderer.DisplayPiece d) paths.add(d.getPath());
            if (node instanceof sciens.cyrodracs.renderer.FormattedPiece f) paths.add(f.getPath());
            if (node instanceof sciens.cyrodracs.renderer.Range r) paths.add(r.getToPath());
            if (node instanceof sciens.cyrodracs.renderer.Image i) paths.add(i.getSource());
            for (String p : paths) if (p != null && !p.isBlank()) out.add(p);
        }
        return out;
    }

    /**
     * The values an Input of the form writes (phase D2a, item a5): there a
     * second piece on the value is read-only for users (DS4.20, X17).
     */
    private static Set<String> editedPaths(DataForm form) {
        Set<String> out = new HashSet<>();
        for (DataFormElement e : form.getElements().values()) {
            if (e.getType() != DataFormElementType.GRID && e.getDataBinding() != null && e.canWrite()) out.add(e.getDataBinding());
        }
        return out;
    }

    /**
     * The reverse links to {@code target}: every many-to-one link of an
     * entity type to it, in the order of the registry's entity types and of
     * the declared fields. With {@code form}: marked bound when one of its
     * Tables has that link as its parent reference and rows of that entity
     * (by its row form or its provider).
     */
    private List<ReverseLinkProposal> reverseLinks(Class<?> target, DataForm form) {
        AppConfig config = store == null ? null : store.getAppConfig();
        Map<Class<?>, List<String>> linksByEntity = linksByEntity(target);
        List<Class<?>> ordered = new ArrayList<>(linksByEntity.keySet());
        ordered.sort(java.util.Comparator.comparing(c -> entityTypes.nameOf(c)));
        List<ReverseLinkProposal> out = new ArrayList<>();
        for (Class<?> source : ordered) {
            String name = entityTypes.nameOf(source);
            List<String> forms = new ArrayList<>();
            if (config != null) {
                // a wizard form is no row form (formDesigner.md DS4.10, FD84 A; phase D4a)
                for (DataForm f : config.getDataForms().values()) {
                    if (name.equals(f.getEntity()) && !sciens.cyrodracs.form.FormChecks.isWizardForm(f)) forms.add(f.getCode());
                }
            }
            List<String> links = linksByEntity.get(source);
            for (String link : links) {
                String code = plural(lowerFirst(source.getSimpleName()))
                        + (links.size() > 1 ? "By" + Character.toUpperCase(link.charAt(0)) + link.substring(1) : "");
                out.add(new ReverseLinkProposal(code, name, source.getSimpleName(), link, List.copyOf(forms),
                        suggestedForm(config, forms), suggestedColumns(source, link),
                        form != null && hasTable(config, form, name, link), forms.size() >= 2));
            }
        }
        return out;
    }

    /**
     * The entity types with a many-to-one link to {@code entityType}, each
     * with its links in declaration order, the entity types by name
     * (formDesigner.md DS4.21; phase D4a: the forms a FormRef may embed).
     */
    public Map<String, List<String>> linksTo(String entityType) {
        Map<Class<?>, List<String>> byClass = linksByEntity(resolveClass(entityType));
        Map<String, List<String>> out = new java.util.TreeMap<>();
        byClass.forEach((c, links) -> out.put(entityTypes.nameOf(c), links));
        return out;
    }

    /**
     * The entity type a many-to-one path of {@code entityType} leads to
     * ({@code workplace} of EMPLOYMENT → ADDRESS; phase D4a, the lists of a
     * select); null when the path is no link or unknown.
     */
    public String referencedEntity(String entityType, String path) {
        if (entityType == null || path == null || path.isBlank()) return null;
        try {
            return resolveEntityTypeName(walkPrefix(resolveClass(entityType), path));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The class name of an entity type for people ({@code CONTACT} → Contact); the name itself when unknown. */
    public String entityLabel(String entityType) {
        try {
            return resolveClass(entityType).getSimpleName();
        } catch (RuntimeException e) {
            return entityType;
        }
    }

    /**
     * Whether {@code path} ({@code country.callingCode}) names an attribute of
     * {@code entityType}, through related records (phase D4a, K2: a piece
     * pasted into another entity's form is matched by name).
     */
    public boolean hasPath(String entityType, String path) {
        if (entityType == null || path == null || path.isBlank()) return false;
        try {
            jakarta.persistence.metamodel.ManagedType<?> type = entityManager.getMetamodel().managedType(resolveClass(entityType));
            String[] segments = path.split("\\.");
            for (int i = 0; i < segments.length; i++) {
                Attribute<?, ?> attr = type.getAttribute(segments[i]);
                if (i == segments.length - 1) return true;
                Class<?> next = attr instanceof jakarta.persistence.metamodel.PluralAttribute<?, ?, ?> plural
                        ? plural.getElementType().getJavaType() : attr.getJavaType();
                type = entityManager.getMetamodel().managedType(next);
            }
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * The first plain text field of {@code entityType} in declaration order
     * (not its id): what a new list sorts by and a new renderer shows
     * (formDesigner.md DS4.9; phase D4a, K4); null when it has none.
     */
    public String firstTextField(String entityType) {
        Class<?> c = resolveClass(entityType);
        EntityType<?> et = entityManager.getMetamodel().entity(c);
        for (Field f : declaredFields(c)) {
            SingularAttribute<?, ?> attr = singular(et, f.getName());
            if (attr != null && !attr.isId() && attr.getPersistentAttributeType() == Attribute.PersistentAttributeType.BASIC
                    && attr.getJavaType() == String.class) return attr.getName();
        }
        return null;
    }

    /** The default code of a new list of {@code entityType}: {@code allAddresses} (phase D4a, K4). */
    public String listCode(String entityType) {
        String name = resolveClass(entityType).getSimpleName();
        String plural = plural(name);
        return "all" + plural;
    }

    /** The default code of a new renderer of {@code entityType}: {@code addressCaption} (phase D4a, K4). */
    public String rendererCode(String entityType) {
        return lowerFirst(resolveClass(entityType).getSimpleName()) + "Caption";
    }

    private Map<Class<?>, List<String>> linksByEntity(Class<?> target) {
        Map<Class<?>, List<String>> linksByEntity = new LinkedHashMap<>();
        for (EntityType<?> et : entityManager.getMetamodel().getEntities()) {
            Class<?> source = et.getJavaType();
            if (!entityTypes.isEntityType(source)) continue;
            List<String> links = new ArrayList<>();
            for (Field f : declaredFields(source)) {
                SingularAttribute<?, ?> attr = singular(et, f.getName());
                if (attr != null && attr.getPersistentAttributeType() == Attribute.PersistentAttributeType.MANY_TO_ONE
                        && attr.getJavaType().isAssignableFrom(target)) {
                    links.add(attr.getName());
                }
            }
            if (!links.isEmpty()) linksByEntity.put(source, links);
        }
        return linksByEntity;
    }

    /**
     * The row form by the fixed rule (formDesigner.md DS4.1, FD45 A; phase
     * D2a, item a7): the only form; else the one used most as row form by
     * Tables and FormRefs over all forms; ties and no use: the first by code.
     * Null without a form.
     */
    static String suggestedForm(AppConfig config, List<String> forms) {
        if (forms.isEmpty()) return null;
        if (forms.size() == 1) return forms.get(0);
        Map<String, Integer> uses = new HashMap<>();
        if (config != null) {
            for (DataForm f : config.getDataForms().values()) {
                for (DataFormElement e : f.getElements().values()) {
                    String rowForm = e.embedsForm() ? e.embeddedForm().getForm()
                            : e.getType() == DataFormElementType.GRID ? e.getDataFormRef() : null;
                    if (rowForm != null && forms.contains(rowForm)) uses.merge(rowForm, 1, Integer::sum);
                }
            }
        }
        List<String> sorted = new ArrayList<>(forms);
        sorted.sort(java.util.Comparator.<String>comparingInt(c -> -uses.getOrDefault(c, 0))
                .thenComparing(java.util.Comparator.naturalOrder()));
        return sorted.get(0);
    }

    /** True when a Table of {@code form} has the link {@code link} and rows of entity type {@code entityType}. */
    private static boolean hasTable(AppConfig config, DataForm form, String entityType, String link) {
        for (DataFormElement e : form.getElements().values()) {
            if (e.getType() != DataFormElementType.GRID || !link.equals(e.getParentReference())) continue;
            DataForm rows = e.getDataFormRef() == null ? null : config.getDataForms().get(e.getDataFormRef());
            EntityProvider provider = e.getEntityProviderRef() == null ? null
                    : config.getEntityProviders().get(e.getEntityProviderRef());
            if ((rows != null && entityType.equals(rows.getEntity()))
                    || (provider != null && entityType.equals(provider.getEntityType()))) return true;
        }
        return false;
    }

    /** The first plain fields of {@code source} (declaration order), not its id and not the link back. */
    private List<String> suggestedColumns(Class<?> source, String link) {
        EntityType<?> et = entityManager.getMetamodel().entity(source);
        List<String> out = new ArrayList<>();
        for (Field f : declaredFields(source)) {
            if (out.size() >= SUGGESTED_COLUMNS) break;
            SingularAttribute<?, ?> attr = singular(et, f.getName());
            if (attr == null || attr.isId() || attr.getName().equals(link)) continue;
            if (attr.getPersistentAttributeType() == Attribute.PersistentAttributeType.BASIC) out.add(attr.getName());
        }
        return out;
    }

    /** The fields of {@code c} and its superclasses, the superclasses' first, each in declaration order. */
    private static List<Field> declaredFields(Class<?> c) {
        List<Field> out = new ArrayList<>();
        if (c.getSuperclass() != null && c.getSuperclass() != Object.class) out.addAll(declaredFields(c.getSuperclass()));
        for (Field f : c.getDeclaredFields()) if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())) out.add(f);
        return out;
    }

    private static SingularAttribute<?, ?> singular(EntityType<?> et, String name) {
        try {
            return et.getSingularAttribute(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String lowerFirst(String s) {
        return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    /** A plain English plural for a code: address → addresses, category → categories, phone → phones. */
    static String plural(String word) {
        if (word.matches(".*[^aeiou]y")) return word.substring(0, word.length() - 1) + "ies";
        if (word.matches(".*(s|x|z|ch|sh)")) return word + "es";
        return word + "s";
    }

    /**
     * The entity type name of a class, from the {@link EntityTypeRegistry};
     * null when the class is not an entity type.
     */
    private String resolveEntityTypeName(Class<?> javaType) {
        return entityTypes.isEntityType(javaType) ? entityTypes.nameOf(javaType) : null;
    }

    /** The entity class of an entity type, from the {@link EntityTypeRegistry} (separation S2a2). */
    private Class<?> resolveClass(String entityType) {
        return entityTypes.classOf(entityType);
    }

    /**
     * Walks a dot-separated prefix path through the JPA metamodel to resolve
     * the target entity class. An empty or null prefix returns the root class.
     */
    private Class<?> walkPrefix(Class<?> rootClass, String prefix) {
        if (prefix == null || prefix.isBlank()) {
            return rootClass;
        }

        Class<?> current = rootClass;
        String[] segments = prefix.split("\\.");

        for (String segment : segments) {
            if (segment.isBlank()) continue;

            EntityType<?> metamodel = entityManager.getMetamodel().entity(current);
            SingularAttribute<?, ?> attr = metamodel.getSingularAttribute(segment);

            if (attr.getPersistentAttributeType() != Attribute.PersistentAttributeType.MANY_TO_ONE
                    && attr.getPersistentAttributeType() != Attribute.PersistentAttributeType.ONE_TO_ONE) {
                throw new IllegalArgumentException(
                        "Cannot navigate into non-entity attribute '" + segment
                                + "' on " + current.getSimpleName());
            }

            current = attr.getJavaType();
        }

        return current;
    }
}
