package com.sk.installer;

import com.sk.installer.detect.DetectedInstall;
import com.sk.installer.detect.LauncherDetector;
import com.sk.installer.detect.LauncherKind;
import com.sk.installer.inject.ModInjector;
import com.sk.installer.inject.ModInjector.Report;
import com.sk.shared.manifest.ManifestLoader;
import com.sk.shared.manifest.ModpackManifest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

/**
 * CLI entry point. Scans for existing launchers, asks the user which to inject
 * mods into, then copies resolved mod JARs into the right mods/ folder.
 *
 * Usage:
 *   java -jar sk-mod-installer.jar                              # interactive
 *   java -jar sk-mod-installer.jar --manifest modpack.json --all
 *   java -jar sk-mod-installer.jar --list
 */
public class Main {

    private static final boolean ANSI = isAnsi();

    public static void main(String[] args) throws Exception {
        List<String> argv = List.of(args);
        Path manifestPath = null;
        String manifestUrl = null;
        boolean injectAll = argv.contains("--all");
        boolean listOnly  = argv.contains("--list");
        Path staging = Path.of(System.getProperty("java.io.tmpdir"), "sk-mod-staging");

        for (int i = 0; i < argv.size(); i++) {
            switch (argv.get(i)) {
                case "--manifest" -> manifestPath = Path.of(argv.get(++i));
                case "--manifest-url" -> manifestUrl = argv.get(++i);
                case "--staging" -> staging = Path.of(argv.get(++i));
            }
        }

        banner();

        // 1. Detect installations
        List<DetectedInstall> all = new LauncherDetector().detectAll();
        if (all.isEmpty()) {
            err("No Minecraft launcher installations found on this system.");
            System.exit(2);
        }
        section("Detected installations:");
        for (int i = 0; i < all.size(); i++) {
            DetectedInstall d = all.get(i);
            String tag = d.kind.modCompatible ? green("[OK]") : yellow("[WARN]");
            String mods = d.modsDir != null ? " mods: " + d.modsDir : "";
            System.out.printf("  %2d. %s %-12s %s%s%n", i + 1, tag, d.kind.name(), d.label, mods);
        }

        if (listOnly) return;

        // 2. Load manifest
        ModpackManifest manifest;
        if (manifestPath != null) {
            section("Manifest: " + manifestPath);
            manifest = ManifestLoader.fromFile(manifestPath);
        } else if (manifestUrl != null) {
            section("Manifest: " + manifestUrl);
            manifest = ManifestLoader.fromUrl(manifestUrl);
        } else {
            // Default to ./modpack.json in cwd, then prompt
            Path local = Path.of("modpack.json");
            if (Files.exists(local)) {
                section("Manifest: " + local);
                manifest = ManifestLoader.fromFile(local);
            } else {
                err("No manifest specified. Use --manifest <file> or --manifest-url <url>.");
                System.exit(2);
            }
        }

        section("Manifest: " + manifest.getName() + " (MC " + manifest.getMinecraftVersion()
                + ", Fabric " + manifest.getFabricLoader() + ", "
                + manifest.getRequiredMods().size() + " required mods)");

        // 3. Pick targets
        List<DetectedInstall> targets;
        if (injectAll) {
            targets = all.stream().filter(d -> d.kind.modCompatible).toList();
            if (targets.isEmpty()) {
                err("No compatible installations found (Lunar/Badlion can't load Fabric mods).");
                System.exit(2);
            }
        } else {
            List<DetectedInstall> compatible = all.stream().filter(d -> d.kind.modCompatible).toList();
            if (compatible.isEmpty()) {
                err("Only Lunar/Badlion detected; can't inject Fabric mods into them.");
                System.exit(2);
            }
            targets = promptTargets(compatible);
        }

        // 4. Inject
        Files.createDirectories(staging);
        List<Report> reports = new ArrayList<>();
        for (DetectedInstall t : targets) {
            section("Installing into: " + t.label);
            try {
                Report r = ModInjector.inject(t, manifest, staging);
                long failed = r.mods.stream().filter(m -> !m.ok()).count();
                System.out.println(green("  Installed " + r.copiedFiles.size() + " mods to " + t.modsDir));
                if (failed > 0) {
                    System.out.println(yellow("  " + failed + " mods failed to download:"));
                    for (var m : r.mods) if (!m.ok()) {
                        System.out.println("    - " + m.entry.getName() + ": " + m.error);
                    }
                }
                reports.add(r);
            } catch (Exception ex) {
                err("  Failed: " + ex.getMessage());
                reports.add(new Report(t, List.of(), List.of(), ex.getMessage()));
            }
        }

        section("Done.");
        long totalCopied = reports.stream().mapToLong(r -> r.copiedFiles.size()).sum();
        System.out.println("Copied " + totalCopied + " mod files across " + reports.size() + " installation(s).");
    }

    private static List<DetectedInstall> promptTargets(List<DetectedInstall> compatible) {
        Scanner sc = new Scanner(System.in);
        System.out.println();
        System.out.println("Select target(s) (comma-separated, or 'all'):");
        for (int i = 0; i < compatible.size(); i++) {
            DetectedInstall d = compatible.get(i);
            System.out.printf("  %2d. %s%n", i + 1, d.label);
        }
        System.out.print("> ");
        String line = sc.nextLine().trim();
        if (line.equalsIgnoreCase("all")) return compatible;

        List<DetectedInstall> out = new ArrayList<>();
        for (String tok : line.split(",")) {
            try {
                int idx = Integer.parseInt(tok.trim()) - 1;
                if (idx >= 0 && idx < compatible.size()) out.add(compatible.get(idx));
            } catch (NumberFormatException ignored) {}
        }
        if (out.isEmpty()) {
            err("No valid selection; defaulting to all.");
            return compatible;
        }
        return out;
    }

    // ---- pretty printing ----

    private static void banner() {
        System.out.println(cyan("SK Mod Installer"));
        System.out.println(dim("  Inject server-required mods into your existing launcher."));
        System.out.println();
    }

    private static void section(String s) {
        System.out.println();
        System.out.println(cyan("> ") + bold(s));
    }

    private static boolean isAnsi() {
        if (System.getenv("NO_COLOR") != null) return false;
        return System.console() != null || System.getenv("TERM") != null;
    }

    private static String c(String code, String s) {
        return ANSI ? "\u001B[" + code + "m" + s + "\u001B[0m" : s;
    }
    private static String cyan(String s)   { return c("36", s); }
    private static String green(String s)  { return c("32", s); }
    private static String yellow(String s) { return c("33", s); }
    private static String bold(String s)   { return c("1",  s); }
    private static String dim(String s)    { return c("2",  s); }

    private static void err(String s) {
        System.err.println(yellow(s));
    }
}
