package com.sk.installer.ui;

import com.sk.installer.detect.DetectedInstall;
import com.sk.installer.detect.LauncherDetector;
import com.sk.installer.detect.LauncherKind;
import com.sk.installer.detect.ModrinthProfileCreator;
import com.sk.installer.inject.ModInjector;
import com.sk.installer.inject.ModInjector.Report;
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
 * JavaFX dashboard for the mod installer. Designed for non-technical players.
 * Each launcher is a card with name, version, and mod folder. If no Modrinth
 * profile matches the manifest's Minecraft version, the user can create one
 * with one click. The installer refuses to install into a target whose MC
 * version doesn't match the manifest.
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

        // --- Center: launcher cards ---
        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox cardList = new VBox(10);
        cardList.setPadding(new Insets(20, 24, 20, 24));
        scroll.setContent(cardList);
        root.setCenter(scroll);

        // --- Footer: progress + actions ---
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
        installBtn.setDisable(true); // re-enabled after manifest loads

        Button selectAll = new Button("Select all compatible");
        selectAll.setOnAction(e -> {
            for (CheckBox b : boxes) {
                if (!b.isDisabled()) b.setSelected(true);
            }
        });
        Button clear = new Button("Clear");
        clear.setOnAction(e -> boxes.forEach(b -> b.setSelected(false)));

        HBox actions = new HBox(10, installBtn, selectAll, clear);
        actions.setAlignment(Pos.CENTER_LEFT);

        footer.getChildren().addAll(actions, progressLabel, bar, summaryBox);
        root.setBottom(footer);

        installBtn.setOnAction(e -> startInstall());

        stage.setScene(new Scene(root, 620, 560));
        stage.show();

        // Load manifest + detected launchers on a background thread.
        new Thread(this::loadManifestAndDetect, "installer-init").start();
    }

    private void loadManifestAndDetect() {
        try {
            manifest = loadManifest();
            Platform.runLater(() -> {
                String mc = manifest.getMinecraftVersion();
                String loader = manifest.getFabricLoader();
                headerStatus.setText("Modpack: " + manifest.getName()
                        + " - Minecraft " + mc + " + Fabric " + loader);
                detectAndRender(mc);
            });
        } catch (Exception e) {
            Platform.runLater(() -> {
                headerStatus.setText("Failed to load mod list: " + e.getMessage());
                progressLabel.setText("Could not load mod list. Check your internet and try again.");
            });
        }
    }

    private void detectAndRender(String manifestMc) {
        detected.clear();
        boxes.clear();
        statusLabels.clear();

        detected.addAll(new LauncherDetector().detectAll());
        boolean hasCompatible = false;
        for (DetectedInstall d : detected) {
            if (d.kind.modCompatible
                    && (d.gameVersion == null || d.gameVersion.equals(manifestMc))) {
                hasCompatible = true;
            }
        }

        VBox cardList = (VBox) ((ScrollPane) ((BorderPane) stage.getScene().getRoot())
                .getCenter()).getContent();
        cardList.getChildren().clear();
        if (detected.isEmpty()) {
            cardList.getChildren().add(emptyStateCard());
        } else {
            for (DetectedInstall d : detected) {
                cardList.getChildren().add(cardFor(d, manifestMc));
            }
        }

        // Offer "Create Modrinth profile" if none exists with the right MC version.
        if (!hasModrinthProfileFor(manifestMc)) {
            cardList.getChildren().add(createModrinthCard(manifestMc));
        }

        installBtn.setDisable(!hasCompatible && !hasModrinthProfileFor(manifestMc));
    }

    private boolean hasModrinthProfileFor(String mc) {
        for (DetectedInstall d : detected) {
            if (d.kind == LauncherKind.MODRINTH && mc.equals(d.gameVersion)) return true;
        }
        return false;
    }

    /** A launcher as a card with checkbox, name, MC version, and mod folder path. */
    private Node cardFor(DetectedInstall d, String manifestMc) {
        HBox card = new HBox(14);
        boolean ok = d.kind.modCompatible;
        boolean versionOk = ok && (d.gameVersion == null || d.gameVersion.equals(manifestMc));
        card.setStyle(
            "-fx-background-color: " + (ok ? (versionOk ? "#ffffff" : "#fef3f2") : "#f7f7f9") + ";"
          + "-fx-border-color: "    + (ok ? (versionOk ? "#cbd5e1" : "#fca5a5") : "#e2e8f0") + ";"
          + "-fx-border-radius: 8;"
          + "-fx-background-radius: 8;"
          + "-fx-padding: 14;"
        );
        card.setAlignment(Pos.CENTER_LEFT);

        Label dot = new Label(ok ? (versionOk ? "●" : "x") : "▲");
        dot.setMinWidth(28);
        dot.setPrefWidth(28);
        dot.setAlignment(Pos.CENTER);
        dot.setStyle(
            "-fx-font-size: 18px; -fx-font-weight: bold;"
          + "-fx-text-fill: " + (ok ? (versionOk ? "#22c55e" : "#b91c1c") : "#f59e0b") + ";"
        );

        VBox info = new VBox(3);
        info.setMinWidth(200);
        Label name = new Label(d.label != null ? d.label : "?");
        name.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #111827;");
        String pathStr = d.modsDir != null ? d.modsDir.toString()
                : (ok ? "(mods folder will be created)" : "(no mods folder)");
        Label path = new Label(pathStr);
        path.setStyle("-fx-font-size: 11px; -fx-text-fill: #6b7280;");
        path.setWrapText(true);
        if (!versionOk && d.gameVersion != null) {
            Label mismatch = new Label(
                    "Minecraft " + d.gameVersion + " installed, but modpack needs " + manifestMc);
            mismatch.setStyle("-fx-font-size: 11px; -fx-text-fill: #b91c1c; -fx-font-weight: bold;");
            info.getChildren().addAll(name, mismatch, path);
        } else {
            info.getChildren().addAll(name, path);
        }

        VBox right = new VBox(4);
        right.setAlignment(Pos.CENTER_RIGHT);
        CheckBox cb = new CheckBox();
        cb.setSelected(false);
        if (!ok || !versionOk) {
            cb.setDisable(true);
            cb.setSelected(false);
        }
        Label status = new Label("");
        status.setMinWidth(80);
        status.setAlignment(Pos.CENTER_RIGHT);
        status.setStyle("-fx-font-size: 10px; -fx-text-fill: #6b7280;");
        right.getChildren().addAll(cb, status);

        boxes.add(cb);
        statusLabels.add(status);

        card.getChildren().addAll(dot, info, right);
        HBox.setHgrow(info, Priority.ALWAYS);
        return card;
    }

    /** Card offering to create a new Modrinth profile with the manifest's MC version. */
    private Node createModrinthCard(String manifestMc) {
        HBox card = new HBox(14);
        card.setStyle(
            "-fx-background-color: #eff6ff;"
          + "-fx-border-color: #93c5fd;"
          + "-fx-border-radius: 8;"
          + "-fx-background-radius: 8;"
          + "-fx-padding: 14;"
        );
        card.setAlignment(Pos.CENTER_LEFT);

        Label plus = new Label("+");
        plus.setMinWidth(28);
        plus.setPrefWidth(28);
        plus.setAlignment(Pos.CENTER);
        plus.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #2563eb;");

        VBox info = new VBox(3);
        info.setMinWidth(200);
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

        card.getChildren().addAll(plus, info, createBtn);
        HBox.setHgrow(info, Priority.ALWAYS);
        return card;
    }

    private void createModrinthProfile(String mc) {
        try {
            DetectedInstall newProfile = ModrinthProfileCreator.create(
                    manifest.getName(), mc, manifest.getFabricLoader());
            detected.add(newProfile);
            detectAndRender(mc); // rebuild cards
        } catch (Exception ex) {
            Alert a = new Alert(Alert.AlertType.ERROR, "Could not create profile: " + ex.getMessage());
            a.showAndWait();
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
        refreshCardList();
    }

    private void refreshCardList() {
        BorderPane root = (BorderPane) stage.getScene().getRoot();
        ScrollPane scroll = (ScrollPane) root.getCenter();
        VBox cardList = (VBox) scroll.getContent();
        cardList.getChildren().clear();
        boxes.clear();
        statusLabels.clear();
        for (DetectedInstall d : detected) {
            cardList.getChildren().add(cardFor(d, manifest != null ? manifest.getMinecraftVersion() : null));
        }
        installBtn.setDisable(detected.stream().noneMatch(d ->
                d.kind.modCompatible && (d.gameVersion == null
                        || (manifest != null && d.gameVersion.equals(manifest.getMinecraftVersion())))));
    }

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
                    (rep.ok() ? successLines : failedLines).add(
                        (rep.ok() ? "OK  " : "X   ") + t.label
                        + (rep.ok() ? " (" + rep.copiedFiles.size() + " mods)" : " - " + rep.error)
                    );
                }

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
