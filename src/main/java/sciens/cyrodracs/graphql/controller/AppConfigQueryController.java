package sciens.cyrodracs.graphql.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;
import sciens.cyrodracs.appconfig.AppConfig;
import sciens.cyrodracs.appconfig.AppConfigStore;
import sciens.cyrodracs.appconfig.AppInfo;
import sciens.cyrodracs.appconfig.EntityTypeRegistry;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeRepository;

import java.util.Arrays;
import java.util.List;

@Controller
public class AppConfigQueryController {

    private final AppConfigStore store;
    private final AppConfigTypeRepository typeRepo;
    private final EntityTypeRegistry entityTypes;
    private final String appName;

    public AppConfigQueryController(AppConfigStore store, AppConfigTypeRepository typeRepo,
                                    EntityTypeRegistry entityTypes,
                                    @Value("${cyrodracs.app.name:cyrodracs}") String appName) {
        this.store = store;
        this.typeRepo = typeRepo;
        this.entityTypes = entityTypes;
        this.appName = appName;
    }

    /** The application's name (setting cyrodracs.app.name); the web app shows it as its title. */
    @QueryMapping
    public AppInfo appInfo() {
        return new AppInfo(appName);
    }

    /**
     * The entity type names of the application, alphabetical (R5-QB); the config editor's
     * entity drop-downs offer them (separation phase S2b).
     */
    @QueryMapping
    public List<String> entityTypeNames() {
        return entityTypes.names();
    }

    @QueryMapping
    public AppConfig appConfig() {
        return store.getAppConfig();
    }

    /** Problems in the live configuration (load problems and integrity checks). */
    @QueryMapping
    public List<sciens.cyrodracs.appconfig.ConfigIssue> configIssues() {
        return store.getIssues();
    }

    @QueryMapping
    public List<AppConfigTypeEntity> appConfigTypes() {
        return typeRepo.findAll();
    }

    /**
     * The constants of the enum class named by a type's {@code java_type}. A type that
     * is picked from a list but whose {@code java_type} is not an enum answers an empty
     * list (separation S2c: the entity type kinds store text, {@code java.lang.String};
     * their names come from {@link #entityTypeNames()}).
     */
    @QueryMapping
    public List<String> appConfigTypeEnumValues(@Argument String typeCode) {
        var type = typeRepo.findByCode(typeCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown type: " + typeCode));
        if (!type.isEnumType() || type.getJavaType() == null) {
            throw new IllegalArgumentException("Type " + typeCode + " is not an enum type");
        }
        try {
            Class<?> enumClass = Class.forName(type.getJavaType());
            if (!enumClass.isEnum()) {
                return List.of();
            }
            return Arrays.stream(enumClass.getEnumConstants())
                    .map(c -> ((Enum<?>) c).name())
                    .toList();
        } catch (ClassNotFoundException e) {
            throw new RuntimeException("Enum class not found: " + type.getJavaType(), e);
        }
    }
}
