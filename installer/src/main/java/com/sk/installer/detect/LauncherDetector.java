package com.sk.installer.detect;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Scans well-known install locations for each supported launcher.
 * Returns a {@link DetectedInstall} per detected profile/instance.
 *
 * Note: Lunar Client and Badlion Client are utility clients with no
 * Fabric/Forge mod folder; they show up as detected but flagged
 * {@code modCompatible=false} so the CLI can warn the user.
 */
public final class LauncherDetector {

    private final Path home = Path.of(System.getProperty("user.home"));
    private final String appData = env("APPDATA", home.resolve("AppData/Roaming").toString());
    private final String localAppData = env("LOCALAPPDATA", home.resolve("AppData/Local").toString());

    public List<DetectedInstall> detectAll() {
        List<DetectedInstall> out = new ArrayList<>();
        out.addAll(detectVanilla());
        out.addAll(detectCurseForge());
        out.addAll(detectModrinth());
        out.addAll(detectLunar());
        out.addAll(detectBadlion());
        return out;
    }

    // ---- Minecraft launcher (.minecraft) ----

    private List<DetectedInstall> detectVanilla() {
        List<DetectedInstall> out = new ArrayList<>();
        // Legacy launcher installs to %APPDATA%\.minecraft.
        Path mc = Path.of(appData, ".minecraft");
        if (Files.isDirectory(mc)) {
            out.add(new DetectedInstall(LauncherKind.VANILLA, mc.resolve("mods"),
                    "Minecraft Launcher (.minecraft)"));
        }
        // Modern launcher (Microsoft Store) installs to
        // %LOCALAPPDATA%\Packages\Microsoft.4297127A2FCB5F8_*\LocalCache\Roaming\.minecraft
        // The package suffix varies, so we glob for it.
        Path packages = Path.of(localAppData, "Packages");
        if (Files.isDirectory(packages)) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(packages, "Microsoft.4297127A2FCB5F8*")) {
                for (Path pkg : ds) {
                    Path modern = pkg.resolve("LocalCache").resolve("Roaming").resolve(".minecraft");
                    if (Files.isDirectory(modern)) {
                        out.add(new DetectedInstall(LauncherKind.VANILLA, modern.resolve("mods"),
                                "Minecraft Launcher (Microsoft Store)"));
                    }
                }
            } catch (IOException ignored) {}
        }
        return out;
    }

    // ---- CurseForge ----

    private List<DetectedInstall> detectCurseForge() {
        List<DetectedInstall> out = new ArrayList<>();
        Path cf = Path.of(appData, "curseforge", "minecraft", "Instances");
        if (!Files.isDirectory(cf)) return out;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(cf)) {
            for (Path instance : ds) {
                if (!Files.isDirectory(instance)) continue;
                String mcVer = readVersion(instance.resolve("instance.json"));
                out.add(new DetectedInstall(LauncherKind.CURSEFORGE, instance.resolve("mods"),
                        "CurseForge: " + instance.getFileName() + (mcVer != null ? " (" + mcVer + ")" : "")));
            }
        } catch (IOException ignored) {}
        return out;
    }

    // ---- Modrinth ----
    // Modrinth's current install layout uses ModrinthApp/profiles/ under
    // %APPDATA%. Older versions used com.modrinth.theseus/profiles/.

    private List<DetectedInstall> detectModrinth() {
        List<DetectedInstall> out = new ArrayList<>();
        Path[] roots = new Path[] {
                Path.of(appData, "ModrinthApp", "profiles"),
                Path.of(appData, "com.modrinth.theseus", "profiles"),
                Path.of(localAppData, "ModrinthApp", "profiles"),
                Path.of(localAppData, "com.modrinth.theseus", "profiles"),
        };
        for (Path root : roots) {
            if (!Files.isDirectory(root)) continue;
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(root)) {
                for (Path profile : ds) {
                    if (!Files.isDirectory(profile)) continue;
                    String mcVer = readVersion(profile.resolve("profile.json"));
                    out.add(new DetectedInstall(LauncherKind.MODRINTH, profile.resolve("mods"),
                            "Modrinth: " + profile.getFileName() + (mcVer != null ? " (" + mcVer + ")" : "")));
                }
            } catch (IOException ignored) {}
        }
        return out;
    }

    // ---- Lunar Client (utility client, NOT compatible) ----

    private List<DetectedInstall> detectLunar() {
        Path lunar = Path.of(localAppData, "Programs", "lunarclient");
        if (!Files.isDirectory(lunar)) {
            lunar = Path.of(appData, ".lunarclient");
        }
        if (Files.isDirectory(lunar)) {
            return List.of(new DetectedInstall(LauncherKind.LUNAR, null,
                    "Lunar Client (no Fabric mod folder)"));
        }
        return List.of();
    }

    // ---- Badlion Client (utility client, NOT compatible) ----

    private List<DetectedInstall> detectBadlion() {
        Path badlion = Path.of(localAppData, "Badlion Client");
        if (Files.isDirectory(badlion)) {
            return List.of(new DetectedInstall(LauncherKind.BADLION, null,
                    "Badlion Client (no Fabric mod folder)"));
        }
        return List.of();
    }

    // ---- helpers ----

    private static String env(String key, String fallback) {
        String v = System.getenv(key);
        return v != null && !v.isEmpty() ? v : fallback;
    }

    private static String readVersion(Path json) {
        if (json == null || !Files.exists(json)) return null;
        try {
            String text = Files.readString(json);
            // Try both "gameVersion" (CurseForge) and "mc_version" (Modrinth).
            for (String key : new String[]{"\"gameVersion\"", "\"mc_version\""}) {
                int i = text.indexOf(key);
                if (i < 0) continue;
                int colon = text.indexOf(':', i);
                int q1   = text.indexOf('"', colon + 1);
                int q2   = text.indexOf('"', q1 + 1);
                if (q1 < 0 || q2 < 0) continue;
                return text.substring(q1 + 1, q2);
            }
            return null;
        } catch (IOException ignored) { return null; }
    }
}
