package cyrodracs.testkit;

import org.junit.jupiter.api.extension.ExtendWith;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a UI-test class. One browser context and page per class, shared by
 * its tests in a fixed order; trace and screenshot kept only for failed
 * tests (testing.md T8). Test methods and constructors can take a
 * {@link com.microsoft.playwright.Page} parameter.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ExtendWith(UiTestExtension.class)
public @interface UiTest {
}
