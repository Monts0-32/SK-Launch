package com.sk.shared.manifest;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/** Loads a {@link ModpackManifest} from a local file or remote URL. */
public final class ManifestLoader {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private ManifestLoader() {}

    public static ModpackManifest fromFile(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return MAPPER.readValue(in, ModpackManifest.class);
        }
    }

    public static ModpackManifest fromUrl(String url) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", "SK-Launch/1.0")
                .GET()
                .build();
        HttpResponse<InputStream> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (resp.statusCode() / 100 != 2) {
            throw new IOException("Manifest fetch failed: HTTP " + resp.statusCode());
        }
        try (InputStream in = resp.body()) {
            return MAPPER.readValue(in, ModpackManifest.class);
        }
    }

    /** Writes a default manifest to disk if none exists. */
    public static Path writeDefault(Path target) throws IOException {
        ModpackManifest m = new ModpackManifest();
        m.setName("SK Server");
        m.setMinecraftVersion("1.20.1");
        m.setFabricLoader("0.15.11");
        m.setServerAddress("play.example.com");
        MAPPER.writerWithDefaultPrettyPrinter().writeValue(target.toFile(), m);
        return target;
    }
}
