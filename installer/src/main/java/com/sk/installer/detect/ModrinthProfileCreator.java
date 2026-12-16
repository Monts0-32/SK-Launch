package com.sk.installer.detect;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

/**
 * Creates a new Modrinth profile (the JSON-based on-disk equivalent of clicking
 * "Create profile" in the Modrinth app UI). Used when no existing profile
 * already matches the manifest's Minecraft version + loader.
 *
 * Reference schema (from inspecting the ModrinthApp sqlite + JSON config):
 *   profiles/&lt;uuid&gt;/profile.json  -> { id, name, game_version, loader,
 *                                         loader_version, created, ..., groups[] }
 */
public final class ModrinthProfileCreator {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ModrinthProfileCreator() {}

    /**
     * Creates a Modrinth profile on disk and returns a DetectedInstall for it.
     *
     * @param name            Human-readable profile name (e.g. "SK Survival")
     * @param gameVersion     Minecraft version (e.g. "1.20.1")
     * @param loaderVersion   Fabric loader version (e.g. "0.15.11")
     * @return A {@link DetectedInstall} pointing at the new profile's mods/ folder.
     */
    public static DetectedInstall create(String name, String gameVersion, String loaderVersion)
            throws IOException {
        Path appData = Path.of(System.getenv("APPDATA"));
        Path profilesRoot = appData.resolve("ModrinthApp").resolve("profiles");
        Files.createDirectories(profilesRoot);

        String id = UUID.randomUUID().toString();
        Path profileDir = profilesRoot.resolve(id);
        Files.createDirectories(profileDir.resolve("mods"));

        ObjectNode profile = MAPPER.createObjectNode();
        profile.put("id", id);
        profile.put("name", name);
        profile.put("game_version", gameVersion);
        profile.put("loader", "fabric");
        profile.put("loader_version", loaderVersion);
        profile.put("created", Instant.now().toString());
        profile.put("icon_path", "");
        profile.put("notes", "Created by SK Mod Installer");
        // Modrinth stores a bunch of optional collections; include empty defaults
        // so the app doesn't reject the profile as malformed.
        profile.putArray("groups");
        profile.putArray("linked_projects");
        profile.putArray("associated_projects");

        MAPPER.writerWithDefaultPrettyPrinter()
                .writeValue(profileDir.resolve("profile.json").toFile(), profile);

        return new DetectedInstall(LauncherKind.MODRINTH, profileDir.resolve("mods"),
                "Modrinth: " + name + " (" + gameVersion + ", new)", gameVersion);
    }

    /**
     * Looks for an existing Modrinth profile matching {@code name} (case-insensitive)
     * and the given Minecraft version. Returns the profile directory if found.
     */
    public static Path findExisting(String name, String gameVersion) throws IOException {
        Path profilesRoot = Path.of(System.getenv("APPDATA"))
                .resolve("ModrinthApp").resolve("profiles");
        if (!Files.isDirectory(profilesRoot)) return null;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(profilesRoot)) {
            for (Path p : ds) {
                if (!Files.isDirectory(p)) continue;
                Path json = p.resolve("profile.json");
                if (!Files.exists(json)) continue;
                String text = Files.readString(json);
                if (!text.contains("\"game_version\" : \"" + gameVersion + "\"")
                        && !text.contains("\"game_version\":\"" + gameVersion + "\"")
                        && !text.contains("\"game_version\": \"" + gameVersion + "\"")) {
                    continue;
                }
                // Loose name match: if name is null, accept any matching version.
                if (name == null) return p;
                if (text.toLowerCase().contains("\"name\" : \"" + name.toLowerCase())
                        || text.toLowerCase().contains("\"name\":\"" + name.toLowerCase())) {
                    return p;
                }
            }
        }
        return null;
    }
}
