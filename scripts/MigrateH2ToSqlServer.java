import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.*;

/**
 * Non-destructive H2 -> Microsoft SQL Server Data Migration Utility.
 *
 * Reads ONLY from a temporary read-only copy of data/tagstudio.mv.db (never touches or locks original H2 file).
 * Connects to SQL Server via environment variables DB_URL, DB_USERNAME, DB_PASSWORD.
 * Preserves exact PKs (IDENTITY_INSERT), FKs, BCrypt password hashes, roles, statuses, timestamps, and audit logs.
 * Never logs password hashes, tokens, or database credentials.
 */
public class MigrateH2ToSqlServer {

    public static void main(String[] args) throws Exception {
        String sourceH2File = args.length > 0 ? args[0] : "data/tagstudio.mv.db";
        String dbUrl = System.getenv("DB_URL");
        String dbUser = System.getenv("DB_USERNAME");
        String dbPass = System.getenv("DB_PASSWORD");

        if (dbUrl == null || dbUrl.isBlank() || dbUser == null || dbUser.isBlank() || dbPass == null) {
            throw new IllegalStateException("DB_URL, DB_USERNAME, and DB_PASSWORD environment variables must be set.");
        }

        Path sourcePath = Path.of(sourceH2File);
        if (!Files.exists(sourcePath)) {
            throw new IllegalStateException("Original H2 database file not found: " + sourcePath.toAbsolutePath());
        }

        // Copy H2 database to temp file so the original data/tagstudio.mv.db is NEVER opened or modified
        Path tempDir = Files.createTempDirectory("tagstudio-h2-ro-");
        Path tempDbFile = tempDir.resolve("tagstudio-copy.mv.db");
        Files.copy(sourcePath, tempDbFile, StandardCopyOption.REPLACE_EXISTING);
        String h2Base = tempDir.resolve("tagstudio-copy").toAbsolutePath().toString();
        String h2Url = "jdbc:h2:file:" + h2Base + ";ACCESS_MODE_DATA=r;IFEXISTS=TRUE";

        System.out.println("[MIGRATE] Opened read-only scratch copy of H2 database (original file untouched).");

        try (Connection h2 = DriverManager.getConnection(h2Url, "sa", "");
             Connection sql = DriverManager.getConnection(dbUrl, dbUser, dbPass)) {

            sql.setAutoCommit(false);
            try {
                int usersMigrated = migrateUsers(h2, sql);
                int tokensMigrated = migrateVerificationTokens(h2, sql);
                int auditsMigrated = migrateAuditLogs(h2, sql);

                sql.commit();
                System.out.printf("[MIGRATE] Transaction committed successfully: users=%d, email_verification_tokens=%d, admin_audit_logs=%d%n",
                        usersMigrated, tokensMigrated, auditsMigrated);
            } catch (Exception e) {
                sql.rollback();
                System.err.println("[MIGRATE] Error during migration; transaction rolled back: " + e.getMessage());
                throw e;
            }
        } finally {
            Files.deleteIfExists(tempDbFile);
            Files.deleteIfExists(tempDir);
        }
    }

    private static int migrateUsers(Connection h2, Connection sql) throws SQLException {
        int count = 0;
        long maxId = 0;
        String select = "SELECT ID, FULL_NAME, EMAIL, PASSWORD_HASH, ROLE, ACCOUNT_STATUS, EMAIL_VERIFIED, CREATED_AT, UPDATED_AT, LAST_LOGIN FROM USERS ORDER BY ID";
        String insert = "INSERT INTO dbo.users (id, full_name, email, password_hash, role, account_status, email_verified, created_at, updated_at, last_login) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

        try (Statement st = sql.createStatement()) {
            st.execute("SET IDENTITY_INSERT dbo.users ON");
        }
        try (Statement h2St = h2.createStatement();
             ResultSet rs = h2St.executeQuery(select);
             PreparedStatement ps = sql.prepareStatement(insert)) {
            while (rs.next()) {
                long id = rs.getLong("ID");
                if (id > maxId) maxId = id;
                ps.setLong(1, id);
                ps.setNString(2, rs.getString("FULL_NAME"));
                ps.setNString(3, rs.getString("EMAIL"));
                ps.setNString(4, rs.getString("PASSWORD_HASH"));
                ps.setNString(5, rs.getString("ROLE"));
                ps.setNString(6, rs.getString("ACCOUNT_STATUS"));
                ps.setBoolean(7, rs.getBoolean("EMAIL_VERIFIED"));
                ps.setTimestamp(8, rs.getTimestamp("CREATED_AT"));
                ps.setTimestamp(9, rs.getTimestamp("UPDATED_AT"));
                ps.setTimestamp(10, rs.getTimestamp("LAST_LOGIN"));
                ps.executeUpdate();
                count++;
            }
        } finally {
            try (Statement st = sql.createStatement()) {
                st.execute("SET IDENTITY_INSERT dbo.users OFF");
            }
        }
        if (maxId > 0) {
            try (Statement st = sql.createStatement()) {
                st.execute("DBCC CHECKIDENT('dbo.users', RESEED, " + maxId + ")");
            }
        }
        return count;
    }

