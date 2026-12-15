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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Downloads the Minecraft client JAR, libraries (with natives) and assets
 * for a specific version. Idempotent: skips files already present.
 */
public final class MinecraftInstaller {

    private static final String VERSION_MANIFEST =
            "https://piston-meta.mojang.com/mc/game/version_manifest.json";
    private static final String RESOURCES = "https://resources.download.minecraft.net";

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Where everything ends up: {@code gameDir/versions/<version>/, gameDir/libraries/, gameDir/assets/}. */
    public static final class Paths {
        public final Path versionDir;   // contains client.jar + <version>.json
        public final Path librariesDir;
        public final Path nativesDir;
        public final Path assetsDir;    // contains indexes/ and objects/

        public Paths(Path gameDir, String version) {
            this.versionDir  = gameDir.resolve("versions").resolve(version);
            this.librariesDir = gameDir.resolve("libraries");
            this.nativesDir  = gameDir.resolve("versions").resolve(version).resolve("natives");
            this.assetsDir   = gameDir.resolve("assets");
        }
    }

    /** Downloads everything needed for the given version. Returns the version JSON node. */
    public static JsonNode install(String version, Path gameDir, java.util.function.Consumer<String> log) throws IOException {
        Paths p = new Paths(gameDir, version);
        Files.createDirectories(p.versionDir);
        Files.createDirectories(p.librariesDir);
        Files.createDirectories(p.nativesDir);
        Files.createDirectories(p.assetsDir.resolve("indexes"));
        Files.createDirectories(p.assetsDir.resolve("objects"));

        // 1. Locate the version manifest URL
        if (log != null) log.accept("Fetching version manifest...");
        JsonNode manifest = fetch(VERSION_MANIFEST);
        JsonNode v = null;
        for (JsonNode entry : manifest.get("versions")) {
            if (entry.get("id").asText().equals(version)) { v = entry; break; }
        }
        if (v == null) throw new IOException("Unknown Minecraft version: " + version);
        String versionJsonUrl = v.get("url").asText();

        // 2. Download the version JSON
        Path versionJson = p.versionDir.resolve(version + ".json");
        if (!Files.exists(versionJson)) {
            if (log != null) log.accept("Downloading " + version + ".json");
            HttpUtil.download(versionJsonUrl, versionJson);
        }
        JsonNode versionData = MAPPER.readTree(versionJson.toFile());

        // 3. Download the client JAR
        Path clientJar = p.versionDir.resolve(version + ".jar");
        if (!Files.exists(clientJar)) {
            String url = versionData.get("downloads").get("client").get("url").asText();
            if (log != null) log.accept("Downloading " + version + " client JAR");
            HttpUtil.download(url, clientJar);
        }

        // 4. Libraries
        if (log != null) log.accept("Resolving libraries...");
        Set<String> nativeExtractSet = new HashSet<>();
        for (JsonNode lib : versionData.get("libraries")) {
            resolveLibrary(lib, p, nativeExtractSet, log);
        }

        // 5. Asset index + assets
        JsonNode assetIndexInfo = versionData.get("assetIndex");
        JsonNode assets = versionData.get("assets");
        String assetIndexId = assetIndexInfo.get("id").asText();
        Path indexFile = p.assetsDir.resolve("indexes").resolve(assetIndexId + ".json");
        if (!Files.exists(indexFile)) {
            if (log != null) log.accept("Downloading asset index");
            HttpUtil.download(assetIndexInfo.get("url").asText(), indexFile);
        }
        if (log != null) log.accept("Downloading assets (" + assets.get("total").asInt() + ")...");
        JsonNode index = MAPPER.readTree(indexFile.toFile());
        JsonNode objects = index.get("objects");
        int total = 0;
        for (java.util.Iterator<String> it = objects.fieldNames(); it.hasNext(); it.next()) {
            JsonNode o = objects.get(it.next());
            String hash = o.get("hash").asText();
            String prefix = hash.substring(0, 2);
            Path dest = p.assetsDir.resolve("objects").resolve(prefix).resolve(hash);
            if (!Files.exists(dest)) {
                HttpUtil.download(RESOURCES + "/" + prefix + "/" + hash, dest);
            }
            total++;
        }
        if (log != null) log.accept("Assets complete (" + total + ")");

        return versionData;
    }

    /** Resolves one library node from the version JSON, downloading + extracting natives as needed. */
    private static void resolveLibrary(JsonNode lib, Paths p, Set<String> natives, java.util.function.Consumer<String> log) throws IOException {
        // Skip libraries that don't match our OS
        if (lib.has("rules")) {
            if (!LibraryRules.allows(lib.get("rules"))) return;
        }
        JsonNode downloads = lib.get("downloads");
        if (downloads == null) return; // legacy "name" only libraries not supported here

        // Main artifact
        if (downloads.has("artifact")) {
            JsonNode a = downloads.get("artifact");
            Path dest = resolveMaven(a.get("path").asText(), p.librariesDir);
            if (!Files.exists(dest)) {
                if (log != null) log.accept("  lib: " + a.get("path").asText());
                HttpUtil.download(a.get("url").asText(), dest);
            }
        }
        // Native classifiers
        if (downloads.has("classifiers")) {
            String osKey = osClassifierKey();
            if (osKey != null && downloads.get("classifiers").has(osKey)) {
                JsonNode n = downloads.get("classifiers").get(osKey);
                Path dest = resolveMaven(n.get("path").asText(), p.librariesDir);
                if (!Files.exists(dest)) {
                    if (log != null) log.accept("  native: " + n.get("path").asText());
                    HttpUtil.download(n.get("url").asText(), dest);
                }
                if (!natives.contains(dest.toString())) {
                    extractNatives(dest, p.nativesDir);
                    natives.add(dest.toString());
                }
            }
        }
    }

    private static String osClassifierKey() {
        String os = System.getProperty("os.name").toLowerCase();
        if (os.contains("win")) return "natives-windows";
        if (os.contains("mac")) return "natives-macos";
        if (os.contains("linux") || os.contains("nix")) return "natives-linux";
        return null;
    }

    private static Path resolveMaven(String mavenPath, Path root) {
        // mavenPath looks like "org/lwjgl/lwjgl/3.3.1/lwjgl-3.3.1.jar"
        return root.resolve(mavenPath.replace('/', java.io.File.separatorChar));
    }

    private static void extractNatives(Path jar, Path destDir) throws IOException {
        Files.createDirectories(destDir);
        try (ZipInputStream zin = new ZipInputStream(Files.newInputStream(jar))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                String name = e.getName();
                // Skip META-INF and macOS metadata
                if (name.startsWith("META-INF/")) continue;
                if (name.contains("._")) continue;
                Path out = destDir.resolve(name);
                if (e.isDirectory()) {
                    Files.createDirectories(out);
                } else {
                    Files.createDirectories(out.getParent());
                    Files.copy(zin, out, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static JsonNode fetch(String url) throws IOException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", "SK-Launch/1.0")
                .GET().build();
        try {
            HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() / 100 != 2) {
                throw new IOException("HTTP " + r.statusCode() + " from " + url);
            }
            return MAPPER.readTree(r.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }
}
