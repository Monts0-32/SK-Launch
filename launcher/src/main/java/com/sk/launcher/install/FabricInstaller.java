package com.sk.launcher.install;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sk.shared.util.HttpUtil;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;

/**
 * Resolves the Fabric loader JAR using the Fabric meta API (no installer needed)
 * and downloads the artifacts into the game's {@code libraries/} dir.
 *
 * https://meta.fabricmc.net/v2/versions/loader/{mc}/{loader} returns a profile
 * containing the {@code mainClass} (typically {@code KnotClient}) and a list
 * of libraries to add to the classpath.
 */
public final class FabricInstaller {

    private static final String FABRIC_META = "https://meta.fabricmc.net/v2";

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public static final class Profile {
        public String mainClass;
        public Set<Path> additionalLibraries = new HashSet<>();
    }

    /**
     * @param mcVersion      e.g. {@code 1.20.1}
     * @param loaderVersion  e.g. {@code 0.15.11}
     * @param gameDir        root game directory (libraries/ subfolder is populated)
     */
    public static Profile install(String mcVersion, String loaderVersion, Path gameDir) throws IOException {
        Path libs = gameDir.resolve("libraries");
        Files.createDirectories(libs);

        String url = FABRIC_META + "/versions/loader/" + mcVersion + "/" + loaderVersion;
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", "SK-Launch/1.0")
                .GET().build();
        JsonNode data;
        try {
            HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() == 404) {
                throw new IOException("Fabric loader " + loaderVersion + " not available for MC " + mcVersion);
            }
            if (r.statusCode() / 100 != 2) {
                throw new IOException("Fabric meta HTTP " + r.statusCode() + ": " + r.body());
            }
            data = MAPPER.readTree(r.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }

        Profile profile = new Profile();
        profile.mainClass = data.get("mainClass").asText("net.fabricmc.loader.impl.launch.knot.KnotClient");

        for (JsonNode lib : data.get("libraries")) {
            // name = "group:artifact:version", url = maven repo base (optional)
            String[] parts = lib.get("name").asText().split(":");
            if (parts.length != 3) continue;
            String fileName = parts[1] + "-" + parts[2] + ".jar";
            String mavenCoord = parts[0].replace('.', '/') + "/" + parts[1] + "/" + parts[2] + "/" + fileName;

            Path dest = libs.resolve(mavenCoord);
            Files.createDirectories(dest.getParent());
            if (!Files.exists(dest)) {
                String dl = lib.has("url") && !lib.get("url").asText().isEmpty()
                        ? lib.get("url").asText() + mavenCoord
                        : "https://maven.fabricmc.net/" + mavenCoord;
                HttpUtil.download(dl, dest);
            }
            profile.additionalLibraries.add(dest);
        }
        return profile;
    }
}
