package com.sk.installer.ui;

import com.sk.installer.detect.DetectedInstall;
import com.sk.installer.detect.LauncherDetector;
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
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * JavaFX GUI for the mod installer. Designed for non-technical players:
 *
 *   1. Player double-clicks the installer .msi / .exe
 *   2. Window opens, auto-detects all Minecraft launchers
 *   3. Player ticks the boxes they want mods installed into
 *   4. Player clicks "Install mods"
 *   5. Progress bar + status line; closes when done
 *
 * The mod list URL is baked into the JAR at build time. No terminal, no
 * arguments, no settings to configure.
 */
public class InstallerApp extends Application {

    private Stage stage;
    private final List<DetectedInstall> detected = new ArrayList<>();
    private final List<CheckBox> boxes = new ArrayList<>();
    private Button installBtn;
    private Label status;
    private ProgressBar bar;

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        stage.setTitle("SK Mod Installer");
        stage.setResizable(false);

        VBox root = new VBox(14);
        root.setPadding(new Insets(24));
        root.setAlignment(Pos.TOP_CENTER);
        root.setPrefWidth(480);

        Label title = new Label("SK Mod Installer");
        title.setFont(Font.font("System", FontWeight.BOLD, 22));

        Label subtitle = new Label("Installs the mods the SK server requires into your existing launcher.");
        subtitle.setWrapText(true);
        subtitle.setMaxWidth(440);
        subtitle.setStyle("-fx-text-alignment: center;");

        Label pickLabel = new Label("Select where to install the mods:");
        pickLabel.setFont(Font.font("System", FontWeight.BOLD, 13));

        VBox list = new VBox(6);
        list.setPadding(new Insets(8));
        list.setStyle("-fx-border-color: #ccc; -fx-border-radius: 6; -fx-background-radius: 6;");

        detected.addAll(new LauncherDetector().detectAll());
        if (detected.isEmpty()) {
            Label none = new Label(
                "No Minecraft launchers were detected on this computer.\n\n"
              + "If you have CurseForge or Modrinth installed but they didn't show up,\n"
              + "open them once so they create their folders, then run this installer again.");
            none.setWrapText(true);
            list.getChildren().add(none);
        } else {
            for (DetectedInstall d : detected) {
                list.getChildren().add(rowFor(d));
            }
        }

        installBtn = new Button("Install mods");
        installBtn.setPrefWidth(240);
        installBtn.setPrefHeight(40);
        installBtn.setStyle("-fx-font-size: 14px; -fx-font-weight: bold;");

        Button selectAll = new Button("Select all");
        selectAll.setOnAction(e -> boxes.forEach(b -> { if (!b.isDisabled()) b.setSelected(true); }));

        Button selectNone = new Button("Clear");
        selectNone.setOnAction(e -> boxes.forEach(b -> b.setSelected(false)));

        HBox selectRow = new HBox(8, selectAll, selectNone);
        selectRow.setAlignment(Pos.CENTER);

        bar = new ProgressBar(0);
        bar.setPrefWidth(440);

        status = new Label("Ready");
        status.setWrapText(true);
        status.setMaxWidth(440);

        installBtn.setOnAction(e -> startInstall());
        installBtn.setDisable(detected.isEmpty() || detected.stream().noneMatch(d -> d.kind.modCompatible));

        root.getChildren().addAll(title, subtitle, pickLabel, list, selectRow,
                installBtn, bar, status);

        stage.setScene(new Scene(root, 520, 460));
        stage.show();
    }

    private CheckBox rowFor(DetectedInstall d) {
        CheckBox cb = new CheckBox();
        String icon = d.kind.modCompatible ? "✓" : "⚠";
        String name = icon + "  " + d.label;
        cb.setText(name);
        if (!d.kind.modCompatible) {
            cb.setDisable(true);
            cb.setSelected(false);
            String reason = switch (d.kind) {
                case LUNAR   -> "Lunar is a utility client and can't load Fabric mods.";
                case BADLION -> "Badlion is a utility client and can't load Fabric mods.";
                default      -> "Not compatible";
            };
            cb.setTooltip(new Tooltip(reason + " Use the SK Launch launcher or add a Fabric profile in CurseForge/Modrinth."));
        }
        boxes.add(cb);
        return cb;
    }

    private void startInstall() {
        List<DetectedInstall> targets = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) {
            if (boxes.get(i).isSelected()) targets.add(detected.get(i));
        }
        if (targets.isEmpty()) {
            status.setText("Tick at least one launcher first.");
            return;
        }

        installBtn.setDisable(true);
        bar.setProgress(-1);
        status.setText("Loading mod list...");

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                ModpackManifest manifest = loadManifest();
                Path staging = Path.of(System.getProperty("java.io.tmpdir"), "sk-mod-staging");
                if (Files.exists(staging)) deleteRec(staging);
                Files.createDirectories(staging);

                setMessage("Resolving mod list for Minecraft " + manifest.getMinecraftVersion() + "...");
                // Resolve + download once into staging
                List<ModDownloader.Result> resolved = ModDownloader.downloadAll(manifest, staging);
                long failed = resolved.stream().filter(r -> !r.ok()).count();
                if (failed > 0 && failed == resolved.size()) {
                    throw new IOException("None of the " + resolved.size() + " mods could be downloaded. Check your internet connection.");
                }

                int done = 0;
                StringBuilder summary = new StringBuilder();
                for (DetectedInstall t : targets) {
                    setMessage("Installing into: " + t.label);
                    Report rep = ModInjector.inject(t, manifest, staging);
                    done++;
                    final int currentDone = done;
                    Platform.runLater(() -> bar.setProgress(currentDone / (double) targets.size()));
                    if (!rep.ok()) {
                        summary.append("\n  ").append(t.label).append(": ").append(rep.error);
                    } else {
                        summary.append("\n  ✓ ").append(t.label).append(" (").append(rep.copiedFiles.size()).append(" mods)");
                    }
                }
                final String done_summary = summary.toString();
                Platform.runLater(() -> {
                    status.setText("Done!" + done_summary);
                    installBtn.setDisable(false);
                    installBtn.setText("Done");
                    installBtn.setOnAction(e -> stage.close());
                });
                return null;
            }
        };
        task.setOnFailed(ev -> {
            installBtn.setDisable(false);
            bar.setProgress(0);
            status.setText("Error: " + task.getException().getMessage());
        });
        Thread t = new Thread(task, "installer");
        t.setDaemon(true);
        t.start();
    }

    private void setMessage(String msg) {
        Platform.runLater(() -> status.setText(msg));
    }

    private ModpackManifest loadManifest() throws IOException, InterruptedException {
        // 1. Baked-in URL
        String bakedUrl = readBakedManifestUrl();
        if (!bakedUrl.isEmpty()) return ManifestLoader.fromUrl(bakedUrl);
        // 2. ./modpack.json next to the JAR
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
            try (var s = Files.list(p)) { s.forEach(child -> { try { deleteRec(child); } catch (IOException ignored) {} }); }
        }
        Files.deleteIfExists(p);
    }

    public static void main(String[] args) {
        launch(args);
    }
}
