package sciens.cyrodracs.appconfig;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.EntityType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The application's entity types, found in the JPA metamodel instead of
 * listed by hand (separation decision T1 of 2026-12-14, phase S2a1).
 *
 * <p>The setting {@code cyrodracs.app.model-package} names the app's model
 * package; every JPA entity in it or in a sub-package is an entity type.
 * Its stored name is derived from the class name ({@link #nameFor(String)}),
 * so the names stored in the configuration stay as they are (Q1 of
 * 2026-12-14). Framework entities outside the package (configuration
 * storage, users) are not entity types.
 *
 * <p>Since S2a2 the framework code finds entity classes only here, never by
 * class name. Since S2c the configuration stores entity type names as text
 * (the enum that listed them is gone); this registry checks them when the
 * configuration is loaded ({@code UNKNOWN_ENTITY_TYPE}) and before a name is
 * written ({@link #requireKnown(String)}).
 */
@Component
public class EntityTypeRegistry {

    private final String modelPackage;
    /** name → class, sorted by name (R5-QB: the editor lists them alphabetically). */
    private final Map<String, Class<?>> classByName;
    private final Map<Class<?>, String> nameByClass;

    public EntityTypeRegistry(EntityManagerFactory entityManagerFactory,
                              @Value("${cyrodracs.app.model-package}") String modelPackage) {
        if (modelPackage == null || modelPackage.isBlank()) {
            throw new IllegalStateException(
                    "Setting cyrodracs.app.model-package is empty: it must name the application's model package");
        }
        this.modelPackage = modelPackage.trim();
        Map<String, Class<?>> byName = new TreeMap<>();
        Map<Class<?>, String> byClass = new LinkedHashMap<>();
        for (EntityType<?> entity : entityManagerFactory.getMetamodel().getEntities()) {
            Class<?> type = entity.getJavaType();
            if (type == null || !inModelPackage(type)) {
                continue;
            }
            String name = nameFor(type.getSimpleName());
            Class<?> previous = byName.putIfAbsent(name, type);
            if (previous != null) {
                throw new IllegalStateException("Two entity classes have the entity type name " + name + ": "
                        + previous.getName() + " and " + type.getName());
            }
            byClass.put(type, name);
        }
        if (byName.isEmpty()) {
            throw new IllegalStateException("No JPA entities found in cyrodracs.app.model-package = "
                    + this.modelPackage);
        }
        this.classByName = Collections.unmodifiableMap(byName);
        this.nameByClass = Collections.unmodifiableMap(byClass);
    }

    /**
     * Entity type name of a class name: upper case, with an underscore
     * between a lower-case letter or digit and an upper-case letter, and
     * between a letter and a digit
     * ({@code Book2Author} → {@code BOOK_2_AUTHOR}, {@code BookAuthor} → {@code BOOK_AUTHOR}).
     */
    public static String nameFor(String simpleClassName) {
        StringBuilder out = new StringBuilder(simpleClassName.length() + 8);
        for (int i = 0; i < simpleClassName.length(); i++) {
            char c = simpleClassName.charAt(i);
            if (i > 0) {
                char p = simpleClassName.charAt(i - 1);
                boolean toUpper = Character.isUpperCase(c)
                        && (Character.isLowerCase(p) || Character.isDigit(p));
                boolean toDigit = Character.isDigit(c) && Character.isLetter(p);
                if (toUpper || toDigit) {
                    out.append('_');
                }
            }
            out.append(Character.toUpperCase(c));
        }
        return out.toString();
    }

    /** The setting {@code cyrodracs.app.model-package}. */
    public String modelPackage() {
        return modelPackage;
    }

    /**
     * The class loader of the model classes (S3a): stored formulas are
     * compiled with it and their types looked up through it, so they see the
     * same app classes as JPA (with devtools the restart loader, not the
     * loader of the framework classes).
     */
    public ClassLoader modelClassLoader() {
        return classByName.values().iterator().next().getClassLoader();
    }

    /** All entity type names, sorted alphabetically. */
    public List<String> names() {
        return List.copyOf(classByName.keySet());
    }

    public boolean contains(String name) {
        return name != null && classByName.containsKey(name);
    }

    /** True when the class is one of the entity types. */
    public boolean isEntityType(Class<?> type) {
        return type != null && nameByClass.containsKey(type);
    }

    /** The entity class of a name; fails with {@link UnknownEntityTypeException} for an unknown name. */
    public Class<?> classOf(String name) {
        Class<?> type = name == null ? null : classByName.get(name);
        if (type == null) {
            throw new UnknownEntityTypeException(name, modelPackage);
        }
        return type;
    }

    /** The name itself; fails with {@link UnknownEntityTypeException} when it is not an entity type. */
    public String requireKnown(String name) {
        classOf(name);
        return name;
    }

    /** The entity type name of a class; fails for a class that is not an entity type. */
    public String nameOf(Class<?> type) {
        String name = type == null ? null : nameByClass.get(type);
        if (name == null) {
            throw new IllegalArgumentException("Not an entity type of " + modelPackage + ": "
                    + (type == null ? "null" : type.getName()));
        }
        return name;
    }

    private boolean inModelPackage(Class<?> type) {
        String pkg = type.getPackageName();
        return pkg.equals(modelPackage) || pkg.startsWith(modelPackage + ".");
    }

    /** A name that is not one of the application's entity types (a bad input, not a server fault). */
    public static class UnknownEntityTypeException extends IllegalArgumentException {
        public UnknownEntityTypeException(String name, String modelPackage) {
            super("Unknown entity type '" + name + "': no entity of " + modelPackage + " has this name");
        }
    }
}
