package com.sk.launcher.install;

import com.fasterxml.jackson.databind.JsonNode;
import com.sk.launcher.auth.McProfile;
import com.sk.launcher.util.LauncherConfig;
import com.sk.shared.modrinth.ModDownloader;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Assembles the classpath + JVM args and launches Minecraft as a child process.
 * Uses the {@link ProcessBuilder} API so output is streamed to the parent console.
 */
public final class GameLauncher {

    private GameLauncher() {}

    public static Process launch(
            String mcVersion,
            FabricInstaller.Profile fabric,
            JsonNode versionData,
            List<ModDownloader.Result> mods,
            McProfile profile,
            LauncherConfig config) throws IOException {

        Path gameDir = Path.of(config.getGameDir());
        MinecraftInstaller.Paths p = new MinecraftInstaller.Paths(gameDir, mcVersion);

        // 1) classpath: client jar + libs + fabric libs + mods
        List<String> classpath = new ArrayList<>();
        classpath.add(p.versionDir.resolve(mcVersion + ".jar").toString());
        for (Path lib : fabric.additionalLibraries) {
            classpath.add(lib.toString());
        }
        // all downloaded libs (Minecraft + Fabric + transitive)
        if (Files.exists(p.librariesDir)) {
            try (var stream = Files.walk(p.librariesDir)) {
                stream.filter(f -> f.toString().endsWith(".jar"))
                      .forEach(f -> classpath.add(f.toString()));
            }
        }
        // dedupe while preserving order
        List<String> cp = new ArrayList<>(new java.util.LinkedHashSet<>(classpath));

        // mods
        Path modsDir = gameDir.resolve("mods");
        if (Files.exists(modsDir)) {
            try (var stream = Files.list(modsDir)) {
                stream.filter(f -> f.toString().endsWith(".jar"))
                      .forEach(f -> cp.add(f.toString()));
            }
        }

        String assetIndex = versionData.get("assetIndex").get("id").asText();

        // 2) JVM args
        List<String> cmd = new ArrayList<>();
        cmd.add(guessJava());
        for (String a : config.getJvmArgs().split("\\s+")) {
            if (!a.isBlank()) cmd.add(a);
        }
        cmd.add("-Dorg.lwjgl.librarypath=" + p.nativesDir.toString());
        cmd.add("-Djava.library.path="   + p.nativesDir.toString());
        cmd.add("-cp");
        cmd.add(String.join(File.pathSeparator, cp));
        cmd.add(fabric.mainClass);

        // game args
        cmd.add("--username");   cmd.add(profile.username);
        cmd.add("--uuid");       cmd.add(profile.uuid);
        cmd.add("--accessToken"); cmd.add(profile.mcAccessToken);
        cmd.add("--version");    cmd.add(mcVersion);
        cmd.add("--gameDir");    cmd.add(gameDir.toString());
        cmd.add("--assetsDir");  cmd.add(p.assetsDir.toString());
        cmd.add("--assetIndex"); cmd.add(assetIndex);
        cmd.add("--userType");   cmd.add("mojang");
        cmd.add("--versionType"); cmd.add("release");

        ProcessBuilder pb = new ProcessBuilder(cmd)
                .directory(gameDir.toFile())
                .inheritIO();
        return pb.start();
    }

    private static String guessJava() {
        String home = System.getProperty("java.home");
        boolean win = System.getProperty("os.name").toLowerCase().contains("win");
        return home + File.separator + "bin" + File.separator + (win ? "javaw.exe" : "java");
    }
}
