package sciens.cyrodracs.graphql;

import java.util.ArrayList;
import java.util.List;

/**
 * The constants of an enum that the API offers: every constant except those
 * marked {@link GraphQLInternal} (a constant whose feature is not in
 * production yet; {@code InjectableBaseClass.RENDERER} was one until its kind
 * {@code Injectable} joined the production registry, renderables.md phases
 * 1b-5 and 3-0). Used by the schema generator, the built-in enum lists and the
 * editor's enum values, so all three agree.
 */
public final class EnumConstants {

    private EnumConstants() {}

    /** The offered constants of {@code enumClass}, in declaration order. */
    public static List<Enum<?>> offered(Class<?> enumClass) {
        List<Enum<?>> out = new ArrayList<>();
        for (Object c : enumClass.getEnumConstants()) {
            Enum<?> constant = (Enum<?>) c;
            if (!isInternal(constant)) out.add(constant);
        }
        return out;
    }

    /** True when the constant is marked {@link GraphQLInternal}. */
    public static boolean isInternal(Enum<?> constant) {
        try {
            return constant.getDeclaringClass().getField(constant.name()).isAnnotationPresent(GraphQLInternal.class);
        } catch (NoSuchFieldException e) {
            return false;
        }
    }
}
