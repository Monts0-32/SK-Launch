package com.sk.installer.inject;

import com.sk.installer.detect.DetectedInstall;
import com.sk.installer.detect.LauncherKind;
import com.sk.installer.install.FabricBootstrapper;
import com.sk.shared.manifest.ModpackManifest;
import com.sk.shared.modrinth.ModDownloader;
import com.sk.shared.modrinth.ModDownloader.Result;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Copies mod JARs (resolved from the manifest) into a target installation's
 * mods folder. The actual resolution + download lives in the shared
 * {@link ModDownloader}, so the installer and launcher always agree on
 * which mods the player has.
 */
public final class ModInjector {

    public static final class Report {
        public final DetectedInstall target;
        public final List<Result> mods;
        public final List<Path> copiedFiles;
        public final String error;

        public Report(DetectedInstall target, List<Result> mods, List<Path> copiedFiles, String error) {
            this.target = target;
            this.mods = mods;
            this.copiedFiles = copiedFiles;
            this.error = error;
        }
        public boolean ok() { return error == null; }
    }

    /**
     * Resolves mods once (using a temp cache), then copies them into the
     * target's mods folder.
     */
    public static Report inject(DetectedInstall target, ModpackManifest manifest, Path stagingDir) throws IOException {
        if (!target.kind.modCompatible) {
            return new Report(target, List.of(), List.of(),
                    target.kind.display + " is a utility client and has no Fabric mods folder. "
                            + "Use the SK Launch launcher or add a Forge/Fabric install to your normal launcher.");
        }

        // Lock to the manifest's Minecraft version. If the target's version is known
        // and doesn't match (neither selected nor any installed version for vanilla),
        // refuse to install (the mods are version-specific).
        String manifestMc = manifest.getMinecraftVersion();
        if (target.gameVersion != null && !target.hasVersion(manifestMc)) {
            return new Report(target, List.of(), List.of(),
                    "Minecraft version mismatch: this modpack is for " + manifestMc
                  + ", but no matching version is installed (selected: "
                  + target.gameVersion
                  + (target.installedVersions.isEmpty() ? ""
                     : ", installed: " + String.join(", ", target.installedVersions))
                  + "). Update the launcher first.");
        }

        Files.createDirectories(stagingDir);
        Files.createDirectories(target.modsDir);

        List<Result> resolved = ModDownloader.downloadAll(manifest, stagingDir);
        List<Path> copied = new ArrayList<>();
        for (Result r : resolved) {
            if (!r.ok() || r.file == null) continue;
            Path dest = target.modsDir.resolve(r.file.getFileName());
            Files.copy(r.file, dest, StandardCopyOption.REPLACE_EXISTING);
            copied.add(dest);
        }

        // For vanilla .minecraft installs, install Fabric loader too - otherwise
        // the mods we just dropped will never load. Modrinth handles Fabric
        // itself when the user first launches the profile, so we skip it there.
        if (target.kind == LauncherKind.VANILLA) {
            try {
                Files.createDirectories(target.modsDir);
                Path mcRoot = target.modsDir.getParent();
                if (mcRoot != null && !FabricBootstrapper.isFabricInstalled(mcRoot)) {
                    FabricBootstrapper.installFabric(mcRoot,
                            manifest.getMinecraftVersion(),
                            manifest.getFabricLoader());
                }
            } catch (Exception ex) {
                return new Report(target, resolved, copied,
                        "Mods installed but Fabric loader install failed: "
                                + ex.getMessage() + ". Run the Fabric installer manually.");
            }
        }

        return new Report(target, resolved, copied, null);
    }
}
