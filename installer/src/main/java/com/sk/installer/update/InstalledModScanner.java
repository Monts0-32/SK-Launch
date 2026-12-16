package com.sk.installer.update;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Scans a Minecraft mods folder and reads each mod's name + version from its
 * embedded {@code fabric.mod.json}. Doesn't require a saved manifest mapping
 * to do basic work — the slug is derived from the mod's id field.
 */
public final class InstalledModScanner {

    private InstalledModScanner() {}

    public static List<InstalledMod> scan(Path modsDir) throws IOException {
        List<InstalledMod> out = new ArrayList<>();
        if (modsDir == null || !Files.isDirectory(modsDir)) return out;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(modsDir, "*.jar")) {
            for (Path jar : ds) {
                FabricModJson meta = readFabricModJson(jar);
                if (meta == null) continue;          // not a Fabric mod; skip
                out.add(new InstalledMod(
                        meta.id != null ? meta.id : jar.getFileName().toString(),
                        meta.name != null ? meta.name : jar.getFileName().toString(),
                        meta.version != null ? meta.version : "?",
                        jar));
            }
        }
        return out;
    }

    /** Parses {@code fabric.mod.json} out of a JAR's root. */
    private static FabricModJson readFabricModJson(Path jar) {
        try (InputStream in = Files.newInputStream(jar);
             ZipInputStream zin = new ZipInputStream(in)) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (e.getName().equals("fabric.mod.json")) {
                    byte[] bytes = zin.readAllBytes();
                    String text = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
                    return parseFabricModJson(text);
                }
            }
        } catch (IOException ignored) {}
        return null;
    }

    /** Tiny hand-rolled JSON reader: avoids pulling Jackson into this lightweight step. */
    private static FabricModJson parseFabricModJson(String text) {
        FabricModJson m = new FabricModJson();
        m.id      = readStringField(text, "id");
        m.name    = readStringField(text, "name");
        m.version = readStringField(text, "version");
        return m;
    }

    private static String readStringField(String text, String field) {
        String key = "\"" + field + "\"";
        int i = text.indexOf(key);
        if (i < 0) return null;
        int colon = text.indexOf(':', i + key.length());
        if (colon < 0) return null;
        // Skip whitespace
        int p = colon + 1;
        while (p < text.length() && Character.isWhitespace(text.charAt(p))) p++;
        if (p >= text.length() || text.charAt(p) != '"') return null;
        int end = text.indexOf('"', p + 1);
        if (end < 0) return null;
        return text.substring(p + 1, end);
    }

    private static class FabricModJson {
        String id;
        String name;
        String version;
    }
}
