package sciens.cyrodracs.migration;

import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compares the numbered migration scripts ({@code db/migrations/V<nnnn>__<name>.sql|.py}
 * on the classpath) with the ledger table {@code db_migration} of a database
 * (framework phase A0b). The scripts are applied by
 * {@code tools/apply-migrations.sh}, never by the backend itself.
 */
public final class MigrationLedger {

    static final Pattern FILE = Pattern.compile("(V\\d{4})__([A-Za-z0-9_]+)\\.(sql|py)");

    /** One script found on the classpath. */
    public record Script(String version, String name, String sha256) {}

    private MigrationLedger() {}

    /** The scripts on the classpath, by version. */
    public static Map<String, Script> scripts() {
        Map<String, Script> out = new TreeMap<>();
        try {
            for (Resource r : new PathMatchingResourcePatternResolver().getResources("classpath*:db/migrations/V*__*")) {
                Matcher m = FILE.matcher(r.getFilename() == null ? "" : r.getFilename());
                if (!m.matches()) continue;
                try (InputStream in = r.getInputStream()) {
                    out.put(m.group(1), new Script(m.group(1), m.group(2), sha256(in.readAllBytes())));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    /**
     * Differences between the scripts and the ledger of the database behind
     * {@code conn}: "pending", "changed after it was applied" and "in the ledger
     * but not in the folder". Empty when the database is up to date.
     */
    public static List<String> problems(Connection conn) throws SQLException {
        Map<String, String[]> ledger = new TreeMap<>();
        try (Statement st = conn.createStatement()) {
            try (ResultSet t = st.executeQuery(
                    "SELECT count(*) FROM sqlite_master WHERE type = 'table' AND name = 'db_migration'")) {
                t.next();
                if (t.getInt(1) == 0) return List.of("no ledger table db_migration (run tools/apply-migrations.sh)");
            }
            try (ResultSet rs = st.executeQuery("SELECT version, name, sha256 FROM db_migration")) {
                while (rs.next()) ledger.put(rs.getString(1), new String[]{rs.getString(2), rs.getString(3)});
            }
        }
        List<String> out = new ArrayList<>();
        for (Script s : scripts().values()) {
            String[] row = ledger.remove(s.version());
            if (row == null) out.add(s.version() + "__" + s.name() + " is pending");
            else if (!row[1].equals(s.sha256())) out.add(s.version() + "__" + s.name() + " was changed after it was applied");
        }
        ledger.forEach((v, row) -> out.add(v + "__" + row[0] + " is in the ledger but not in the folder"));
        return out;
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
