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
     * Valid CLI flags for fabric-installer.jar (verified against the current
     * installer source on github.com/FabricMC/fabric-installer):
     *   client|server
     *   -dir <DIR>
     *   -mcversion <VER>
     *   -loader <VER>
     *   -profile <NAME>      (optional; the installer always creates a profile)
     *   -snapshot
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

        Path installer = downloadInstallerWithFallback(loaderVersion);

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
                "-loader", loaderVersion
        );
        pb.redirectErrorStream(true);
        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(logFile.toFile()));
        pb.directory(mcDir.toFile());

        Process p = pb.start();
        int exit = p.waitFor();
        // Clean up the installer jar (keep the log file for diagnostics)
        try { Files.deleteIfExists(installer); } catch (IOException ignored) {}

        if (exit != 0) {
            // Read the log so the user can see what went wrong.
            String log = "";
            try { log = Files.readString(logFile); } catch (IOException ignored) {}
            throw new IOException("Fabric installer exited with code " + exit
                    + ".\n\n--- installer output ---\n" + log
                    + "\n--- end ---\nFull log: " + logFile);
        }
        return logFile;
    }

    /**
     * Tries the Maven URL first, then GitHub releases. Throws with a clear
     * message that includes the URL we tried last if both fail.
     */
    private static Path downloadInstallerWithFallback(String loaderVersion) throws IOException {
        java.nio.file.Path tmp = Files.createTempFile("fabric-installer-", ".jar");
        String[] urls = new String[] {
                "https://maven.fabricmc.net/net/fabricmc/fabric-installer/"
                        + loaderVersion + "/fabric-installer-" + loaderVersion + ".jar",
                "https://github.com/FabricMC/fabric-installer/releases/download/"
                        + loaderVersion + "/fabric-installer-" + loaderVersion + ".jar",
        };
        IOException last = null;
        for (String url : urls) {
            try {
                return com.sk.shared.util.HttpUtil.download(url, tmp);
            } catch (IOException e) {
                last = e;
                // try next URL
            }
        }
        throw new IOException(
                "Could not download the Fabric installer from any source. Tried:\n"
              + "  - " + urls[0] + "\n"
              + "  - " + urls[1] + "\n"
              + "Check that version " + loaderVersion + " exists and that your internet is up.\n"
              + "Last error: " + (last != null ? last.getMessage() : "unknown"));
    }
}
