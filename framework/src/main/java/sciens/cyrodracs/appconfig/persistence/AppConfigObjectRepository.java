package sciens.cyrodracs.appconfig.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface AppConfigObjectRepository extends JpaRepository<AppConfigObjectEntity, Long> {

    List<AppConfigObjectEntity> findByParentObject(AppConfigObjectEntity parent);

    /** Rows with a position; fails on a database without the column (before V0069; the seeder's start check). */
    @Query("select count(o) from AppConfigObjectEntity o where o.position is not null")
    long countPositioned();
}
