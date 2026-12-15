package com.sk.installer.detect;

/** The launcher families the installer can detect + inject into. */
public enum LauncherKind {
    VANILLA("Minecraft Launcher (.minecraft)", true),
    CURSEFORGE("CurseForge", true),
    MODRINTH("Modrinth", true),
    LUNAR("Lunar Client", false),
    BADLION("Badlion Client", false);

    public final String display;
    /** Whether the installer can actually drop mods in this launcher's mods folder. */
    public final boolean modCompatible;

    LauncherKind(String display, boolean modCompatible) {
        this.display = display;
        this.modCompatible = modCompatible;
    }
}
