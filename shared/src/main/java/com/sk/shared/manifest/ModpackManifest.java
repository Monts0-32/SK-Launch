package com.sk.shared.manifest;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * The single source of truth for what the launcher/installer installs.
 * Read from a {@code modpack.json} file by both tools.
 *
 * Example:
 * <pre>{@code
 * {
 *   "name": "SK Survival",
 *   "minecraftVersion": "1.20.1",
 *   "fabricLoader": "0.15.11",
 *   "serverAddress": "play.sk.example.com",
 *   "mods": [
 *     { "name": "Fabric API", "slug": "P7dR8mSH", "source": "modrinth", "required": true },
 *     { "name": "Lithium",    "slug": "gvQqUF3z", "source": "modrinth", "required": true }
 *   ]
 * }
 * }</pre>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ModpackManifest {

    @JsonProperty("name")
    private String name;

    @JsonProperty("minecraftVersion")
    private String minecraftVersion;

    @JsonProperty("fabricLoader")
    private String fabricLoader;

    @JsonProperty("serverAddress")
    private String serverAddress;

    @JsonProperty("mods")
    private List<ModEntry> mods;

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getMinecraftVersion() { return minecraftVersion; }
    public void setMinecraftVersion(String v) { this.minecraftVersion = v; }

    public String getFabricLoader() { return fabricLoader; }
    public void setFabricLoader(String v) { this.fabricLoader = v; }

    public String getServerAddress() { return serverAddress; }
    public void setServerAddress(String a) { this.serverAddress = a; }

    public List<ModEntry> getMods() { return mods; }
    public void setMods(List<ModEntry> mods) { this.mods = mods; }

    public List<ModEntry> getRequiredMods() {
        if (mods == null) return List.of();
        return mods.stream().filter(ModEntry::isRequired).toList();
    }

    /** All mods in the manifest, regardless of required flag. */
    public List<ModEntry> getAllMods() {
        if (mods == null) return List.of();
        return mods;
    }
}
