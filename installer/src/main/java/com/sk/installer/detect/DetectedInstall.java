package com.sk.installer.detect;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

/** One detected launcher installation, including its Minecraft version if known. */
public class DetectedInstall {
    public final LauncherKind kind;
    public final Path modsDir;
    public final String label;
    /** Currently selected Minecraft version, or null if unknown. */
    public final String gameVersion;
    /** All installed Minecraft versions (only populated for VANILLA). */
    public final List<String> installedVersions;

    public DetectedInstall(LauncherKind kind, Path modsDir, String label) {
        this(kind, modsDir, label, null, Collections.emptyList());
    }

    public DetectedInstall(LauncherKind kind, Path modsDir, String label, String gameVersion) {
        this(kind, modsDir, label, gameVersion, Collections.emptyList());
    }

    public DetectedInstall(LauncherKind kind, Path modsDir, String label,
                           String gameVersion, List<String> installedVersions) {
        this.kind = kind;
        this.modsDir = modsDir;
        this.label = label;
        this.gameVersion = gameVersion;
        this.installedVersions = installedVersions != null
                ? Collections.unmodifiableList(installedVersions)
                : Collections.emptyList();
    }

    /** True if any of the installed versions matches {@code mcVersion}. */
    public boolean hasVersion(String mcVersion) {
        if (mcVersion == null) return true;
        if (mcVersion.equals(gameVersion)) return true;
        for (String v : installedVersions) if (mcVersion.equals(v)) return true;
        return false;
    }
}

