package com.sk.installer.ui;

import com.sk.installer.detect.DetectedInstall;
import com.sk.installer.detect.LauncherDetector;
import com.sk.installer.detect.LauncherIconFactory;
import com.sk.installer.detect.LauncherKind;
import com.sk.installer.detect.ModrinthProfileCreator;
import com.sk.installer.inject.ModInjector;
import com.sk.installer.inject.ModInjector.Report;
import com.sk.installer.update.InstalledMod;
import com.sk.installer.update.InstalledModScanner;
import com.sk.installer.update.ModInstaller;
import com.sk.installer.update.ModrinthLookup;
import com.sk.shared.manifest.ManifestLoader;
import com.sk.shared.manifest.ModpackManifest;
import com.sk.shared.modrinth.ModDownloader;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.Stage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * JavaFX dashboard for the mod installer. Top half: launcher cards with
 * drawn logos. Bottom half: installed mods with mod icons, current/latest
 * versions, and per-row Update + Uninstall buttons.
 */
public class InstallerApp extends Application {

    private Stage stage;
    private final List<DetectedInstall> detected = new ArrayList<>();
    private final List<CheckBox> boxes = new ArrayList<>();
    private final List<Label> statusLabels = new ArrayList<>();
    private Button installBtn;
    private Label headerStatus;
    private ProgressBar bar;
    private Label progressLabel;
    private VBox summaryBox;
    private ModpackManifest manifest;

    // Installed-mods section
    private VBox installedModsBox;
    private Label installedModsHeader;
    private Button refreshBtn;
    private DetectedInstall activeTarget;  // which target the installed-mods list shows

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        stage.setTitle("SK Mod Installer");
        stage.setResizable(false);

        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color: #f4f5f7;");

        // --- Header ---
        VBox header = new VBox(4);
        header.setPadding(new Insets(20, 24, 16, 24));
        header.setStyle("-fx-background-color: #2b3a55;");
        Label title = new Label("SK Mod Installer");
        title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: white;");
        Label subtitle = new Label("Installs the mods the SK server requires into your existing launcher.");
        subtitle.setStyle("-fx-text-fill: #c8d3e6;");
        subtitle.setWrapText(true);
        subtitle.setMaxWidth(540);
        headerStatus = new Label("Loading mod list...");
        headerStatus.setStyle("-fx-text-fill: #a0b0d0; -fx-font-size: 11px;");
        header.getChildren().addAll(title, subtitle, headerStatus);

        // --- Center: scrolling content ---
        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox content = new VBox(16);
        content.setPadding(new Insets(20, 24, 20, 24));

        // Launcher cards section
        Label targetsLabel = new Label("Launcher targets");
        targetsLabel.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #374151;");
        VBox cardList = new VBox(10);
        content.getChildren().addAll(targetsLabel, cardList);
        scroll.setContent(content);
        root.setCenter(scroll);

        // --- Installed mods section (hidden until something is installed) ---
        installedModsHeader = new Label("Installed mods");
        installedModsHeader.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #374151;");
        refreshBtn = new Button("Refresh");
        refreshBtn.setOnAction(e -> refreshInstalledMods());
        HBox installedHeader = new HBox(8, installedModsHeader, refreshBtn);
        installedHeader.setAlignment(Pos.CENTER_LEFT);

        installedModsBox = new VBox(6);
        installedModsBox.setVisible(false);
        installedModsBox.setManaged(false);
        content.getChildren().addAll(installedHeader, installedModsBox);

        // --- Footer ---
        VBox footer = new VBox(10);
        footer.setPadding(new Insets(14, 24, 22, 24));
        footer.setStyle("-fx-background-color: #ffffff; -fx-border-color: #d8dde6; -fx-border-width: 1 0 0 0;");

        bar = new ProgressBar(0);
        bar.setPrefWidth(560);
        bar.setPrefHeight(8);

        progressLabel = new Label("Loading...");
        progressLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #555;");

        summaryBox = new VBox(4);
        summaryBox.setVisible(false);

        installBtn = new Button("Install mods");
        installBtn.setPrefWidth(280);
        installBtn.setPrefHeight(44);
        installBtn.setStyle("-fx-background-color: #2b6cb0; -fx-text-fill: white; "
                + "-fx-font-size: 14px; -fx-font-weight: bold;");
        installBtn.setDisable(true);

