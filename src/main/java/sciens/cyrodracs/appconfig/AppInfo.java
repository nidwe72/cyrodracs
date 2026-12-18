package sciens.cyrodracs.appconfig;

/**
 * Facts about the running application, served by the GraphQL query
 * {@code appInfo}. {@code name} comes from the setting
 * {@code cyrodracs.app.name} (default {@code cyrodracs}); the web app shows
 * it in its app bar and browser tab.
 */
public record AppInfo(String name) {}
