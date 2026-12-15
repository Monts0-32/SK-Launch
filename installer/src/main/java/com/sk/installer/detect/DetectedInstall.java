package com.sk.installer.detect;

import java.nio.file.Path;

/** One detected launcher installation. */
public class DetectedInstall {
    public final LauncherKind kind;
    /** Where the mods would go (vanilla) or the profile folder. */
    public final Path modsDir;
    /** Human-readable name (e.g. "CurseForge: MyProfile 1.20.1"). */
    public final String label;

    public DetectedInstall(LauncherKind kind, Path modsDir, String label) {
        this.kind = kind;
        this.modsDir = modsDir;
        this.label = label;
    }
}
