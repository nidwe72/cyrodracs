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
 * Compares the numbered migration scripts on the classpath with the ledger
 * table {@code db_migration} of a database (framework phase A0b; two folders
 * since separation phase S1, decisions D3, R5-Q1, R5-Q2, CQ, L1):
 * framework scripts {@code db/migrations/V<nnnn>__<name>.sql|.py} and
 * application scripts {@code db/migrations-app/A<nnnn>__<name>.sql|.py},
 * one number sequence across both folders. The scripts are applied by
 * {@code tools/apply-migrations.sh} (helper {@code tools/apply_migrations.py},
 * same rule), never by the backend itself.
 *
 * <p>Legacy rule: every script that existed before S1 keeps its ledger row
 * under its {@code V} name. For an {@code A} file with a number up to
 * {@link #LAST_LEGACY} the row {@code V<nnnn>} or {@code A<nnnn>} counts;
 * for every other file only the row with its own name.
 */
public final class MigrationLedger {

    /**
     * The highest script number before the move to two folders (S1). The
     * runner {@code tools/apply_migrations.py} reads this line;
     * {@code MigrationsAppliedTest} ties the two together. Never change it.
     */
    public static final int LAST_LEGACY = 66;

    static final Pattern FILE = Pattern.compile("([VA])(\\d{4})__([A-Za-z0-9_]+)\\.(sql|py)");

    /** The two script folders on the classpath and the letter their files carry. */
    static final Map<String, String> FOLDERS = Map.of("db/migrations", "V", "db/migrations-app", "A");

    /**
     * One script found on the classpath.
     *
     * @param version its file's own name part, e.g. {@code A0017}
     * @param number  the number, unique across both folders
     * @param folder  {@code db/migrations} or {@code db/migrations-app}
     */
    public record Script(String version, int number, String name, String folder, String sha256) {

        public String file() {
            return version + "__" + name;
        }

        /** The ledger names that count as this script's row (legacy rule). */
        public List<String> ledgerNames() {
            return version.startsWith("A") && number <= LAST_LEGACY
                    ? List.of(version, "V" + version.substring(1))
                    : List.of(version);
        }
    }

    private MigrationLedger() {}

    /**
     * The scripts on the classpath, by number (number order). Throws when a
     * file's letter does not match its folder or a number is found twice
     * (for example a stale {@code V} file in {@code target/classes} after a
     * move without {@code ./mvnw clean}).
     */
    public static Map<Integer, Script> scripts() {
        Map<Integer, Script> out = new TreeMap<>();
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        try {
            for (Map.Entry<String, String> folder : new TreeMap<>(FOLDERS).entrySet()) {
                for (Resource r : resolver.getResources("classpath*:" + folder.getKey() + "/*__*")) {
                    Matcher m = FILE.matcher(r.getFilename() == null ? "" : r.getFilename());
                    if (!m.matches()) continue;
                    if (!m.group(1).equals(folder.getValue())) {
                        throw new IllegalStateException(folder.getKey() + "/" + r.getFilename()
                                + ": only " + folder.getValue() + " scripts belong in this folder");
                    }
                    int number = Integer.parseInt(m.group(2));
                    Script s;
                    try (InputStream in = r.getInputStream()) {
                        s = new Script(m.group(1) + m.group(2), number, m.group(3), folder.getKey(),
                                sha256(in.readAllBytes()));
                    }
                    Script before = out.putIfAbsent(number, s);
                    if (before != null) {
                        throw new IllegalStateException("migration number " + m.group(2) + " found twice: "
                                + before.folder() + "/" + before.file() + " and " + s.folder() + "/" + s.file()
                                + " (stale build output? run ./mvnw clean)");
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    /**
     * Differences between the scripts and the ledger of the database behind
     * {@code conn}: "pending", "changed after it was applied", "has two ledger
     * rows" and "in the ledger but not in the folder". Empty when the database
     * is up to date.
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
        Map<String, String[]> unclaimed = new TreeMap<>(ledger);
        for (Script s : scripts().values()) {
            List<String> hits = s.ledgerNames().stream().filter(ledger::containsKey).toList();
            if (hits.size() > 1) out.add(s.file() + " has two ledger rows " + hits);
            else if (hits.isEmpty()) out.add(s.file() + " is pending");
            else if (!ledger.get(hits.get(0))[1].equals(s.sha256())) out.add(s.file() + " was changed after it was applied");
            hits.forEach(unclaimed::remove);
        }
        unclaimed.forEach((v, row) -> out.add(v + "__" + row[0] + " is in the ledger but not in the folder"));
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
