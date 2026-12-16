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

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * SK Mod Installer dashboard. Single window with three zones:
 *   1. Launcher cards (top) - each with a logo, MC version, mod folder path
 *   2. Installed-mods panel (middle) - shows every mod in the chosen folder
 *      with icon + version, plus per-row Update / Uninstall buttons
 *   3. Footer - Install button + progress bar + status line
 *
 * If no Modrinth profile matches the manifest's Minecraft version, we show a
 * "Open Modrinth" prompt - we can't reliably create Modrinth profiles because
 * Modrinth's source of truth is a SQLite database, not the JSON files.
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
    private LauncherDetector detector;

    private VBox installedModsBox;
    private Label installedModsHeader;
    private DetectedInstall activeTarget;

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        this.detector = new LauncherDetector();
        stage.setTitle("SK Mod Installer");
        stage.setResizable(false);

        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color: #f4f5f7;");

        root.setTop(buildHeader());
        root.setCenter(buildCenter());
        root.setBottom(buildFooter());

        stage.setScene(new Scene(root, 660, 660));
        stage.show();

        new Thread(this::loadManifestAndDetect, "installer-init").start();
    }

    // ---- Header / Footer / Center scaffolding ----

    private VBox buildHeader() {
        VBox header = new VBox(4);
        header.setPadding(new Insets(20, 24, 16, 24));
        header.setStyle("-fx-background-color: #2b3a55;");
        Label title = new Label("SK Mod Installer");
        title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: white;");
        Label subtitle = new Label("Installs and manages the mods the SK server requires.");
        subtitle.setStyle("-fx-text-fill: #c8d3e6;");
        subtitle.setWrapText(true);
        subtitle.setMaxWidth(560);
        headerStatus = new Label("Loading mod list...");
        headerStatus.setStyle("-fx-text-fill: #a0b0d0; -fx-font-size: 11px;");
        header.getChildren().addAll(title, subtitle, headerStatus);
        return header;
    }

    private ScrollPane buildCenter() {
        ScrollPane scroll = new ScrollPane();
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        VBox content = new VBox(18);
        content.setPadding(new Insets(20, 24, 20, 24));

        Label targetsLabel = sectionLabel("Launcher targets");
        VBox cardList = new VBox(10);
        content.getChildren().addAll(targetsLabel, cardList);
        content.getChildren().add(buildInstalledModsSection());

        scroll.setContent(content);
        return scroll;
    }

    private Node buildInstalledModsSection() {
        installedModsHeader = sectionLabel("Installed mods");
        Button refresh = new Button("Refresh");
        refresh.setOnAction(e -> refreshInstalledMods());
        HBox header = new HBox(10, installedModsHeader, refresh);
        header.setAlignment(Pos.CENTER_LEFT);

        installedModsBox = new VBox(6);
        installedModsBox.setVisible(false);
        installedModsBox.setManaged(false);

        VBox section = new VBox(8, header, installedModsBox);
        return section;
    }

    private VBox buildFooter() {
        VBox footer = new VBox(10);
        footer.setPadding(new Insets(14, 24, 22, 24));
        footer.setStyle("-fx-background-color: #ffffff; -fx-border-color: #d8dde6; -fx-border-width: 1 0 0 0;");

        bar = new ProgressBar(0);
        bar.setPrefWidth(600);
        bar.setPrefHeight(8);

        progressLabel = new Label("Loading...");
        progressLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #555;");
        progressLabel.setWrapText(true);
        progressLabel.setMaxWidth(600);
        // Click to copy status text to clipboard - handy for debugging.
        progressLabel.setOnMouseClicked(e -> {
            if (progressLabel.getText() != null && !progressLabel.getText().isBlank()) {
                javafx.scene.input.ClipboardContent cc = new javafx.scene.input.ClipboardContent();
                cc.putString(progressLabel.getText());
                javafx.scene.input.Clipboard.getSystemClipboard().setContent(cc);
            }
        });

        summaryBox = new VBox(4);
        summaryBox.setVisible(false);

        installBtn = new Button("Install mods");
        installBtn.setPrefWidth(280);
        installBtn.setPrefHeight(44);
        installBtn.setStyle("-fx-background-color: #2b6cb0; -fx-text-fill: white; "
                + "-fx-font-size: 14px; -fx-font-weight: bold;");
        installBtn.setOnAction(e -> startInstall());
        // Always enabled once UI is up; show a helpful error on click if no
        // valid targets are ticked.
        installBtn.setDisable(true);

        Button selectAll = new Button("Select all");
        selectAll.setOnAction(e -> boxes.forEach(b -> { if (!b.isDisabled()) b.setSelected(true); }));
        Button clear = new Button("Clear");
        clear.setOnAction(e -> boxes.forEach(b -> b.setSelected(false)));

        Button createProfile = new Button("Create Modrinth profile");
        createProfile.setStyle("-fx-background-color: #1d4ed8; -fx-text-fill: white;");
        createProfile.setOnAction(e -> createModrinthProfileFromFooter());
        createProfile.setTooltip(new Tooltip(
                "Create a new Modrinth instance for the current modpack's Minecraft + Fabric version. "
              + "Writes to Modrinth's database directly (close Modrinth first if it's running)."));

        HBox actions = new HBox(10, installBtn, selectAll, clear);
        actions.setAlignment(Pos.CENTER_LEFT);

        HBox actions2 = new HBox(10, createProfile);
        actions2.setAlignment(Pos.CENTER_LEFT);

        VBox actionsStack = new VBox(8, actions, actions2);
        footer.getChildren().addAll(actionsStack, progressLabel, bar, summaryBox);
        return footer;
    }

    private void createModrinthProfileFromFooter() {
        if (manifest == null) {
            showError("Modpack not loaded yet", "Wait for the mod list to load, then try again.");
            return;
        }
        createModrinthProfile(manifest.getMinecraftVersion());
    }

    private Label sectionLabel(String text) {
        Label l = new Label(text);
        l.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #374151;");
        return l;
    }

    // ---- Manifest + detection ----

    private void loadManifestAndDetect() {
        Platform.runLater(() -> {
            progressLabel.setText("Downloading mod list...");
            progressLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #555;");
        });
        try {
            manifest = loadManifest();
            Platform.runLater(() -> {
                headerStatus.setText("Modpack: " + manifest.getName()
                        + " - Minecraft " + manifest.getMinecraftVersion()
                        + " + Fabric " + manifest.getFabricLoader());
                progressLabel.setText("Detecting Minecraft launchers...");
                try {
                    detectAndRender();
                    progressLabel.setText("Ready");
                    progressLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #16a34a;");
                } catch (Exception e) {
                    progressLabel.setText("Detection error: " + e.getMessage());
                    progressLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #b91c1c;");
                }
            });
        } catch (Exception e) {
            final String msg = e.getMessage() != null ? e.getMessage() : e.toString();
            Platform.runLater(() -> {
                headerStatus.setText("Failed to load mod list");
                progressLabel.setText("Could not load mod list: " + msg);
                progressLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #b91c1c;");
                showManifestLoadError(msg);
            });
        }
    }

    /** Pops a dialog explaining why the manifest fetch failed and what to do about it. */
    private void showManifestLoadError(String details) {
        Alert a = new Alert(Alert.AlertType.ERROR);
        a.setTitle("Couldn't load the mod list");
        a.setHeaderText("The modpack.json could not be downloaded");
        a.setContentText(
            "Most common causes:\n"
          + "  - The manifest URL points at a private GitHub repo. It MUST be public.\n"
          + "  - The URL was typed wrong or no longer exists.\n"
          + "  - No internet connection.\n\n"
          + "Technical details:\n" + details);
        a.getDialogPane().setPrefWidth(520);
        // Add a 'Copy details' button so you can share the error easily.
        ButtonType copyBtn = new ButtonType("Copy details");
        a.getButtonTypes().add(copyBtn);
        a.showAndWait().ifPresent(bt -> {
            if (bt == copyBtn) {
                javafx.scene.input.ClipboardContent cc = new javafx.scene.input.ClipboardContent();
                cc.putString(details);
                javafx.scene.input.Clipboard.getSystemClipboard().setContent(cc);
            }
        });
    }

    private void detectAndRender() {
        detected.clear();
        boxes.clear();
        statusLabels.clear();

        detected.addAll(detector.detectAll());
        String mc = manifest.getMinecraftVersion();

        VBox cardList = cardListContainer();
        cardList.getChildren().clear();
        if (detected.isEmpty()) {
            cardList.getChildren().add(emptyStateCard());
        } else {
            for (DetectedInstall d : detected) {
                cardList.getChildren().add(cardFor(d, mc));
            }
        }

        // If Modrinth is installed but no profile matches our MC version,
        // show a card asking the user to open Modrinth and create one.
        if (detector.isModrinthInstalled() && !hasModrinthProfileFor(mc)) {
            cardList.getChildren().add(modrinthPromptCard(mc));
        }

        boolean hasUsable = detected.stream().anyMatch(d -> d.kind.modCompatible && d.modsDir != null);
        // Always enable the button when there are usable targets - even if
        // versions don't match, the user can force-install (we'll warn).
        installBtn.setDisable(!hasUsable);
    }

    private VBox cardListContainer() {
        // Center > ScrollPane > VBox > [Label, VBox cards]
        return (VBox) ((VBox) ((ScrollPane) ((BorderPane) stage.getScene()
                .getRoot()).getCenter()).getContent()).getChildren().get(1);
    }

    private boolean hasModrinthProfileFor(String mc) {
        for (DetectedInstall d : detected) {
            if (d.kind == LauncherKind.MODRINTH && mc.equals(d.gameVersion)) return true;
        }
        return false;
    }

    // ---- Launcher cards ----

    /** Launcher card with the launcher logo on the left. */
    private Node cardFor(DetectedInstall d, String manifestMc) {
        HBox card = new HBox(12);
        boolean ok = d.kind.modCompatible;
        // Version is OK if gameVersion matches OR any installed version matches.
        boolean versionOk = ok && d.hasVersion(manifestMc);
        card.setStyle(
            "-fx-background-color: " + (ok ? (versionOk ? "#ffffff" : "#fef3f2") : "#f7f7f9") + ";"
          + "-fx-border-color: "    + (ok ? (versionOk ? "#cbd5e1" : "#fca5a5") : "#e2e8f0") + ";"
          + "-fx-border-radius: 8;"
          + "-fx-background-radius: 8;"
          + "-fx-padding: 12;"
        );
        card.setAlignment(Pos.CENTER_LEFT);

        StackPane logoWrap = new StackPane();
        logoWrap.setMinSize(44, 44);
        logoWrap.setPrefSize(44, 44);
        logoWrap.getChildren().add(LauncherIconFactory.iconFor(d.kind));

        VBox info = new VBox(3);
        info.setMinWidth(240);
        Label name = new Label(d.label != null ? d.label : "?");
        name.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #111827;");
        Label path = new Label(d.modsDir != null ? d.modsDir.toString()
                : (ok ? "(mods folder will be created)" : "(no mods folder)"));
        path.setStyle("-fx-font-size: 11px; -fx-text-fill: #6b7280;");
        path.setWrapText(true);
        info.getChildren().addAll(name, path);

        // List every installed Minecraft version (vanilla only).
        if (!d.installedVersions.isEmpty()) {
            Label versionsLabel = new Label(
                    "Installed versions: " + String.join(", ", d.installedVersions));
            versionsLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #374151;");
            versionsLabel.setWrapText(true);
            info.getChildren().add(versionsLabel);
        }

        if (!versionOk && d.gameVersion != null && !d.installedVersions.contains(manifestMc)) {
            Label mismatch = new Label(
                    "Modpack needs MC " + manifestMc + " - not installed here.");
            mismatch.setStyle("-fx-font-size: 11px; -fx-text-fill: #b91c1c; -fx-font-weight: bold;");
            info.getChildren().add(mismatch);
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

    /** Card prompting the user to create or find a Modrinth profile. */
    private Node modrinthPromptCard(String manifestMc) {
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
        logoWrap.setMinSize(44, 44);
        logoWrap.setPrefSize(44, 44);
        logoWrap.getChildren().add(LauncherIconFactory.iconFor(LauncherKind.MODRINTH));

        VBox info = new VBox(3);
        info.setMinWidth(220);
        Label name = new Label("Create a Modrinth profile for MC " + manifestMc);
        name.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #1e3a8a;");
        Label hint = new Label(
                "Click 'Create profile' and we'll add it directly to Modrinth. If Modrinth is "
              + "running, close it first so we can update its database.");
        hint.setStyle("-fx-font-size: 11px; -fx-text-fill: #1e40af;");
        hint.setWrapText(true);
        info.getChildren().addAll(name, hint);

        VBox actions = new VBox(6);
        actions.setAlignment(Pos.CENTER_RIGHT);
        Button createBtn = new Button("Create profile");
        createBtn.setStyle("-fx-background-color: #2563eb; -fx-text-fill: white; -fx-font-weight: bold;");
        createBtn.setPrefWidth(140);
        createBtn.setOnAction(e -> createModrinthProfile(manifestMc));
        Button openBtn = new Button("Open Modrinth");
        openBtn.setOnAction(e -> openModrinth());
        Button refreshBtn = new Button("Refresh");
        refreshBtn.setOnAction(e -> detectAndRender());
        actions.getChildren().addAll(createBtn, openBtn, refreshBtn);

        card.getChildren().addAll(logoWrap, info, actions);
        HBox.setHgrow(info, Priority.ALWAYS);
        return card;
    }

    private void openModrinth() {
        File exe = detector.findModrinthExecutable();
        if (exe != null) {
            try {
                Desktop.getDesktop().open(exe);
                progressLabel.setText("Opened Modrinth - create the profile, then click Refresh.");
                progressLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #1e40af;");
            } catch (IOException ex) {
                showError("Couldn't launch Modrinth", ex.getMessage());
            }
        } else if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            try {
                Desktop.getDesktop().browse(URI.create("https://modrinth.com/app"));
                progressLabel.setText("Opened Modrinth in your browser - install the app if needed, then refresh.");
            } catch (IOException ex) {
                showError("Couldn't open Modrinth", ex.getMessage());
            }
        } else {
            showError("Modrinth not found",
                    "Install Modrinth from https://modrinth.com/app then run this installer again.");
        }
    }

    private void createModrinthProfile(String mc) {
        try {
            ModrinthProfileCreator.Result result = ModrinthProfileCreator.create(
                    manifest.getName(), mc, manifest.getFabricLoader());
            detected.add(result.install);
            detectAndRender();

            if (result.verified) {
                progressLabel.setText("Created Modrinth profile '" + manifest.getName()
                        + "' (in app.db + mods folder). Open Modrinth to see it.");
            } else if (result.dbWritten) {
                progressLabel.setText("Profile written to disk. SQLite said success but "
                        + "the row isn't visible - close and reopen Modrinth.");
            } else {
                progressLabel.setText("Profile folder created. Couldn't register in Modrinth's DB: "
                        + (result.sqliteError != null ? result.sqliteError : "unknown"));
            }
            progressLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: " +
                    (result.verified ? "#16a34a;" : "#b91c1c;"));
        } catch (Exception ex) {
            showError("Couldn't create profile",
                    "Failed to create the Modrinth profile.\n\n"
                  + "If Modrinth is currently running, close it first (it locks app.db), "
                  + "then click Create profile again.\n\n"
                  + "Details: " + ex.getMessage());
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
          + "open them once so they create their folders, then click Refresh.\n\n"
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
        File chosen = dc.showDialog(stage);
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

    // ---- Install flow ----

    private void startInstall() {
        List<DetectedInstall> targets = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) {
            if (boxes.get(i).isSelected()) targets.add(detected.get(i));
        }
        if (targets.isEmpty()) {
            showError("Nothing selected",
                    "Tick at least one launcher card on the left, then click Install mods again.\n\n"
                  + "If no launchers are detected, click Browse... to point at a mods folder manually.");
            return;
        }

        // Warn if any ticked target has a version mismatch - but still let them proceed.
        String manifestMc = manifest.getMinecraftVersion();
        List<DetectedInstall> mismatched = new ArrayList<>();
        for (DetectedInstall t : targets) {
            if (!t.hasVersion(manifestMc)) mismatched.add(t);
        }
        if (!mismatched.isEmpty()) {
            StringBuilder sb = new StringBuilder(
                    "These targets are ticked but their Minecraft version doesn't match the modpack:\n\n");
            for (DetectedInstall t : mismatched) {
                sb.append("- ").append(t.label)
                  .append("  (installed: ").append(t.gameVersion)
                  .append(", needs: ").append(manifestMc).append(")\n");
            }
            sb.append("\nThe mods may not load correctly if you continue. Install anyway?");
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, sb.toString(),
                    ButtonType.YES, ButtonType.NO);
            confirm.setHeaderText("Minecraft version mismatch");
            if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
                return;
            }
        }

        progressLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #555;");
        installBtn.setDisable(true);
        bar.setProgress(-1);
        progressLabel.setText("Resolving " + manifest.getAllMods().size() + " mods from Modrinth...");

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                Path staging = Path.of(System.getProperty("java.io.tmpdir"), "sk-mod-staging");
                if (Files.exists(staging)) deleteRec(staging);
                Files.createDirectories(staging);

                setMessage("Downloading " + manifest.getAllMods().size() + " mods from Modrinth...");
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
                    setMessage("Installing into " + t.label + "  (" + (done + 1) + "/" + targets.size() + ")");
                    Report rep;
                    try {
                        // Bypass version mismatch in injector if user already confirmed.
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
                        (rep.ok() ? "OK   " : "X    ") + t.label
                        + (rep.ok() ? "  (" + rep.copiedFiles.size() + " mods)" : "  -  " + rep.error)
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
                            ? "Installed " + successLines.size() + " location(s)."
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

    // ---- Installed-mods panel ----

    private void refreshInstalledMods() {
        if (activeTarget == null) {
            // Default to the first compatible detected target if none chosen yet.
            for (DetectedInstall d : detected) {
                if (d.kind.modCompatible && d.modsDir != null) {
                    activeTarget = d;
                    break;
                }
            }
        }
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

        HBox bulk = new HBox(8);
        Button updateAll = new Button("Update all");
        updateAll.setOnAction(e -> updateAllMods(mods));
        Button uninstallAll = new Button("Uninstall all");
        uninstallAll.setStyle("-fx-background-color: #b91c1c; -fx-text-fill: white;");
        uninstallAll.setOnAction(e -> uninstallAllMods(mods));
        bulk.getChildren().addAll(updateAll, uninstallAll);
        installedModsBox.getChildren().add(bulk);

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

        ImageView icon = new ImageView();
        icon.setFitWidth(20);
        icon.setFitHeight(20);
        icon.setPreserveRatio(true);

        VBox info = new VBox(2);
        info.setMinWidth(220);
        Label name = new Label(mod.name);
        name.setStyle("-fx-font-size: 13px; -fx-font-weight: bold; -fx-text-fill: #111827;");
        Label ver = new Label(mod.installedVersion);
        ver.setStyle("-fx-font-size: 11px; -fx-text-fill: #6b7280;");
        info.getChildren().addAll(name, ver);

        Label updateBadge = new Label("");
        updateBadge.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: #2563eb;");
        updateBadge.setMinWidth(140);

        Pane spacer = new Pane();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button updateBtn = new Button("Update");
        updateBtn.setStyle("-fx-background-color: #2563eb; -fx-text-fill: white;");
        updateBtn.setDisable(true);
        updateBtn.setOnAction(e -> updateMod(mod, updateBtn));

        Button uninstallBtn = new Button("Uninstall");
        uninstallBtn.setStyle("-fx-background-color: #b91c1c; -fx-text-fill: white;");
        uninstallBtn.setOnAction(e -> uninstallMod(mod, row));

        row.getChildren().addAll(icon, info, updateBadge, spacer, updateBtn, uninstallBtn);
        row.setUserData(new Object[]{mod, updateBadge, updateBtn});
        loadModIconAsync(icon, mod.slug);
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
                    showError("Update failed for " + mod.name, ex.getMessage());
                });
            }
        }, "mod-update").start();
    }

    private void uninstallMod(InstalledMod mod, Node row) {
        if (!confirm("Uninstall " + mod.name + "?", mod.installedVersion + " - this deletes the JAR.")) return;
        try {
            ModInstaller.uninstall(mod);
            installedModsBox.getChildren().remove(row);
        } catch (Exception ex) {
            showError("Uninstall failed", ex.getMessage());
        }
    }

    private void updateAllMods(List<InstalledMod> mods) {
        List<InstalledMod> snapshot = new ArrayList<>(mods);
        Task<Void> t = new Task<>() {
            @Override protected Void call() {
                for (InstalledMod m : snapshot) {
                    try { ModInstaller.update(m, manifest.getMinecraftVersion()); }
                    catch (Exception ignored) {}
                }
                return null;
            }
        };
        t.setOnSucceeded(ev -> refreshInstalledMods());
        new Thread(t, "update-all").start();
    }

    private void uninstallAllMods(List<InstalledMod> mods) {
        if (!confirm("Uninstall every mod in this folder?",
                mods.size() + " JAR files will be deleted. This cannot be undone.")) return;
        for (InstalledMod m : mods) {
            try { ModInstaller.uninstall(m); } catch (IOException ignored) {}
        }
        refreshInstalledMods();
    }

    private void checkForUpdatesAsync(List<InstalledMod> mods) {
        new Thread(() -> {
            String mc = manifest.getMinecraftVersion();
            for (InstalledMod mod : mods) {
                try {
                    String latest = ModrinthLookup.latestVersionNumber(mod.slug, mc);
                    if (latest != null && !latest.equalsIgnoreCase(mod.installedVersion)
                            && !latest.isEmpty() && !"?".equals(mod.installedVersion)) {
                        mod.latestVersion = latest;
                        mod.updateAvailable = true;
                    }
                } catch (Exception ignored) {}
            }
            Platform.runLater(() -> {
                for (Node n : installedModsBox.getChildren()) {
                    if (n.getUserData() instanceof Object[] arr && arr.length == 3
                            && arr[0] instanceof InstalledMod m && m.updateAvailable) {
                        Label badge = (Label) arr[1];
                        Button btn  = (Button) arr[2];
                        badge.setText("Update available  (latest: " + m.latestVersion + ")");
                        btn.setDisable(false);
                    }
                }
            });
        }, "update-check").start();
    }

    // ---- helpers ----

    private boolean confirm(String title, String body) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION);
        a.setTitle(title);
        a.setHeaderText(null);
        a.setContentText(body);
        return a.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    private void showError(String title, String body) {
        Alert a = new Alert(Alert.AlertType.ERROR);
        a.setTitle(title);
        a.setHeaderText(null);
        a.setContentText(body);
        a.getDialogPane().setPrefWidth(480);
        a.showAndWait();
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
