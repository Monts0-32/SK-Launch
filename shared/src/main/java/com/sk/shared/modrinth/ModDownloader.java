package com.sk.shared.modrinth;

import com.sk.shared.manifest.ModEntry;
import com.sk.shared.manifest.ModpackManifest;
import com.sk.shared.util.HttpUtil;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Resolves every entry in a {@link ModpackManifest} to a concrete .jar file
 * inside the target {@code mods/} directory, downloading via Modrinth.
 *
 * Skips mods that are already present (by filename) so re-runs are fast.
 */
public final class ModDownloader {

    /** Result for one mod entry. */
    public static class Result {
        public final ModEntry entry;
        public final Path file;     // null on failure
        public final String error;  // null on success

        public Result(ModEntry e, Path f, String err) {
            this.entry = e; this.file = f; this.error = err;
        }
        public boolean ok() { return error == null; }
    }

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    public static List<Result> downloadAll(ModpackManifest manifest, Path modsDir) throws IOException {
        Files.createDirectories(modsDir);
        List<Result> results = new ArrayList<>();
        String mc = manifest.getMinecraftVersion();

        for (ModEntry entry : manifest.getRequiredMods()) {
            try {
                Path f = downloadOne(entry, mc, modsDir);
                results.add(new Result(entry, f, null));
            } catch (Exception e) {
                results.add(new Result(entry, null, e.getMessage()));
            }
        }
        return results;
    }

    private static Path downloadOne(ModEntry entry, String mcVersion, Path modsDir) throws IOException {
        String filename = sanitizeFilename(entry) + ".jar";
        Path target = modsDir.resolve(filename);
        if (Files.exists(target)) {
            return target; // already installed
        }

        String downloadUrl = switch (entry.getSourceEnum()) {
            case MODRINTH -> ModrinthApi.resolveDownloadUrl(entry.getSlug(), mcVersion, "fabric");
            case URL      -> entry.getUrl();
            case CURSEFORGE -> throw new IOException(
                    "CurseForge source requires a separate API key integration; "
                            + "use source: \"url\" with a direct download link, or convert to a Modrinth slug.");
        };

        // Modrinth redirects to a CDN; HttpUtil handles redirects.
        HttpUtil.download(downloadUrl, target);
        return target;
    }

    private static String sanitizeFilename(ModEntry entry) {
        String base = entry.getName() != null ? entry.getName() : entry.getSlug();
        return base.replaceAll("[^A-Za-z0-9._-]", "_");
    }
}
