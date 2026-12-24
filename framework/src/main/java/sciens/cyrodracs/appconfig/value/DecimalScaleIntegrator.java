package sciens.cyrodracs.appconfig.value;

import org.hibernate.boot.Metadata;
import org.hibernate.boot.spi.BootstrapContext;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.PostLoadEvent;
import org.hibernate.event.spi.PostLoadEventListener;
import org.hibernate.persister.entity.EntityPersister;
import org.hibernate.property.access.spi.PropertyAccess;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A decimal keeps its column's scale when it is loaded (`dataForms.md`
 * DF2, FB7). SQLite has no exact decimal type: a {@code numeric(38,2)}
 * column stores 12.50 as the number 12.5, and Hibernate reads it back as
 * {@code BigDecimal} 12.5. After a record is loaded, every
 * {@code BigDecimal} attribute gets its column's scale back
 * ({@code @Column(scale)}, else Hibernate's default 2, the scale of the
 * column Hibernate's DDL writes)
 * (12.5 → 12.50, 9 → 9.00), so forms, lists and label templates all show
 * 12.50. Only padded, never rounded: a value with more digits than its
 * column (written past the framework) stays as it is. The record does not
 * become dirty: Hibernate compares decimals with {@code compareTo}.
 *
 * <p>Registered for every application on the framework through
 * {@code META-INF/services/org.hibernate.integrator.spi.Integrator}.
 */
public class DecimalScaleIntegrator implements org.hibernate.integrator.spi.Integrator {

    @Override
    public void integrate(Metadata metadata, BootstrapContext bootstrapContext,
                          SessionFactoryImplementor sessionFactory) {
        sessionFactory.getServiceRegistry().requireService(EventListenerRegistry.class)
                .appendListeners(EventType.POST_LOAD, new ScaleOnLoad());
    }

    /** One decimal attribute: how to read and write it, and its column's scale. */
    record ScaledAttribute(PropertyAccess access, int scale) {}

    static final class ScaleOnLoad implements PostLoadEventListener {

        private final Map<EntityPersister, List<ScaledAttribute>> attributes = new ConcurrentHashMap<>();

        @Override
        public void onPostLoad(PostLoadEvent event) {
            Object entity = event.getEntity();
            if (entity == null || event.getPersister() == null) return;
            for (ScaledAttribute a : attributes.computeIfAbsent(event.getPersister(), ScaleOnLoad::scaled)) {
                Object value = a.access().getGetter().get(entity);
                if (value instanceof BigDecimal decimal) {
                    BigDecimal padded = withScale(decimal, a.scale());
                    if (padded != decimal) a.access().getSetter().set(entity, padded);
                }
            }
        }

        private static List<ScaledAttribute> scaled(EntityPersister persister) {
            List<ScaledAttribute> result = new ArrayList<>();
            persister.forEachAttributeMapping(mapping -> {
                if (mapping.isPluralAttributeMapping()) return;
                List<Integer> scales = new ArrayList<>();
                List<Class<?>> types = new ArrayList<>();
                mapping.forEachSelectable((i, s) -> {
                    scales.add(s.getScale());
                    types.add(s.getJdbcMapping().getMappedJavaType().getJavaTypeClass());
                });
                if (scales.size() != 1 || types.get(0) != BigDecimal.class) return;
                // No scale in the mapping (@Column without scale): Hibernate's
                // default, the one its DDL writes (numeric(38,2))
                int scale = scales.get(0) != null ? scales.get(0) : org.hibernate.engine.jdbc.Size.DEFAULT_SCALE;
                if (scale > 0) result.add(new ScaledAttribute(mapping.getPropertyAccess(), scale));
            });
            return List.copyOf(result);
        }
    }

    /**
     * {@code value} with at least {@code scale} digits after the point:
     * trailing zeros are added, never digits removed. The same instance when
     * nothing changes.
     */
    public static BigDecimal withScale(BigDecimal value, int scale) {
        if (value.scale() == scale) return value;
        if (value.scale() < scale) return value.setScale(scale);
        BigDecimal stripped = value.stripTrailingZeros();
        if (stripped.scale() <= scale) return stripped.setScale(scale);
        return value;
    }
}
