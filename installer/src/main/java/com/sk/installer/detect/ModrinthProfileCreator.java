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

    public static DetectedInstall create(String name, String gameVersion, String loaderVersion)
            throws IOException {
        String id = UUID.randomUUID().toString();
        Path appData = Path.of(System.getenv("APPDATA"));
        Path profilesRoot = appData.resolve("ModrinthApp").resolve("profiles");
        Files.createDirectories(profilesRoot);
        Path profileDir = profilesRoot.resolve(id);
        Files.createDirectories(profileDir.resolve("mods"));

        // Write profile.json (always, even if DB write fails - Modrinth reads it
        // on first scan if the DB is missing this id).
        writeProfileJson(profileDir, id, name, gameVersion, loaderVersion);

        // Try to insert into SQLite. Non-fatal on failure.
        String sqliteError = null;
        Path db = ModrinthDbWriter.findDb();
        if (db != null) {
            try {
                ModrinthDbWriter.insertProfile(db, name, gameVersion, "fabric", loaderVersion);
            } catch (Exception ex) {
                sqliteError = ex.getMessage();
            }
        }

        return new DetectedInstall(
                LauncherKind.MODRINTH,
                profileDir.resolve("mods"),
                "Modrinth: " + name + " (" + gameVersion + ", new)" + (sqliteError != null ? " [DB unavailable]" : ""),
                gameVersion);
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
