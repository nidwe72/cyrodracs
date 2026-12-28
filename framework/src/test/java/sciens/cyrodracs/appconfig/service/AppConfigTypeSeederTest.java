package sciens.cyrodracs.appconfig.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigTypeRepository;
import sciens.cyrodracs.metamodel.MetamodelConfiguration;
import org.junit.jupiter.api.BeforeEach;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AppConfigTypeSeederTest {

    @Mock AppConfigTypeRepository typeRepo;
    @Mock AppConfigObjectRepository objectRepo;

    AppConfigTypeSeeder seeder;

    @BeforeEach
    void setUp() {
        seeder = new AppConfigTypeSeeder(typeRepo, objectRepo, MetamodelConfiguration.frameworkRegistry());
    }

    @Test
    void seedsTypesAndRootObjectWhenTablesAreEmpty() {
        AtomicLong idSeq = new AtomicLong(1);
        when(typeRepo.findByCode(any())).thenReturn(Optional.empty());
        when(typeRepo.save(any())).thenAnswer(inv -> {
            AppConfigTypeEntity e = inv.getArgument(0);
            ReflectionTestUtils.setField(e, "id", idSeq.getAndIncrement());
            return e;
        });
        when(objectRepo.count()).thenReturn(0L);

        AppConfigTypeEntity appConfigTypeStub = new AppConfigTypeEntity();
        appConfigTypeStub.setCode("AppConfig");
        ReflectionTestUtils.setField(appConfigTypeStub, "id", 1L);
        when(typeRepo.findByCode("AppConfig")).thenReturn(Optional.of(appConfigTypeStub));

        seeder.seedIfNeeded();

        // Verify at least the core types were saved (many more than 4 now)
        verify(typeRepo, atLeast(10)).save(any(AppConfigTypeEntity.class));
        verify(objectRepo).save(any(AppConfigObjectEntity.class));
    }

    @Test
    void skipsRootObjectSeedingWhenObjectsAlreadyExist() {
        AtomicLong idSeq = new AtomicLong(1);
        when(typeRepo.findByCode(any())).thenReturn(Optional.empty());
        when(typeRepo.save(any())).thenAnswer(inv -> {
            AppConfigTypeEntity e = inv.getArgument(0);
            ReflectionTestUtils.setField(e, "id", idSeq.getAndIncrement());
            return e;
        });
        when(objectRepo.count()).thenReturn(3L);

        seeder.seedIfNeeded();

        verify(objectRepo, never()).save(any());
    }

    @Test
    void savedTypesHaveCorrectCodes() {
        AtomicLong idSeq = new AtomicLong(1);
        when(typeRepo.findByCode(any())).thenReturn(Optional.empty());
        when(typeRepo.save(any())).thenAnswer(inv -> {
            AppConfigTypeEntity e = inv.getArgument(0);
            ReflectionTestUtils.setField(e, "id", idSeq.getAndIncrement());
            return e;
        });
        when(objectRepo.count()).thenReturn(1L);

        seeder.seedIfNeeded();

        verify(typeRepo).save(argThat(t -> "AppConfig".equals(t.getCode())));
        verify(typeRepo).save(argThat(t -> "DataForm".equals(t.getCode()) && t.isCollection()));
        verify(typeRepo).save(argThat(t -> "DataFormElement".equals(t.getCode()) && t.isCollection()));
        verify(typeRepo).save(argThat(t -> "DataFormElementType".equals(t.getCode()) && t.isEnumType()));
        verify(typeRepo).save(argThat(t -> "Expression".equals(t.getCode()) && t.isCollection()));
        verify(typeRepo).save(argThat(t -> "FilterInjectable".equals(t.getCode()) || "FilterInjectableRef".equals(t.getCode())));
    }

    /**
     * Annotated kinds (metamodel.md MM7, S0-3): on a fresh database their rows
     * come from the descriptors, quirks of the old rows included.
     */
    @Test
    void freshDatabaseGetsTheTypeRowsOfAnnotatedKindsFromTheDescriptors() {
        AtomicLong idSeq = new AtomicLong(1);
        when(typeRepo.count()).thenReturn(0L);
        when(typeRepo.findByCode(any())).thenReturn(Optional.empty());
        when(typeRepo.save(any())).thenAnswer(inv -> {
            AppConfigTypeEntity e = inv.getArgument(0);
            ReflectionTestUtils.setField(e, "id", idSeq.getAndIncrement());
            return e;
        });
        when(objectRepo.count()).thenReturn(1L);

        seeder.seedIfNeeded();

        verify(typeRepo).save(argThat(t -> "EntityRenderer".equals(t.getCode()) && t.isCollection()
                && "AppConfig".equals(t.getParentType().getCode()) && "entityRenderers".equals(t.getFieldName())
                && "sciens.cyrodracs.appconfig.EntityRenderer".equals(t.getJavaType())));
        verify(typeRepo).save(argThat(t -> "EntityRendererEntityType".equals(t.getCode()) && t.isEnumType()
                && "java.lang.String".equals(t.getJavaType())));
        verify(typeRepo).save(argThat(t -> "EntityRendererSearchField".equals(t.getCode()) && t.isCollection()
                && "java.lang.String".equals(t.getJavaType())));
        verify(typeRepo).save(argThat(t -> "EntityRendererSortFieldDirection".equals(t.getCode())
                && "EntityRendererSortField".equals(t.getParentType().getCode()) && t.isEnumType()));
        verify(typeRepo).save(argThat(t -> "SortField".equals(t.getCode())
                && "EntityProvider".equals(t.getParentType().getCode())));
        verify(typeRepo).save(argThat(t -> "SortDirection".equals(t.getCode())
                && "SortField".equals(t.getParentType().getCode()) && "direction".equals(t.getFieldName())));
    }

    /** On a database that has type rows, annotated kinds are only checked: a missing row is not created. */
    @Test
    void existingDatabaseGetsNoTypeRowsOfAnnotatedKinds() {
        AtomicLong idSeq = new AtomicLong(1);
        when(typeRepo.count()).thenReturn(40L);
        when(typeRepo.findByCode(any())).thenReturn(Optional.empty());
        when(typeRepo.save(any())).thenAnswer(inv -> {
            AppConfigTypeEntity e = inv.getArgument(0);
            ReflectionTestUtils.setField(e, "id", idSeq.getAndIncrement());
            return e;
        });
        when(objectRepo.count()).thenReturn(1L);

        seeder.seedIfNeeded();

        verify(typeRepo, never()).save(argThat(t -> t.getCode().startsWith("EntityRenderer")
                && !"EntityRendererRef".equals(t.getCode())));
        verify(typeRepo, never()).save(argThat(t -> t.getCode().startsWith("Sort")));
        verify(typeRepo).save(argThat(t -> "EntityProvider".equals(t.getCode())));
        verify(typeRepo).findAll();
    }
}
