package sciens.cyrodracs.migration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * Logs a warning at startup when the database lags behind the migration
 * scripts (framework phase A0b). It never applies anything: that is
 * {@code tools/apply-migrations.sh}.
 */
@Component
public class MigrationStartupCheck {

    private static final Logger log = LoggerFactory.getLogger(MigrationStartupCheck.class);

    private final DataSource dataSource;

    public MigrationStartupCheck(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void check() {
        try (Connection c = dataSource.getConnection()) {
            List<String> problems = MigrationLedger.problems(c);
            if (problems.isEmpty()) {
                log.info("Database migrations: up to date ({} scripts)", MigrationLedger.scripts().size());
            } else {
                log.warn("Database migrations: the database lags behind the scripts; run tools/apply-migrations.sh: {}", problems);
            }
        } catch (SQLException | IllegalStateException e) {
            log.warn("Database migrations: could not compare the scripts with the ledger: {}", e.getMessage());
        }
    }
}
