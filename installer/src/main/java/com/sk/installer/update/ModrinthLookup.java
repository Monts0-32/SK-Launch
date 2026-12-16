package com.sk.installer.update;

import com.sk.shared.modrinth.ModrinthApi;
import com.sk.shared.util.HttpUtil;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/**
 * Looks up project info on Modrinth by slug: latest matching version, icon URL,
 * etc. Caches icon downloads in {@code ~/.sk-launch/mod-icons/}.
 */
public final class ModrinthLookup {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();
    private static final String UA = "SK-Launch/1.0 (ModrinthLookup)";

    private ModrinthLookup() {}

    /** Returns the latest Modrinth version NUMBER for the project + MC version, or null. */
    public static String latestVersionNumber(String slug, String gameVersion) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(
                    "https://api.modrinth.com/v2/project/" + slug
                            + "/version?loaders=fabric&game_versions=" + gameVersion))
                    .timeout(Duration.ofSeconds(10))
                    .header("User-Agent", UA)
                    .GET().build();
            HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() / 100 != 2 || r.body().isBlank()) return null;
            // Response is a JSON array. The first element is the newest version.
            String body = r.body();
            int arrStart = body.indexOf('[');
            int objStart = body.indexOf('{', arrStart);
            if (objStart < 0) return null;
            int v = body.indexOf("\"version_number\"", objStart);
            if (v < 0) return null;
            int colon = body.indexOf(':', v);
            int q1 = body.indexOf('"', colon + 1);
            int q2 = body.indexOf('"', q1 + 1);
            return q1 < 0 || q2 < 0 ? null : body.substring(q1 + 1, q2);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Returns the project icon URL by querying {@code /v2/project/{slug}}.
     * Returns null if the lookup fails (network down, project not on Modrinth, etc.).
     */
    public static String projectIconUrl(String slug) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(
                    "https://api.modrinth.com/v2/project/" + slug))
                    .timeout(Duration.ofSeconds(10))
                    .header("User-Agent", UA)
                    .GET().build();
            HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() / 100 != 2) return null;
            // The response JSON has an "icon_url" field; pull it with a small parse.
            int i = r.body().indexOf("\"icon_url\"");
            if (i < 0) return null;
            int colon = r.body().indexOf(':', i);
            int q1 = r.body().indexOf('"', colon + 1);
            int q2 = r.body().indexOf('"', q1 + 1);
            return q1 < 0 || q2 < 0 ? null : r.body().substring(q1 + 1, q2);
        } catch (Exception e) {
            return null;
        }
    }

    /** Local cache dir for downloaded mod icons. */
    public static Path iconCacheDir() {
        return Path.of(System.getProperty("user.home"), ".sk-launch", "mod-icons");
    }

    /** Returns a local cached path for the icon, downloading on first call. */
    public static Path cachedIcon(String slug) {
        Path dir = iconCacheDir();
        Path file = dir.resolve(slug + ".png");
        if (Files.exists(file)) return file;
        String url = projectIconUrl(slug);
        if (url == null) return null;
        try {
            Files.createDirectories(dir);
            HttpUtil.download(url, file);
            return file;
        } catch (IOException e) {
            return null;
        }
    }

    /** Deletes the icon cache file for one slug. */
    public static void evictIcon(String slug) {
        try { Files.deleteIfExists(iconCacheDir().resolve(slug + ".png")); }
        catch (IOException ignored) {}
    }
}
