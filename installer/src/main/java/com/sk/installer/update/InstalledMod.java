package com.sk.installer.update;

import java.nio.file.Path;

/** One installed mod as seen by the installer. */
public class InstalledMod {
    /** Modrinth slug if known, else derived from the JAR's fabric.mod.json id. */
    public final String slug;
    public final String name;
    public final String installedVersion;
    /** Latest matching version from Modrinth, or null if not yet checked. */
    public String latestVersion;
    /** True when latestVersion != installedVersion (and latestVersion is known). */
    public boolean updateAvailable;

    public final Path jarFile;

    public InstalledMod(String slug, String name, String installedVersion,
                        Path jarFile) {
        this.slug = slug;
        this.name = name;
        this.installedVersion = installedVersion;
        this.jarFile = jarFile;
        this.latestVersion = installedVersion;
        this.updateAvailable = false;
    }
}
