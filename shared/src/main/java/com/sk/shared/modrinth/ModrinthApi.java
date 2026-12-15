package com.sk.shared.modrinth;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Minimal client for the Modrinth v2 API. Used to resolve a project slug
 * to a download URL that matches a specific Minecraft version + Fabric loader.
 *
 * API docs: https://docs.modrinth.com/api/
 */
public final class ModrinthApi {

    private static final String BASE = "https://api.modrinth.com/v2";
    private static final String UA = "SK-Launch/1.0 (https://github.com/sk)";

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private ModrinthApi() {}

    /**
     * Resolves the latest version of a mod that matches the given game version
     * and loader (typically "fabric"), and returns its primary download URL.
     *
     * @throws IOException if no matching version is found or the request fails.
     */
    public static String resolveDownloadUrl(String projectSlugOrId,
                                            String gameVersion,
                                            String loader) throws IOException {
        List<Version> versions = listVersions(projectSlugOrId, gameVersion, loader);
        if (versions.isEmpty()) {
            throw new IOException("No " + loader + " version of '" + projectSlugOrId
                    + "' found for MC " + gameVersion);
        }
        // Modrinth returns versions newest-first by date_published.
        Version primary = versions.get(0);
        if (primary.files == null || primary.files.isEmpty()) {
            throw new IOException("Version " + primary.id + " has no downloadable files");
        }
        // Prefer primary file, fall back to first .jar
        return primary.files.stream()
                .filter(f -> Boolean.TRUE.equals(f.primary))
                .map(f -> f.url)
                .findFirst()
                .or(() -> primary.files.stream()
                        .filter(f -> f.filename != null && f.filename.endsWith(".jar"))
                        .map(f -> f.url)
                        .findFirst())
                .orElseThrow(() -> new IOException("No .jar file on version " + primary.id));
    }

    private static List<Version> listVersions(String slug, String gameVersion, String loader)
            throws IOException {
        String url = BASE + "/project/" + slug + "/version"
                + "?loaders=" + loader
                + "&game_versions=" + gameVersion;
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", UA)
                .GET()
                .build();
        HttpResponse<String> resp;
        try {
            resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted fetching mod versions", e);
        }
        if (resp.statusCode() == 404) {
            throw new IOException("Modrinth project not found: " + slug);
        }
        if (resp.statusCode() / 100 != 2) {
            throw new IOException("Modrinth version fetch failed: HTTP "
                    + resp.statusCode() + " - " + resp.body());
        }
        return MAPPER.readValue(resp.body(),
                MAPPER.getTypeFactory().constructCollectionType(List.class, Version.class));
    }

    /** Public for {@link ModDownloader} progress reporting if needed. */
    public static ObjectMapper mapper() { return MAPPER; }

    // --- DTOs ---

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    public static class Version {
        public String id;
        public String project_id;
        public String name;
        public String version_number;
        public List<String> game_versions;
        public List<String> loaders;
        public List<File> files;
    }

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    public static class File {
        public Map<String, String> hashes;
        public String url;
        public String filename;
        public Boolean primary;
        public long size;
    }
}
