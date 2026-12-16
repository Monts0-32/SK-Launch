package com.sk.installer.detect;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Writes a new Modrinth profile directly into the Modrinth app's SQLite DB.
 * Introspects the actual {@code profiles} table schema at runtime so the
 * INSERT adapts to whatever column layout Modrinth is currently using.
 */
public final class ModrinthDbWriter {

    private ModrinthDbWriter() {}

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
     * Inserts a profile row into Modrinth's profiles table.
     * Adapts to the actual columns present - we only insert into columns we
     * know about and skip unknown ones.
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

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + dbPath)) {
            // Discover actual columns of the profiles table.
            List<String> cols = new ArrayList<>();
            DatabaseMetaData meta = conn.getMetaData();
            try (ResultSet rs = meta.getColumns(null, null, "profiles", null)) {
                while (rs.next()) {
                    cols.add(rs.getString("COLUMN_NAME").toLowerCase());
                }
            }
            if (cols.isEmpty()) {
                throw new IOException("No 'profiles' table found in Modrinth's app.db. "
                        + "Has Modrinth been run at least once on this machine?");
            }

            // Build the INSERT dynamically based on columns that actually exist.
            StringBuilder sql = new StringBuilder("INSERT INTO profiles (");
            StringBuilder placeholders = new StringBuilder("?");
            List<Object> params = new ArrayList<>();
            boolean first = true;
            for (String col : cols) {
                Object value = valueFor(col, id, name, gameVersion, loader, loaderVersion, created);
                if (value == null) continue;
                if (!first) { sql.append(", "); placeholders.append(", "); }
                sql.append(col);
                placeholders.append("?");
                params.add(value);
                first = false;
            }
            sql.append(") VALUES (").append(placeholders).append(")");

            try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
                for (int i = 0; i < params.size(); i++) ps.setObject(i + 1, params.get(i));
                ps.executeUpdate();
            }
        } catch (java.sql.SQLException e) {
            throw new IOException("Failed to insert profile into Modrinth DB: "
                    + e.getMessage() + " (SQLState=" + e.getSQLState() + ")", e);
        }
        return id;
    }

    /** Maps a known column name to the value we want to insert. */
    private static Object valueFor(String col, String id, String name, String mc,
                                    String loader, String loaderVersion, String created) {
        return switch (col.toLowerCase()) {
            case "id"              -> id;
            case "name"            -> name;
            case "game_version"    -> mc;
            case "loader"          -> loader;
            case "loader_version"  -> loaderVersion;
            case "created"         -> created;
            case "icon_path"       -> "";
            case "notes"           -> "Created by SK Mod Installer";
            // Skip columns we don't recognise - lets us survive schema changes.
            default                -> null;
        };
    }

    /**
     * Verifies a profile row exists in the profiles table by id.
     * Returns false if the DB is missing or the row isn't there.
     */
    public static boolean profileExists(Path dbPath, String id) {
        if (dbPath == null || !Files.isRegularFile(dbPath)) return false;
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + dbPath);
             var ps = conn.prepareStatement("SELECT 1 FROM profiles WHERE id = ?")) {
            ps.setString(1, id);
            try (var rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (Exception e) {
            return false;
        }
    }
}