        Button selectAll = new Button("Select all compatible");
        selectAll.setOnAction(e -> {
            for (CheckBox b : boxes) if (!b.isDisabled()) b.setSelected(true);
        });
        Button clear = new Button("Clear");
        clear.setOnAction(e -> boxes.forEach(b -> b.setSelected(false)));

        HBox actions = new HBox(10, installBtn, selectAll, clear);
        actions.setAlignment(Pos.CENTER_LEFT);

        footer.getChildren().addAll(actions, progressLabel, bar, summaryBox);
        root.setBottom(footer);

        installBtn.setOnAction(e -> startInstall());

        stage.setScene(new Scene(root, 640, 620));
        stage.show();

        new Thread(this::loadManifestAndDetect, "installer-init").start();
    }

    private void loadManifestAndDetect() {
        try {
            manifest = loadManifest();
            Platform.runLater(() -> {
                headerStatus.setText("Modpack: " + manifest.getName()
                        + " - Minecraft " + manifest.getMinecraftVersion()
                        + " + Fabric " + manifest.getFabricLoader());
                detectAndRender();
            });
        } catch (Exception e) {
            Platform.runLater(() -> {
                headerStatus.setText("Failed to load mod list: " + e.getMessage());
                progressLabel.setText("Could not load mod list. Check your internet and try again.");
            });
        }
    }

    private void detectAndRender() {
        detected.clear();
        boxes.clear();
        statusLabels.clear();

        detected.addAll(new LauncherDetector().detectAll());
        String mc = manifest.getMinecraftVersion();

        VBox cardList = (VBox) ((VBox) ((ScrollPane) ((BorderPane) stage.getScene()
                .getRoot()).getCenter()).getContent()).getChildren().get(1);
        cardList.getChildren().clear();
        if (detected.isEmpty()) {
            cardList.getChildren().add(emptyStateCard());
        } else {
            for (DetectedInstall d : detected) {
                cardList.getChildren().add(cardFor(d, mc));
            }
        }

        if (!hasModrinthProfileFor(mc)) {
            cardList.getChildren().add(createModrinthCard(mc));
        }

        boolean hasCompatible = detected.stream().anyMatch(d ->
                d.kind.modCompatible && (d.gameVersion == null || d.gameVersion.equals(mc)));
        installBtn.setDisable(!hasCompatible && !hasModrinthProfileFor(mc));
    }

    private boolean hasModrinthProfileFor(String mc) {
        for (DetectedInstall d : detected) {
            if (d.kind == LauncherKind.MODRINTH && mc.equals(d.gameVersion)) return true;
        }
        return false;
    }

    /** Launcher card with the launcher logo on the left. */
    private Node cardFor(DetectedInstall d, String manifestMc) {
        HBox card = new HBox(12);
        boolean ok = d.kind.modCompatible;
        boolean versionOk = ok && (d.gameVersion == null || d.gameVersion.equals(manifestMc));
        card.setStyle(
            "-fx-background-color: " + (ok ? (versionOk ? "#ffffff" : "#fef3f2") : "#f7f7f9") + ";"
          + "-fx-border-color: "    + (ok ? (versionOk ? "#cbd5e1" : "#fca5a5") : "#e2e8f0") + ";"
          + "-fx-border-radius: 8;"
          + "-fx-background-radius: 8;"
          + "-fx-padding: 12;"
        );
        card.setAlignment(Pos.CENTER_LEFT);

        // Logo
        StackPane logoWrap = new StackPane();
        logoWrap.setMinSize(40, 40);
        logoWrap.setPrefSize(40, 40);
        logoWrap.getChildren().add(LauncherIconFactory.iconFor(d.kind));

        VBox info = new VBox(3);
        info.setMinWidth(220);
        Label name = new Label(d.label != null ? d.label : "?");
        name.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #111827;");
        Label path = new Label(d.modsDir != null ? d.modsDir.toString()
                : (ok ? "(mods folder will be created)" : "(no mods folder)"));
        path.setStyle("-fx-font-size: 11px; -fx-text-fill: #6b7280;");
        path.setWrapText(true);
        if (!versionOk && d.gameVersion != null) {
            Label mismatch = new Label(
                    "Installed MC " + d.gameVersion + " - modpack needs " + manifestMc);
            mismatch.setStyle("-fx-font-size: 11px; -fx-text-fill: #b91c1c; -fx-font-weight: bold;");
            info.getChildren().addAll(name, mismatch, path);
        } else {
            info.getChildren().addAll(name, path);
        }

        VBox right = new VBox(4);
        right.setAlignment(Pos.CENTER_RIGHT);
        CheckBox cb = new CheckBox();
        cb.setSelected(false);
        if (!ok || !versionOk) { cb.setDisable(true); cb.setSelected(false); }
        Label status = new Label("");
        status.setMinWidth(80);
        status.setAlignment(Pos.CENTER_RIGHT);
        status.setStyle("-fx-font-size: 10px; -fx-text-fill: #6b7280;");
        right.getChildren().addAll(cb, status);

        boxes.add(cb);
        statusLabels.add(status);

        card.getChildren().addAll(logoWrap, info, right);
        HBox.setHgrow(info, Priority.ALWAYS);
        return card;
    }

    private Node createModrinthCard(String manifestMc) {
        HBox card = new HBox(12);
        card.setStyle(
            "-fx-background-color: #eff6ff;"
          + "-fx-border-color: #93c5fd;"
          + "-fx-border-radius: 8;"
          + "-fx-background-radius: 8;"
          + "-fx-padding: 12;"
        );
        card.setAlignment(Pos.CENTER_LEFT);

        StackPane logoWrap = new StackPane();
        logoWrap.setMinSize(40, 40);
        logoWrap.setPrefSize(40, 40);
        logoWrap.getChildren().add(LauncherIconFactory.iconFor(LauncherKind.MODRINTH));

        VBox info = new VBox(3);
        info.setMinWidth(220);
        Label name = new Label("Create new Modrinth profile: " + manifest.getName());
        name.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #1e3a8a;");
        Label hint = new Label(
                "No Modrinth profile for Minecraft " + manifestMc + " found. Click + to create one.");
        hint.setStyle("-fx-font-size: 11px; -fx-text-fill: #1e40af;");
        hint.setWrapText(true);
        info.getChildren().addAll(name, hint);

        Button createBtn = new Button("Create profile");
        createBtn.setStyle("-fx-background-color: #2563eb; -fx-text-fill: white;");
        createBtn.setOnAction(e -> createModrinthProfile(manifestMc));

        card.getChildren().addAll(logoWrap, info, createBtn);
        HBox.setHgrow(info, Priority.ALWAYS);
        return card;
    }

    private void createModrinthProfile(String mc) {
        try {
            DetectedInstall newProfile = ModrinthProfileCreator.create(
                    manifest.getName(), mc, manifest.getFabricLoader());
            detected.add(newProfile);
            detectAndRender();
        } catch (Exception ex) {
            new Alert(Alert.AlertType.ERROR, "Could not create profile: " + ex.getMessage()).showAndWait();
        }
    }

    private Node emptyStateCard() {
        VBox card = new VBox(10);
        card.setStyle(
            "-fx-background-color: #ffffff;"
          + "-fx-border-color: #cbd5e1;"
          + "-fx-border-radius: 8;"
          + "-fx-background-radius: 8;"
          + "-fx-padding: 20;"
        );
        Label l = new Label(
            "No Minecraft launchers were detected on this computer.\n\n"
          + "If you have CurseForge or Modrinth installed but they didn't show up,\n"
          + "open them once so they create their folders, then run this installer again.\n\n"
          + "You can also point the installer at any mods folder manually:");
        l.setWrapText(true);
        l.setStyle("-fx-text-fill: #374151;");

        Button browse = new Button("Browse for mods folder...");
        browse.setOnAction(e -> browseForFolder());

        card.getChildren().addAll(l, browse);
        return card;
    }

    private void browseForFolder() {
        DirectoryChooser dc = new DirectoryChooser();
        dc.setTitle("Select your mods folder");
        dc.setInitialDirectory(Path.of(System.getProperty("user.home")).toFile());
        java.io.File chosen = dc.showDialog(stage);
        if (chosen == null) return;
        Path modsDir = chosen.toPath();
        Path target = modsDir.getFileName().toString().equalsIgnoreCase("mods")
                ? modsDir
                : modsDir.resolve("mods");
        DetectedInstall manual = new DetectedInstall(LauncherKind.VANILLA, target,
                "Manual: " + modsDir.getFileName(), null);
        detected.add(manual);
        installBtn.setDisable(false);
        detectAndRender();
    }

    // ---- Install flow (download + copy) ----

    private void startInstall() {
        List<DetectedInstall> targets = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) {
            if (boxes.get(i).isSelected()) targets.add(detected.get(i));
        }
        if (targets.isEmpty()) {
            progressLabel.setText("Tick at least one launcher first.");
            progressLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #b91c1c;");
            return;
        }
        progressLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #555;");

        installBtn.setDisable(true);
        bar.setProgress(-1);
        progressLabel.setText("Resolving " + manifest.getAllMods().size() + " mods...");

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                Path staging = Path.of(System.getProperty("java.io.tmpdir"), "sk-mod-staging");
                if (Files.exists(staging)) deleteRec(staging);
                Files.createDirectories(staging);

                setMessage("Downloading mods from Modrinth...");
                List<ModDownloader.Result> resolved = ModDownloader.downloadAll(manifest, staging);
                long failed = resolved.stream().filter(r -> !r.ok()).count();
                if (failed > 0 && failed == resolved.size()) {
                    throw new IOException("None of the " + resolved.size()
                            + " mods could be downloaded. Check your internet connection.");
                }

                int done = 0;
                List<String> successLines = new ArrayList<>();
                List<String> failedLines = new ArrayList<>();
                DetectedInstall firstOk = null;
                for (DetectedInstall t : targets) {
                    setMessage("Installing into: " + t.label);
                    Report rep;
                    try {
                        rep = ModInjector.inject(t, manifest, staging);
                    } catch (Exception ex) {
                        rep = new Report(t, List.of(), List.of(), ex.getMessage());
                    }
                    final int cardIdx = detected.indexOf(t);
                    final Report finalRep = rep;
                    Platform.runLater(() -> {
                        if (cardIdx >= 0 && cardIdx < statusLabels.size()) {
                            statusLabels.get(cardIdx).setText(finalRep.ok() ? "done" : "failed");
                            statusLabels.get(cardIdx).setStyle(
                                "-fx-font-size: 10px; -fx-text-fill: "
                              + (finalRep.ok() ? "#16a34a;" : "#b91c1c;"));
                        }
                    });
                    done++;
                    final int currentDone = done;
                    Platform.runLater(() -> bar.setProgress(currentDone / (double) targets.size()));
                    if (rep.ok() && firstOk == null) firstOk = t;
                    (rep.ok() ? successLines : failedLines).add(
                        (rep.ok() ? "OK  " : "X   ") + t.label
                        + (rep.ok() ? " (" + rep.copiedFiles.size() + " mods)" : " - " + rep.error)
                    );
                }

                final DetectedInstall activeT = firstOk;
                Platform.runLater(() -> {
                    summaryBox.getChildren().clear();
                    for (String s : successLines) {
                        Label l = new Label(s);
                        l.setStyle("-fx-text-fill: #16a34a;");
                        summaryBox.getChildren().add(l);
                    }
                    for (String s : failedLines) {
                        Label l = new Label(s);
                        l.setStyle("-fx-text-fill: #b91c1c;");
                        summaryBox.getChildren().add(l);
                    }
                    summaryBox.setVisible(true);
                    progressLabel.setText(failedLines.isEmpty()
                            ? "Done! Installed all mods into " + successLines.size() + " location(s)."
                            : "Done with errors - see list below.");
                    installBtn.setDisable(false);
                    installBtn.setText("Close");
                    installBtn.setOnAction(ev -> stage.close());
                    bar.setProgress(1.0);
                    if (activeT != null) {
                        activeTarget = activeT;
                        refreshInstalledMods();
                    }
                });
                return null;
            }
        };
        task.setOnFailed(ev -> {
            installBtn.setDisable(false);
            bar.setProgress(0);
            progressLabel.setText("Error: " + task.getException().getMessage());
            progressLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #b91c1c;");
        });
        Thread t = new Thread(task, "installer");
        t.setDaemon(true);
        t.start();
    }

    // ---- Installed mods panel ----

    private void refreshInstalledMods() {
        if (activeTarget == null) return;
        installedModsBox.setVisible(true);
        installedModsBox.setManaged(true);
        installedModsBox.getChildren().clear();
        installedModsBox.getChildren().add(new Label(
                "Scanning " + activeTarget.label + "..."));

        DetectedInstall target = activeTarget;
        new Thread(() -> {
            try {
                List<InstalledMod> mods = InstalledModScanner.scan(target.modsDir);
                Platform.runLater(() -> renderInstalledMods(mods));
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    installedModsBox.getChildren().clear();
                    Label err = new Label("Scan failed: " + ex.getMessage());
                    err.setStyle("-fx-text-fill: #b91c1c;");
                    installedModsBox.getChildren().add(err);
                });
            }
        }, "mod-scan").start();
    }

    private void renderInstalledMods(List<InstalledMod> mods) {
        installedModsBox.getChildren().clear();
        installedModsHeader.setText("Installed mods in " + activeTarget.label
                + " (" + mods.size() + ")");

        if (mods.isEmpty()) {
            Label empty = new Label("No mods found in this folder.");
            empty.setStyle("-fx-text-fill: #6b7280; -fx-font-style: italic;");
            installedModsBox.getChildren().add(empty);
            return;
        }

        for (InstalledMod mod : mods) {
            installedModsBox.getChildren().add(modRow(mod));
        }

        // Show "Update all" + "Uninstall all" only if there are updates known.
        HBox bulk = new HBox(8);
        Button uninstallAll = new Button("Uninstall all");
        uninstallAll.setOnAction(e -> uninstallAllMods(mods));
        bulk.getChildren().add(uninstallAll);
        installedModsBox.getChildren().add(bulk);

        // Background: check each mod for updates on Modrinth.
        checkForUpdatesAsync(mods);
    }

    private Node modRow(InstalledMod mod) {
        HBox row = new HBox(10);
        row.setStyle(
            "-fx-background-color: #ffffff;"
          + "-fx-border-color: #e5e7eb;"
          + "-fx-border-radius: 6;"
          + "-fx-background-radius: 6;"
          + "-fx-padding: 8;"
        );
        row.setAlignment(Pos.CENTER_LEFT);

        // Icon
        ImageView icon = new ImageView();
        icon.setFitWidth(20);
        icon.setFitHeight(20);
        icon.setPreserveRatio(true);
        row.setUserData(mod);
        loadModIconAsync(icon, mod.slug);

        VBox info = new VBox(2);
        info.setMinWidth(220);
        Label name = new Label(mod.name);
        name.setStyle("-fx-font-size: 13px; -fx-font-weight: bold; -fx-text-fill: #111827;");
        Label ver = new Label(mod.installedVersion);
        ver.setStyle("-fx-font-size: 11px; -fx-text-fill: #6b7280;");
        info.getChildren().addAll(name, ver);

        Label updateBadge = new Label("");
        updateBadge.setStyle("-fx-font-size: 11px; -fx-text-weight: bold; -fx-text-fill: #2563eb;");

        Pane spacer = new Pane();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button updateBtn = new Button("Update");
        updateBtn.setStyle("-fx-background-color: #2563eb; -fx-text-fill: white;");
        updateBtn.setDisable(true); // enabled once we know an update is available
        updateBtn.setOnAction(e -> updateMod(mod, updateBtn));

        Button uninstallBtn = new Button("Uninstall");
        uninstallBtn.setStyle("-fx-background-color: #b91c1c; -fx-text-fill: white;");
        uninstallBtn.setOnAction(e -> uninstallMod(mod, row));

        row.getChildren().addAll(icon, info, updateBadge, spacer, updateBtn, uninstallBtn);
        row.setUserData(new Object[]{mod, updateBadge, updateBtn});
        return row;
    }

    private void loadModIconAsync(ImageView view, String slug) {
        new Thread(() -> {
            Path file = ModrinthLookup.cachedIcon(slug);
            if (file != null) {
                try {
                    Image img = new Image(file.toUri().toString(), 20, 20, true, true);
                    Platform.runLater(() -> view.setImage(img));
                } catch (Exception ignored) {}
            }
        }, "icon-load").start();
    }

    /** Per-row update. */
    private void updateMod(InstalledMod mod, Button btn) {
        btn.setDisable(true);
        btn.setText("Updating...");
        new Thread(() -> {
            try {
                String newVer = ModInstaller.update(mod, manifest.getMinecraftVersion());
                Platform.runLater(() -> {
                    btn.setText("Updated");
                    refreshInstalledMods();
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    btn.setDisable(false);
                    btn.setText("Update");
                    new Alert(Alert.AlertType.ERROR,
                            "Update failed: " + ex.getMessage()).showAndWait();
                });
            }
        }, "mod-update").start();
    }

    /** Per-row uninstall. */
    private void uninstallMod(InstalledMod mod, Node row) {
        try {
            ModInstaller.uninstall(mod);
            installedModsBox.getChildren().remove(row);
        } catch (Exception ex) {
            new Alert(Alert.AlertType.ERROR, "Uninstall failed: " + ex.getMessage()).showAndWait();
        }
    }

    /** Bulk uninstall every mod in the list. */
    private void uninstallAllMods(List<InstalledMod> mods) {
        if (!confirm("Uninstall every mod in this folder?")) return;
        List<InstalledMod> snapshot = new ArrayList<>(mods);
        for (InstalledMod m : snapshot) {
            try { ModInstaller.uninstall(m); } catch (IOException ignored) {}
        }
        refreshInstalledMods();
    }

    /** Background update check. Re-renders rows when results arrive. */
    private void checkForUpdatesAsync(List<InstalledMod> mods) {
        new Thread(() -> {
            String mc = manifest.getMinecraftVersion();
            for (InstalledMod mod : mods) {
                try {
                    // Best-effort: ask Modrinth for the latest version matching mc + fabric.
                    String latest = com.sk.shared.modrinth.ModrinthApi
                            .resolveDownloadUrl(mod.slug, mc, "fabric");
                    // ModrinthApi doesn't expose version number directly, but we
                    // can tell "newer available" by comparing the resolved
                    // filename's embedded version vs installedVersion. Simpler:
                    // assume newer if the resolved download URL ends with a
                    // different filename than the installed JAR.
                    String installed = mod.jarFile.getFileName().toString();
                    if (latest != null && !latest.endsWith(installed)) {
                        mod.updateAvailable = true;
                    }
                } catch (Exception ignored) {}
            }
            Platform.runLater(() -> {
                for (Node n : installedModsBox.getChildren()) {
                    if (n.getUserData() instanceof Object[] arr && arr.length == 3
                            && arr[0] instanceof InstalledMod m) {
                        if (m.updateAvailable) {
                            Label badge = (Label) arr[1];
                            Button btn  = (Button) arr[2];
                            badge.setText("Update available");
                            btn.setDisable(false);
                        }
                    }
                }
            });
        }, "update-check").start();
    }

    private boolean confirm(String msg) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, msg, ButtonType.OK, ButtonType.CANCEL);
        return a.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    // ---- helpers ----

    private void setMessage(String msg) {
        Platform.runLater(() -> progressLabel.setText(msg));
    }

    private ModpackManifest loadManifest() throws IOException, InterruptedException {
        String bakedUrl = readBakedManifestUrl();
        if (!bakedUrl.isEmpty()) return ManifestLoader.fromUrl(bakedUrl);
        Path local = Path.of("modpack.json");
        if (Files.exists(local)) return ManifestLoader.fromFile(local);
        throw new IOException("No mod list URL baked in and no modpack.json found.");
    }

    private String readBakedManifestUrl() {
        try (InputStream in = InstallerApp.class.getResourceAsStream("/sk-config.json")) {
            if (in == null) return "";
            return new com.fasterxml.jackson.databind.ObjectMapper()
                    .readTree(in).path("manifestUrl").asText("");
        } catch (Exception e) { return ""; }
    }

    private void deleteRec(Path p) throws IOException {
        if (Files.isDirectory(p)) {
            try (var s = Files.list(p)) {
                s.forEach(child -> { try { deleteRec(child); } catch (IOException ignored) {} });
            }
        }
        Files.deleteIfExists(p);
    }

    public static void main(String[] args) {
        launch(args);
    }
}
