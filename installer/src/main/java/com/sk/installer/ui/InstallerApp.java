package com.sk.installer.ui;

import com.sk.installer.detect.DetectedInstall;
import com.sk.installer.detect.LauncherDetector;
import com.sk.installer.detect.LauncherKind;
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
import javafx.scene.paint.Color;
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
 * JavaFX dashboard UI for the mod installer. Designed for non-technical
 * players: every launcher gets a card, you tick the ones you want, then
 * one button does the rest. Progress, status, and a final summary.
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

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        stage.setTitle("SK Mod Installer");
        stage.setResizable(false);

        BorderPane root = new BorderPane();
        root.setPadding(new Insets(0));
        root.setStyle("-fx-background-color: #f4f5f7;");

        // --- Header ---
        VBox header = new VBox(4);
        header.setPadding(new Insets(20, 24, 16, 24));
        header.setStyle("-fx-background-color: #2b3a55;");
        Label title = new Label("SK Mod Installer");
        title.setFont(Font.font("System", FontWeight.BOLD, 22));
        title.setTextFill(Color.WHITE);
        Label subtitle = new Label("Installs the mods the SK server requires into your existing launcher.");
        subtitle.setTextFill(Color.web("#c8d3e6"));
        subtitle.setWrapText(true);
        subtitle.setMaxWidth(540);
        headerStatus = new Label("Detecting your launchers...");
        headerStatus.setTextFill(Color.web("#a0b0d0"));
        headerStatus.setFont(Font.font("System", 11));
        header.getChildren().addAll(title, subtitle, headerStatus);

        // --- Center: launcher cards ---
        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox cardList = new VBox(10);
        cardList.setPadding(new Insets(20, 24, 20, 24));

        detected.addAll(new LauncherDetector().detectAll());
        if (detected.isEmpty()) {
            cardList.getChildren().add(emptyStateCard());
            headerStatus.setText("No Minecraft launchers found");
        } else {
            headerStatus.setText(detected.size() + " launcher(s) detected");
            for (DetectedInstall d : detected) {
                cardList.getChildren().add(cardFor(d));
            }
        }
        scroll.setContent(cardList);
        root.setCenter(scroll);

        // --- Footer: progress + actions ---
        VBox footer = new VBox(10);
        footer.setPadding(new Insets(14, 24, 22, 24));
        footer.setStyle("-fx-background-color: #ffffff; -fx-border-color: #d8dde6; -fx-border-width: 1 0 0 0;");

        bar = new ProgressBar(0);
        bar.setPrefWidth(560);
        bar.setPrefHeight(8);

        progressLabel = new Label("Ready");
        progressLabel.setFont(Font.font("System", 12));
        progressLabel.setTextFill(Color.web("#555"));

        summaryBox = new VBox(4);
        summaryBox.setVisible(false);

        installBtn = new Button("Install mods");
        installBtn.setPrefWidth(280);
        installBtn.setPrefHeight(44);
        installBtn.setFont(Font.font("System", FontWeight.BOLD, 14));
        installBtn.setStyle("-fx-background-color: #2b6cb0; -fx-text-fill: white;");
        installBtn.setDisable(detected.isEmpty()
                || detected.stream().noneMatch(d -> d.kind.modCompatible));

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
    }

    /** A launcher as a card with checkbox, name, version, and mod folder path. */
    private Node cardFor(DetectedInstall d) {
        HBox card = new HBox(14);
        boolean ok = d.kind.modCompatible;
        card.setStyle(
            "-fx-background-color: " + (ok ? "#ffffff" : "#f7f7f9") + ";"
          + "-fx-border-color: "    + (ok ? "#cbd5e1" : "#e2e8f0") + ";"
          + "-fx-border-radius: 8;"
          + "-fx-background-radius: 8;"
          + "-fx-padding: 14;"
        );
        card.setAlignment(Pos.CENTER_LEFT);

        // Left: dot indicator (avoids unicode-render issues on some systems)
        Label dot = new Label(ok ? "●" : "▲");
        dot.setMinWidth(28);
        dot.setPrefWidth(28);
        dot.setAlignment(Pos.CENTER);
        dot.setStyle(
            "-fx-font-size: 18px;"
          + "-fx-font-weight: bold;"
          + "-fx-text-fill: " + (ok ? "#22c55e" : "#f59e0b") + ";"
        );

        // Center: name + path
        VBox info = new VBox(3);
        info.setMinWidth(200);
        Label name = new Label(d.label != null ? d.label : "?");
        name.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #111827;");
        Label path = new Label(d.modsDir != null ? d.modsDir.toString() : "(no mods folder)");
        path.setStyle("-fx-font-size: 11px; -fx-text-fill: #6b7280;");
        path.setWrapText(true);
        info.getChildren().addAll(name, path);

        // Right: checkbox + per-card status label
        VBox right = new VBox(4);
        right.setAlignment(Pos.CENTER_RIGHT);
        CheckBox cb = new CheckBox();
        cb.setSelected(false);
        if (!ok) {
            cb.setDisable(true);
            cb.setSelected(false);
            String reason = switch (d.kind) {
                case LUNAR   -> "Lunar is a utility client and can't load Fabric mods.";
                case BADLION -> "Badlion is a utility client and can't load Fabric mods.";
                default      -> "Not compatible";
            };
            cb.setTooltip(new Tooltip(reason));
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

    private Node emptyStateCard() {
        VBox card = new VBox(10);
        card.setStyle(
            "-fx-background-color: #ffffff;" +
            "-fx-border-color: #cbd5e1;" +
            "-fx-border-radius: 8;" +
            "-fx-background-radius: 8;" +
            "-fx-padding: 20;"
        );
        Label l = new Label(
            "No Minecraft launchers were detected on this computer.\n\n"
          + "If you have CurseForge or Modrinth installed but they didn't show up,\n"
          + "open them once so they create their folders, then run this installer again.\n\n"
          + "You can also point the installer at any mods folder manually:");
        l.setWrapText(true);
        l.setTextFill(Color.web("#374151"));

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
                "Manual: " + modsDir.getFileName());
        detected.add(manual);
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
            cardList.getChildren().add(cardFor(d));
        }
        installBtn.setDisable(detected.isEmpty()
                || detected.stream().noneMatch(d -> d.kind.modCompatible));
    }

    private void startInstall() {
        List<DetectedInstall> targets = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) {
            if (boxes.get(i).isSelected()) targets.add(detected.get(i));
        }
        if (targets.isEmpty()) {
            progressLabel.setText("Tick at least one launcher first.");
            progressLabel.setTextFill(Color.web("#b91c1c"));
            return;
        }
        progressLabel.setTextFill(Color.web("#555"));

        installBtn.setDisable(true);
        bar.setProgress(-1);
        progressLabel.setText("Loading mod list...");

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                ModpackManifest manifest = loadManifest();
                Path staging = Path.of(System.getProperty("java.io.tmpdir"), "sk-mod-staging");
                if (Files.exists(staging)) deleteRec(staging);
                Files.createDirectories(staging);

                setMessage("Resolving mod list for Minecraft " + manifest.getMinecraftVersion() + "...");
                List<ModDownloader.Result> resolved = ModDownloader.downloadAll(manifest, staging);
                long failed = resolved.stream().filter(r -> !r.ok()).count();
                if (failed > 0 && failed == resolved.size()) {
                    throw new IOException("None of the " + resolved.size()
                            + " mods could be downloaded. Check your internet connection.");
                }

                int done = 0;
                List<String> successLines = new ArrayList<>();
                List<String> failedLines = new ArrayList<>();
                for (int i = 0; i < targets.size(); i++) {
                    DetectedInstall t = targets.get(i);
                    setMessage("Installing into: " + t.label);
                    Report rep;
                    try {
                        rep = ModInjector.inject(t, manifest, staging);
                    } catch (Exception ex) {
                        rep = new Report(t, List.of(), List.of(), ex.getMessage());
                    }
                    final int cardIdx = detected.indexOf(t);
                    final Report finalRep = rep;
                    final String line = finalRep.ok()
                            ? "✓  " + t.label + " (" + finalRep.copiedFiles.size() + " mods)"
                            : "✗  " + t.label + " - " + finalRep.error;
                    Platform.runLater(() -> {
                        if (cardIdx >= 0 && cardIdx < statusLabels.size()) {
                            statusLabels.get(cardIdx).setText(finalRep.ok() ? "done" : "failed");
                            statusLabels.get(cardIdx).setTextFill(finalRep.ok()
                                    ? Color.web("#22c55e") : Color.web("#b91c1c"));
                        }
                    });
                    done++;
                    final int currentDone = done;
                    Platform.runLater(() -> bar.setProgress(currentDone / (double) targets.size()));
                    (rep.ok() ? successLines : failedLines).add(line);
                }

                Platform.runLater(() -> {
                    summaryBox.getChildren().clear();
                    for (String s : successLines) {
                        Label l = new Label(s);
                        l.setTextFill(Color.web("#16a34a"));
                        summaryBox.getChildren().add(l);
                    }
                    for (String s : failedLines) {
                        Label l = new Label(s);
                        l.setTextFill(Color.web("#b91c1c"));
                        summaryBox.getChildren().add(l);
                    }
                    summaryBox.setVisible(true);
                    progressLabel.setText(failedLines.isEmpty()
                            ? "Done! All selected launchers have the mods installed."
                            : "Done with errors — see list below.");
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
            progressLabel.setTextFill(Color.web("#b91c1c"));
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
