package com.sk.installer.install;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Installs the Fabric loader into a vanilla .minecraft directory, so mods
 * dropped into mods/ actually run. Skipped if Fabric is already installed.
 *
 * For Modrinth profiles, Fabric is handled by Modrinth itself when it
 * first runs the profile.
 */
public final class FabricBootstrapper {

    private FabricBootstrapper() {}

    /** Returns true if a fabric-loader-* version directory already exists. */
    public static boolean isFabricInstalled(Path mcDir) {
        Path versions = mcDir.resolve("versions");
        if (!Files.isDirectory(versions)) return false;
        try (Stream<Path> stream = Files.list(versions)) {
            return stream.anyMatch(p -> {
                String n = p.getFileName().toString();
                return n.startsWith("fabric-loader-") || n.startsWith("fabric-");
            });
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Runs the Fabric installer in headless mode. The installer is a small
     * JAR we download from Fabric's Maven, then invoke with {@code java -jar}.
     *
     * @param mcDir          vanilla .minecraft directory (or any empty mcDir)
     * @param mcVersion      manifest Minecraft version (e.g. "1.20.1")
     * @param loaderVersion  Fabric loader version (e.g. "0.15.11")
     * @return path to the installer's stdout log if successful
     */
    public static Path installFabric(Path mcDir, String mcVersion, String loaderVersion)
            throws IOException, InterruptedException {
        if (isFabricInstalled(mcDir)) {
            return null;   // already installed, skip
        }

        Path installer = com.sk.shared.util.HttpUtil.download(
                "https://maven.fabricmc.net/net/fabricmc/fabric-installer/"
                        + loaderVersion + "/fabric-installer-" + loaderVersion + ".jar",
                Files.createTempFile("fabric-installer-", ".jar"));

        String javaHome = System.getProperty("java.home");
        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        String javaBin = javaHome + java.io.File.separator + "bin"
                + java.io.File.separator + (windows ? "java.exe" : "java");

        Path logFile = Files.createTempFile("fabric-install-", ".log");

        ProcessBuilder pb = new ProcessBuilder(
                javaBin, "-jar", installer.toAbsolutePath().toString(),
                "client",
                "-dir", mcDir.toAbsolutePath().toString(),
                "-mcversion", mcVersion,
                "-loader", loaderVersion,
                "-noprofile"                  // don't create a launcher profile - we install directly
        );
        pb.redirectErrorStream(true);
        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(logFile.toFile()));
        pb.directory(mcDir.toFile());

        Process p = pb.start();
        int exit = p.waitFor();
        // Clean up the installer jar (keep the log file for diagnostics)
        try { Files.deleteIfExists(installer); } catch (IOException ignored) {}

        if (exit != 0) {
            throw new IOException(
                    "Fabric installer exited with code " + exit + ". See log: " + logFile);
        }
        return logFile;
    }
}
