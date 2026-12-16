package com.sk.installer.update;

import com.sk.shared.modrinth.ModrinthApi;
import com.sk.shared.util.HttpUtil;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * One-off operations on a single installed mod: update it to the latest matching
 * Modrinth version, or uninstall (delete) it.
 */
public final class ModInstaller {

    private ModInstaller() {}

    /**
     * Downloads the latest matching version from Modrinth and replaces the
     * current JAR. Returns the new version string on success.
     */
    public static String update(InstalledMod mod, String gameVersion) throws IOException {
        String url = ModrinthApi.resolveDownloadUrl(mod.slug, gameVersion, "fabric");
        // Replace the existing file with a temp download to avoid leaving a
        // half-written JAR if the download fails.
        Path tmp = mod.jarFile.resolveSibling(mod.jarFile.getFileName() + ".tmp");
        HttpUtil.download(url, tmp);
        Files.move(tmp, mod.jarFile, StandardCopyOption.REPLACE_EXISTING);
        // Re-scan the JAR to pick up the new version string.
        var scanned = InstalledModScanner.scan(mod.jarFile.getParent());
        for (InstalledMod m : scanned) {
            if (m.jarFile.equals(mod.jarFile)) {
                return m.installedVersion;
            }
        }
        return "?";
    }

    /** Deletes the mod's JAR. After this the row disappears from the installed list. */
    public static void uninstall(InstalledMod mod) throws IOException {
        Files.deleteIfExists(mod.jarFile);
    }
}
