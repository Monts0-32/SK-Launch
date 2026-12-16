package com.sk.installer.detect;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.UUID;

/**
 * Writes a new Modrinth profile directly into the Modrinth app's SQLite DB
 * (the app's source of truth). Falls back gracefully if the DB isn't there
 * or the schema has changed - the caller can then write the JSON file and
 * let Modrinth pick it up on its next start.
 */
public final class ModrinthDbWriter {

    private ModrinthDbWriter() {}

    /** Path to Modrinth's app.db on this system, or null if not found. */
    public static Path findDb() {
        String appData = System.getenv("APPDATA");
        if (appData == null) return null;
        Path[] candidates = new Path[] {
                Path.of(appData, "ModrinthApp", "app.db"),
                Path.of(appData, "com.modrinth.theseus", "app.db"),
        };
        for (Path p : candidates) {
            if (Files.isRegularFile(p)) return p;
        }
        return null;
    }

    /**
     * Inserts a profile record into Modrinth's profiles table. Schema is
     * inferred from the Modrinth App's code (theseus-core/src/db/models.rs).
     * If the schema has changed in a newer Modrinth version, this may fail
     * - the caller should fall back to writing the JSON file.
     *
     * @return the new profile id (UUID string) on success.
     */
    public static String insertProfile(Path dbPath, String name, String gameVersion,
                                       String loader, String loaderVersion)
            throws IOException {
        if (!Files.isRegularFile(dbPath)) {
            throw new IOException("Modrinth database not found at " + dbPath);
        }

        String id = UUID.randomUUID().toString();
        String created = Instant.now().toString();

        // Make sure Modrinth isn't running - it holds an exclusive lock on app.db.
        // (We can't detect this, but if it fails with SQLITE_BUSY the caller should warn the user.)

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + dbPath)) {
            // Try the modern schema first.
            String[] insertAttempts = new String[] {
                // Modern Modrinth (>=2024): 'path' column added, 'created' is integer epoch
                "INSERT INTO profiles (id, name, game_version, loader, loader_version, created, path) VALUES (?, ?, ?, ?, ?, ?, ?)",
                // Older: no path column
                "INSERT INTO profiles (id, name, game_version, loader, loader_version, created) VALUES (?, ?, ?, ?, ?, ?)",
            };
            Object[][] params = new Object[][] {
                {id, name, gameVersion, loader, loaderVersion, created, ""},
                {id, name, gameVersion, loader, loaderVersion, created},
            };

            java.sql.Statement probe = conn.createStatement();
            boolean hasPath = false;
            try {
                java.sql.ResultSet rs = probe.executeQuery(
                        "SELECT path FROM profiles LIMIT 1");
                hasPath = true;
                rs.close();
            } catch (Exception ignored) {
                hasPath = false;
            }
            probe.close();

            String sql = hasPath ? insertAttempts[0] : insertAttempts[1];
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                Object[] p = hasPath ? params[0] : params[1];
                for (int i = 0; i < p.length; i++) ps.setObject(i + 1, p[i]);
                ps.executeUpdate();
            }
        } catch (java.sql.SQLException e) {
            throw new IOException("Failed to insert profile into Modrinth DB: " + e.getMessage(), e);
        }
        return id;
    }
}
