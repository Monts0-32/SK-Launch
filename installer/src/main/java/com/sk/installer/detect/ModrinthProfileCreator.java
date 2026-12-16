package com.sk.installer.detect;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

/**
 * Creates a new Modrinth profile. Tries to write into Modrinth's SQLite DB
 * (so it shows up immediately in the Modrinth app) and always writes the
 * matching {@code profile.json} file. If the DB write fails (Modrinth not
 * running, schema changed), the JSON still gets written and Modrinth picks
 * it up next time it starts.
 */
public final class ModrinthProfileCreator {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ModrinthProfileCreator() {}

    /**
     * @return a {@link Result} describing what was created and how confident
     *         we are that Modrinth will see it.
     */
    public static Result create(String name, String gameVersion, String loaderVersion)
            throws IOException {
        String id = UUID.randomUUID().toString();
        Path appData = Path.of(System.getenv("APPDATA"));
        Path profilesRoot = appData.resolve("ModrinthApp").resolve("profiles");
        Files.createDirectories(profilesRoot);
        Path profileDir = profilesRoot.resolve(id);
        Files.createDirectories(profileDir.resolve("mods"));

        // Write profile.json (always, even if DB write fails).
        writeProfileJson(profileDir, id, name, gameVersion, loaderVersion);

        // Try to insert into Modrinth's SQLite DB.
        String sqliteError = null;
        boolean dbWritten = false;
        Path db = ModrinthDbWriter.findDb();
        if (db != null) {
            try {
                ModrinthDbWriter.insertProfile(db, name, gameVersion, "fabric", loaderVersion);
                dbWritten = true;
            } catch (Exception ex) {
                sqliteError = ex.getMessage();
            }
        } else {
            sqliteError = "Modrinth app.db not found - install Modrinth once first.";
        }

        // Verify our row actually landed in SQLite (modrinth might've ignored us).
        boolean verified = false;
        if (dbWritten) {
            verified = ModrinthDbWriter.profileExists(db, id);
        }

        String suffix;
        if (verified) {
            suffix = "";
        } else if (dbWritten) {
            suffix = " [DB write claimed but row not visible - restart Modrinth]";
        } else if (sqliteError != null) {
            // Trim long error for the label
            String shortErr = sqliteError.length() > 60
                    ? sqliteError.substring(0, 60) + "..." : sqliteError;
            suffix = " [DB: " + shortErr + "]";
        } else {
            suffix = " [DB unavailable]";
        }

        DetectedInstall install = new DetectedInstall(
                LauncherKind.MODRINTH,
                profileDir.resolve("mods"),
                "Modrinth: " + name + " (" + gameVersion + ")" + suffix,
                gameVersion);

        return new Result(install, profileDir, dbWritten, verified, sqliteError);
    }

    public static final class Result {
        public final DetectedInstall install;
        public final Path profileDir;
        public final boolean dbWritten;
        public final boolean verified;
        public final String sqliteError;

        public Result(DetectedInstall install, Path profileDir, boolean dbWritten,
                     boolean verified, String sqliteError) {
            this.install = install;
            this.profileDir = profileDir;
            this.dbWritten = dbWritten;
            this.verified = verified;
            this.sqliteError = sqliteError;
        }
    }

    private static void writeProfileJson(Path profileDir, String id, String name,
                                          String gameVersion, String loaderVersion)
            throws IOException {
        ObjectNode profile = MAPPER.createObjectNode();
        profile.put("id", id);
        profile.put("name", name);
        profile.put("game_version", gameVersion);
        profile.put("loader", "fabric");
        profile.put("loader_version", loaderVersion);
        profile.put("created", Instant.now().toString());
        profile.put("icon_path", "");
        profile.put("notes", "Created by SK Mod Installer");
        profile.putArray("groups");
        profile.putArray("linked_projects");
        profile.putArray("associated_projects");
        MAPPER.writerWithDefaultPrettyPrinter()
                .writeValue(profileDir.resolve("profile.json").toFile(), profile);
    }
}
