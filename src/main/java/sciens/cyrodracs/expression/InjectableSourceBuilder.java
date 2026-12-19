package sciens.cyrodracs.expression;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.InjectableBaseClass;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds compilable Java source for injectable expressions.
 * Single source of truth for the scaffold (package, imports, class declaration)
 * used by InjectableExecutor (runtime), CompileCheckService (validation) and
 * ExpressionTypeResolver (autocomplete).
 *
 * <p>The imports are the framework packages, {@code java.util} and
 * {@code java.time}, plus the application's model package from the setting
 * {@code cyrodracs.app.model-package} as a wildcard import, so expressions
 * name entities and their enums by simple name (separation decision T1,
 * phase S3a). The same imports are served to the expression editor
 * ({@link #importsDisplay()}, GraphQL {@code expressionImports}).
 *
 * <p>Expressions are compiled with the class loader of the model classes
 * ({@link #classLoader()}), which also sees the framework classes; with
 * devtools that is the restart loader, not the loader of this class.
 */
@Component
public class InjectableSourceBuilder {

    /** Package of the generated classes. */
    public static final String GENERATED_PACKAGE = "sciens.cyrodracs.expression.generated";

    /** Packages every expression imports, whatever the application. */
    private static final List<String> FRAMEWORK_IMPORTS = List.of(
            "sciens.cyrodracs.expression",
            "sciens.cyrodracs.appconfig");

    private static final List<String> JAVA_IMPORTS = List.of("java.util", "java.time");

    private final List<String> importedPackages;
    private final ClassLoader classLoader;
    private final String packageAndImports;
    private final String importsDisplay;
    private final int classScaffoldLines;
    private final int snippetScaffoldLines;

    /**
     * Framework imports only, compiled with this class's loader. For unit
     * tests that use no application class.
     */
    public InjectableSourceBuilder() {
        this(null, InjectableSourceBuilder.class.getClassLoader());
    }

    /** The Spring bean: imports the model package of the setting, compiles with the model classes' loader. */
    @Autowired
    public InjectableSourceBuilder(EntityTypeRegistry registry) {
        this(registry.modelPackage(), registry.modelClassLoader());
    }

    /**
     * @param modelPackage the application's model package, imported as a wildcard; {@code null} for none
     * @param classLoader  the parent loader for compiled expressions and the loader of the type lookup
     */
    public InjectableSourceBuilder(String modelPackage, ClassLoader classLoader) {
        List<String> packages = new ArrayList<>(FRAMEWORK_IMPORTS);
        if (modelPackage != null && !modelPackage.isBlank()) {
            packages.add(modelPackage.trim());
        }
        packages.addAll(JAVA_IMPORTS);
        this.importedPackages = List.copyOf(packages);
        this.classLoader = classLoader;

        StringBuilder imports = new StringBuilder();
        for (String pkg : importedPackages) {
            if (!imports.isEmpty()) {
                imports.append('\n');
            }
            imports.append("import ").append(pkg).append(".*;");
        }
        this.importsDisplay = imports.toString();
        this.packageAndImports = "package " + GENERATED_PACKAGE + ";\n\n" + importsDisplay + "\n\n";

        // Count the lines before the user's code from the actual scaffold, so
        // error line numbers stay right whatever the imports are.
        String classSource = buildClassSource("$Count", InjectableBaseClass.FILTER, "MARKER");
        this.classScaffoldLines = classSource.substring(0, classSource.indexOf("MARKER"))
                .split("\n", -1).length - 1;
        String snippetSource = buildSnippetSource("$Count", InjectableBaseClass.FILTER, "MARKER");
        this.snippetScaffoldLines = snippetSource.substring(0, snippetSource.indexOf("MARKER"))
                .split("\n", -1).length - 1;
    }

    /** The import statements shown in the editor (without package declaration), one per line. */
    public String importsDisplay() {
        return importsDisplay;
    }

    /** The wildcard-imported packages, in import order (without {@code java.lang}). */
    public List<String> importedPackages() {
        return importedPackages;
    }

    /** Parent class loader of compiled expressions; the type lookup uses it too. */
    public ClassLoader classLoader() {
        return classLoader;
    }

    /** Number of scaffold lines before user code in an INJECTABLE_CLASS source. */
    public int classScaffoldLines() {
        return classScaffoldLines;
    }

    /** Number of scaffold lines before user code in an INJECTABLE_SNIPPET source. */
    public int snippetScaffoldLines() {
        return snippetScaffoldLines;
    }

    /**
     * Builds the full compilable source for an INJECTABLE_CLASS expression.
     * The classBody is the user's code (full method(s) including @Override).
     */
    public String buildClassSource(String className, InjectableBaseClass baseClass,
                                   String classBody) {
        return packageAndImports
                + "public class " + className + " extends " + baseClass.getFqcn() + " {\n"
                + "    " + classBody + "\n"
                + "}\n";
    }

    /**
     * Builds the full compilable source for an INJECTABLE_SNIPPET expression.
     * The methodBody is the user's code (statements inside execute()).
     */
    public String buildSnippetSource(String className, InjectableBaseClass baseClass,
                                     String methodBody) {
        return packageAndImports
                + "public class " + className + " extends " + baseClass.getFqcn() + " {\n"
                + "    @Override\n"
                + "    public void execute() {\n"
                + "        " + methodBody + "\n"
                + "    }\n"
                + "}\n";
    }
}
