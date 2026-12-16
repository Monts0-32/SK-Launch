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
            String selected = detectVanillaVersion(mc);
            List<String> all = listVanillaVersions(mc);
            out.add(new DetectedInstall(LauncherKind.VANILLA, mc.resolve("mods"),
                    "Minecraft Launcher (.minecraft)" + (selected != null ? " (" + selected + ")" : ""),
                    selected, all));
        }
        // Modern launcher (Microsoft Store) installs to
        // %LOCALAPPDATA%\Packages\Microsoft.4297127A2FCB5F8_*\LocalCache\Roaming\.minecraft
        Path packages = Path.of(localAppData, "Packages");
        if (Files.isDirectory(packages)) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(packages, "Microsoft.4297127A2FCB5F8*")) {
                for (Path pkg : ds) {
                    Path modern = pkg.resolve("LocalCache").resolve("Roaming").resolve(".minecraft");
                    if (Files.isDirectory(modern)) {
                        String selected = detectVanillaVersion(modern);
                        List<String> all = listVanillaVersions(modern);
                        out.add(new DetectedInstall(LauncherKind.VANILLA, modern.resolve("mods"),
                                "Minecraft Launcher (Microsoft Store)" + (selected != null ? " (" + selected + ")" : ""),
                                selected, all));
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
        // Prefer the *currently selected* profile from launcher_profiles.json,
        // falling back to the most recently installed version on disk.
        String fromProfile = readLauncherProfilesVersion(mcDir.resolve("launcher_profiles.json"));
        if (fromProfile != null) return fromProfile;
        String latest = null;
        long latestTime = 0;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(versions)) {
            for (Path v : ds) {
                if (!Files.isDirectory(v)) continue;
                String name = v.getFileName().toString();
                if (name.contains(" ") || name.startsWith(".")) continue;
                long mod = v.toFile().lastModified();
                if (mod > latestTime) { latestTime = mod; latest = name; }
            }
        } catch (IOException ignored) {}
        return latest;
    }

    /** All installed Minecraft version directory names (no filter, sorted newest-first). */
    private List<String> listVanillaVersions(Path mcDir) {
        Path versions = mcDir.resolve("versions");
        List<String> out = new ArrayList<>();
        if (!Files.isDirectory(versions)) return out;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(versions)) {
            for (Path v : ds) {
                if (!Files.isDirectory(v)) continue;
                String name = v.getFileName().toString();
                if (name.contains(" ") || name.startsWith(".")) continue;
                out.add(name);
            }
        } catch (IOException ignored) {}
        out.sort((a, b) -> b.compareTo(a));   // newest semver-ish first
        return out;
    }

    /**
     * Reads the "selectedProfile" version out of launcher_profiles.json.
     * Falls back to scanning each named profile if no selected one is set.
     */
    private String readLauncherProfilesVersion(Path json) {
        if (!Files.exists(json)) return null;
        try {
            String text = Files.readString(json);
            // Find "selectedProfile" : { "lastVersionId" : "1.20.1", ... }
            int i = text.indexOf("\"selectedProfile\"");
            if (i < 0) return null;
            int colon = text.indexOf(':', i);
            int brace = text.indexOf('{', colon);
            if (brace < 0) return null;
            int end = text.indexOf('}', brace);
            String block = text.substring(brace, end);
            int j = block.indexOf("\"lastVersionId\"");
            if (j < 0) return null;
            int c2 = block.indexOf(':', j);
            int q1 = block.indexOf('"', c2 + 1);
            int q2 = block.indexOf('"', q1 + 1);
            if (q1 < 0 || q2 < 0) return null;
            String v = block.substring(q1 + 1, q2);
            return v.isEmpty() ? null : v;
        } catch (IOException ignored) { return null; }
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
    // Modrinth's *source of truth* is the SQLite DB at %APPDATA%/ModrinthApp/app.db,
    // NOT the per-profile profile.json files. JSON files exist on disk but the
    // app doesn't always re-read them. So our installer can only consume
    // profiles Modrinth itself created (which always have a JSON file too).
    // To "create" a profile programmatically would require writing into SQLite
    // directly - fragile and not done here. Instead we tell the user to open
    // Modrinth and create the profile themselves.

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
                    String loader = readJsonString(profile.resolve("profile.json"), "loader");
                    String name  = readJsonString(profile.resolve("profile.json"), "name");
                    String shown = name != null ? name : profile.getFileName().toString();
                    String suffix = "";
                    if (mcVer != null) suffix += " " + mcVer;
                    if (loader != null) suffix += " + " + loader;
                    out.add(new DetectedInstall(LauncherKind.MODRINTH, profile.resolve("mods"),
                            "Modrinth: " + shown + suffix, mcVer));
                }
            } catch (IOException ignored) {}
        }
        return out;
    }

    /** Returns true if any Modrinth installation is detected (regardless of profile). */
    public boolean isModrinthInstalled() {
        Path[] roots = new Path[] {
                Path.of(appData, "ModrinthApp"),
                Path.of(appData, "com.modrinth.theseus"),
                Path.of(localAppData, "ModrinthApp"),
                Path.of(localAppData, "com.modrinth.theseus"),
        };
        for (Path r : roots) {
            if (Files.isDirectory(r)) return true;
        }
        return false;
    }

    /** Returns the path to the Modrinth app executable if found, else null. */
    public java.io.File findModrinthExecutable() {
        Path[] candidates = new Path[] {
                Path.of(localAppData, "Programs", "modrinth", "Modrinth.exe"),
                Path.of(localAppData, "Programs", "Modrinth", "Modrinth.exe"),
                Path.of("C:", "Program Files", "Modrinth", "Modrinth.exe"),
                Path.of("C:", "Program Files (x86)", "Modrinth", "Modrinth.exe"),
        };
        for (Path p : candidates) {
            if (Files.isRegularFile(p)) return p.toFile();
        }
        return null;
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