    private static int migrateVerificationTokens(Connection h2, Connection sql) throws SQLException {
        int count = 0;
        long maxId = 0;
        String select = "SELECT ID, USER_ID, TOKEN_HASH, EXPIRES_AT, USED_AT, CREATED_AT FROM EMAIL_VERIFICATION_TOKENS ORDER BY ID";
        String insert = "INSERT INTO dbo.email_verification_tokens (id, user_id, token_hash, expires_at, used_at, created_at) VALUES (?, ?, ?, ?, ?, ?)";

        try (Statement st = sql.createStatement()) {
            st.execute("SET IDENTITY_INSERT dbo.email_verification_tokens ON");
        }
        try (Statement h2St = h2.createStatement();
             ResultSet rs = h2St.executeQuery(select);
             PreparedStatement ps = sql.prepareStatement(insert)) {
            while (rs.next()) {
                long id = rs.getLong("ID");
                if (id > maxId) maxId = id;
                ps.setLong(1, id);
                ps.setLong(2, rs.getLong("USER_ID"));
                ps.setNString(3, rs.getString("TOKEN_HASH"));
                ps.setTimestamp(4, rs.getTimestamp("EXPIRES_AT"));
                ps.setTimestamp(5, rs.getTimestamp("USED_AT"));
                ps.setTimestamp(6, rs.getTimestamp("CREATED_AT"));
                ps.executeUpdate();
                count++;
            }
        } finally {
            try (Statement st = sql.createStatement()) {
                st.execute("SET IDENTITY_INSERT dbo.email_verification_tokens OFF");
            }
        }
        if (maxId > 0) {
            try (Statement st = sql.createStatement()) {
                st.execute("DBCC CHECKIDENT('dbo.email_verification_tokens', RESEED, " + maxId + ")");
            }
        }
        return count;
    }

    private static int migrateAuditLogs(Connection h2, Connection sql) throws SQLException {
        int count = 0;
        long maxId = 0;
        String select = "SELECT ID, ADMINISTRATOR_ID, ADMINISTRATOR_EMAIL, ACTION, TARGET_USER_ID, TARGET_USER_EMAIL, DETAILS, CREATED_AT FROM ADMIN_AUDIT_LOGS ORDER BY ID";
        String insert = "INSERT INTO dbo.admin_audit_logs (id, administrator_id, administrator_email, action, target_user_id, target_user_email, details, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";

        try (Statement st = sql.createStatement()) {
            st.execute("SET IDENTITY_INSERT dbo.admin_audit_logs ON");
        }
        try (Statement h2St = h2.createStatement();
             ResultSet rs = h2St.executeQuery(select);
             PreparedStatement ps = sql.prepareStatement(insert)) {
            while (rs.next()) {
                long id = rs.getLong("ID");
                if (id > maxId) maxId = id;
                ps.setLong(1, id);
                ps.setLong(2, rs.getLong("ADMINISTRATOR_ID"));
                ps.setNString(3, rs.getString("ADMINISTRATOR_EMAIL"));
                ps.setNString(4, rs.getString("ACTION"));
                Object targetId = rs.getObject("TARGET_USER_ID");
                if (targetId == null) {
                    ps.setNull(5, Types.BIGINT);
                } else {
                    ps.setLong(5, ((Number) targetId).longValue());
                }
                ps.setNString(6, rs.getString("TARGET_USER_EMAIL"));
                ps.setNString(7, rs.getString("DETAILS"));
                ps.setTimestamp(8, rs.getTimestamp("CREATED_AT"));
                ps.executeUpdate();
                count++;
            }
        } finally {
            try (Statement st = sql.createStatement()) {
                st.execute("SET IDENTITY_INSERT dbo.admin_audit_logs OFF");
            }
        }
        if (maxId > 0) {
            try (Statement st = sql.createStatement()) {
                st.execute("DBCC CHECKIDENT('dbo.admin_audit_logs', RESEED, " + maxId + ")");
            }
        }
        return count;
    }
}
