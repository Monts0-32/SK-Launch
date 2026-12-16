package com.sk.installer.detect;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Scans well-known install locations for each supported launcher.
 * Returns a {@link DetectedInstall} per detected profile/instance,
 * including the Minecraft version where it can be determined.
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
            String ver = detectVanillaVersion(mc);
            out.add(new DetectedInstall(LauncherKind.VANILLA, mc.resolve("mods"),
                    "Minecraft Launcher (.minecraft)" + (ver != null ? " " + ver : ""),
                    ver));
        }
        // Modern launcher (Microsoft Store) installs to
        // %LOCALAPPDATA%\Packages\Microsoft.4297127A2FCB5F8_*\LocalCache\Roaming\.minecraft
        Path packages = Path.of(localAppData, "Packages");
        if (Files.isDirectory(packages)) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(packages, "Microsoft.4297127A2FCB5F8*")) {
                for (Path pkg : ds) {
                    Path modern = pkg.resolve("LocalCache").resolve("Roaming").resolve(".minecraft");
                    if (Files.isDirectory(modern)) {
                        String ver = detectVanillaVersion(modern);
                        out.add(new DetectedInstall(LauncherKind.VANILLA, modern.resolve("mods"),
                                "Minecraft Launcher (Microsoft Store)" + (ver != null ? " " + ver : ""),
                                ver));
                    }
                }
            } catch (IOException ignored) {}
        }
        return out;
    }

    /** Look in .minecraft/versions/ for installed version directories. */
    private String detectVanillaVersion(Path mcDir) {
        Path versions = mcDir.resolve("versions");
        if (!Files.isDirectory(versions)) return null;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(versions)) {
            for (Path v : ds) {
                if (Files.isDirectory(v)) {
                    String name = v.getFileName().toString();
                    // Skip oddball entries
                    if (name.contains(" ") || name.startsWith(".")) continue;
                    // Just take the first; users typically have one installed
                    return name;
                }
            }
        } catch (IOException ignored) {}
        return null;
    }

    // ---- CurseForge ----

    private List<DetectedInstall> detectCurseForge() {
        List<DetectedInstall> out = new ArrayList<>();
        Path cf = Path.of(appData, "curseforge", "minecraft", "Instances");
        if (!Files.isDirectory(cf)) return out;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(cf)) {
            for (Path instance : ds) {
                if (!Files.isDirectory(instance)) continue;
                String mcVer = readJsonString(instance.resolve("instance.json"), "gameVersion");
                out.add(new DetectedInstall(LauncherKind.CURSEFORGE, instance.resolve("mods"),
                        "CurseForge: " + instance.getFileName() + (mcVer != null ? " (" + mcVer + ")" : ""),
                        mcVer));
            }
        } catch (IOException ignored) {}
        return out;
    }

    // ---- Modrinth ----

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
                    String mcVer = readJsonString(profile.resolve("profile.json"), "game_version");
                    String name  = readJsonString(profile.resolve("profile.json"), "name");
                    String shown = name != null ? name : profile.getFileName().toString();
                    out.add(new DetectedInstall(LauncherKind.MODRINTH, profile.resolve("mods"),
                            "Modrinth: " + shown + (mcVer != null ? " (" + mcVer + ")" : ""),
                            mcVer));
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
                    "Lunar Client (no Fabric mod folder)", null));
        }
        return List.of();
    }

    // ---- Badlion Client (utility client, NOT compatible) ----

    private List<DetectedInstall> detectBadlion() {
        Path badlion = Path.of(localAppData, "Badlion Client");
        if (Files.isDirectory(badlion)) {
            return List.of(new DetectedInstall(LauncherKind.BADLION, null,
                    "Badlion Client (no Fabric mod folder)", null));
        }
        return List.of();
    }

    // ---- helpers ----

    private static String env(String key, String fallback) {
        String v = System.getenv(key);
        return v != null && !v.isEmpty() ? v : fallback;
    }

    /**
     * Reads a string field out of a JSON file. Tries multiple key names since
     * CurseForge, Modrinth, and other launchers all use slightly different keys.
     */
    private static String readJsonString(Path json, String... keys) {
        if (json == null || !Files.exists(json)) return null;
        try {
            String text = Files.readString(json);
            for (String key : keys) {
                int i = text.indexOf("\"" + key + "\"");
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
