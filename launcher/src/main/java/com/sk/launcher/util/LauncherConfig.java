package com.sk.launcher.util;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Per-user config stored in {@code ~/.sk-launch/config.json}.
 * Holds the Microsoft OAuth client id (which you must register yourself),
 * the manifest URL, and the game install directory.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class LauncherConfig {

    @JsonProperty("azureClientId")
    private String azureClientId = "";

    @JsonProperty("manifestUrl")
    private String manifestUrl = "";

    @JsonProperty("manifestPath")
    private String manifestPath = "";

    @JsonProperty("gameDir")
    private String gameDir = "";

    @JsonProperty("jvmArgs")
    private String jvmArgs = "-Xmx4G -Xms2G";

    public String getAzureClientId() { return azureClientId; }
    public void setAzureClientId(String s) { this.azureClientId = s; }

    public String getManifestUrl() { return manifestUrl; }
    public void setManifestUrl(String s) { this.manifestUrl = s; }

    public String getManifestPath() { return manifestPath; }
    public void setManifestPath(String s) { this.manifestPath = s; }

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
}
