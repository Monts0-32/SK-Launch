package com.sk.launcher.util;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Per-user config stored in {@code ~/.sk-launch/config.json}.
 *
 * The Microsoft Azure client id is **not** stored here — it's baked into the
 * launcher at build time (see {@link #resolveAzureClientId()}). The end
 * player never has to know what Azure is.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class LauncherConfig {

    @JsonProperty("manifestUrl")
    private String manifestUrl = "";

    @JsonProperty("gameDir")
    private String gameDir = "";

    @JsonProperty("jvmArgs")
    private String jvmArgs = "-Xmx4G -Xms2G";

    public String getManifestUrl() { return manifestUrl; }
    public void setManifestUrl(String s) { this.manifestUrl = s; }

    public String getGameDir() { return gameDir; }
    public void setGameDir(String s) { this.gameDir = s; }

    public String getJvmArgs() { return jvmArgs; }
    public void setJvmArgs(String s) { this.jvmArgs = s; }

    // --- IO ---

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public static Path configFile() {
        return Path.of(System.getProperty("user.home"), ".sk-launch", "config.json");
    }

    public static Path defaultGameDir() {
        return Path.of(System.getProperty("user.home"), ".sk-launch", "game");
    }

    public static LauncherConfig load() throws IOException {
        Path f = configFile();
        if (!Files.exists(f)) {
            LauncherConfig c = new LauncherConfig();
            c.setGameDir(defaultGameDir().toString());
            c.save();
            return c;
        }
        return MAPPER.readValue(f.toFile(), LauncherConfig.class);
    }

    public void save() throws IOException {
        Path f = configFile();
        Files.createDirectories(f.getParent());
        MAPPER.writerWithDefaultPrettyPrinter().writeValue(f.toFile(), this);
    }

    /**
     * Resolves the Azure client id used for Microsoft auth. Priority:
     *   1. {@code -Dsk.azure.clientId=...} JVM arg (for devs)
     *   2. {@code /sk-config.json} baked into the launcher JAR by Maven
     *   3. Empty string → launcher shows a friendly setup message
     */
    public static String resolveAzureClientId() {
        String dev = System.getProperty("sk.azure.clientId", "");
        if (!dev.isEmpty()) return dev;

        try (InputStream in = LauncherConfig.class.getResourceAsStream("/sk-config.json")) {
            if (in == null) return "";
            JsonNode node = MAPPER.readTree(in);
            return node.path("azureClientId").asText("");
        } catch (Exception e) {
            return "";
        }
    }
}
