package com.sk.installer.detect;

import java.nio.file.Path;

/** One detected launcher installation, including its Minecraft version if known. */
public class DetectedInstall {
    public final LauncherKind kind;
    public final Path modsDir;
    public final String label;
    /** Detected Minecraft version (e.g. "1.20.1"), or null if unknown. */
    public final String gameVersion;

    public DetectedInstall(LauncherKind kind, Path modsDir, String label) {
        this(kind, modsDir, label, null);
    }

    public DetectedInstall(LauncherKind kind, Path modsDir, String label, String gameVersion) {
        this.kind = kind;
        this.modsDir = modsDir;
        this.label = label;
        this.gameVersion = gameVersion;
    }
}
