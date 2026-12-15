package com.sk.launcher.ui;

import com.sk.launcher.auth.McProfile;
import com.sk.launcher.auth.MicrosoftAuth;
import com.sk.launcher.install.FabricInstaller;
import com.sk.launcher.install.GameLauncher;
import com.sk.launcher.install.MinecraftInstaller;
import com.sk.launcher.util.LauncherConfig;
import com.sk.shared.manifest.ManifestLoader;
import com.sk.shared.manifest.ModpackManifest;
import com.sk.shared.modrinth.ModDownloader;
import com.fasterxml.jackson.databind.JsonNode;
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

import java.nio.file.Path;
import java.util.List;

/**
 * JavaFX launcher UI. Designed for non-technical players:
 *   - No "Azure" / "client id" / "manifest URL" jargon visible
 *   - One "Sign in with Microsoft" button, one "Play" button
 *   - Settings dialog still exists but only for advanced users (game directory)
 *
 * The Microsoft client id is baked into the JAR at build time, so the player
 * never has to know what Azure is.
 */
public class LauncherApp extends Application {

    private Stage stage;
    private LauncherConfig config;
    private McProfile profile;
    private ModpackManifest manifest;

    @Override
    public void start(Stage stage) throws Exception {
        this.stage = stage;
        config = LauncherConfig.load();

        try {
            profile = MicrosoftAuth.loadSaved(Path.of(System.getProperty("user.home"),
                    ".sk-launch", "token.json"));
        } catch (Exception ignored) { profile = null; }

        if (profile == null || profile.mcAccessToken == null) {
            showLogin();
        } else {
            showMain();
        }

        stage.setTitle("SK Launch");
        stage.setResizable(false);
        stage.show();
    }

    // ---- Login screen ----

    private void showLogin() {
        VBox root = new VBox(14);
        root.setPadding(new Insets(32));
        root.setAlignment(Pos.CENTER);

        Label title = new Label("SK Launch");
        title.setFont(Font.font("System", FontWeight.BOLD, 26));

        Label subtitle = new Label("Sign in with Microsoft to play on the SK server.");
        subtitle.setWrapText(true);
        subtitle.setMaxWidth(320);
        subtitle.setStyle("-fx-text-alignment: center;");

        Button loginBtn = new Button("Sign in with Microsoft");
        loginBtn.setPrefWidth(260);
        loginBtn.setPrefHeight(40);
        loginBtn.setStyle("-fx-font-size: 14px; -fx-font-weight: bold;");

        Label status = new Label();

        loginBtn.setOnAction(e -> {
            loginBtn.setDisable(true);
            status.setText("Opening browser...");
            Task<McProfile> t = new Task<>() {
                @Override protected McProfile call() throws Exception {
                    String clientId = LauncherConfig.resolveAzureClientId();
                    if (clientId.isEmpty()) {
                        throw new IllegalStateException(
                            "This launcher build is missing its Microsoft configuration. "
                          + "Ask the server admin for a fresh launcher download.");
                    }
                    return MicrosoftAuth.login(clientId);
                }
            };
            t.setOnSucceeded(ev -> {
                profile = t.getValue();
                try { MicrosoftAuth.save(profile, Path.of(System.getProperty("user.home"),
                        ".sk-launch", "token.json")); } catch (Exception ignored) {}
                showMain();
            });
            t.setOnFailed(ev -> {
                loginBtn.setDisable(false);
                status.setText("Login failed: " + t.getException().getMessage());
                status.setWrapText(true);
                status.setMaxWidth(320);
            });
            new Thread(t, "ms-auth").start();
        });

        Hyperlink advanced = new Hyperlink("Advanced settings");
        advanced.setOnAction(e -> showSettings());

        root.getChildren().addAll(title, subtitle, loginBtn, status, advanced);
        stage.setScene(new Scene(root, 420, 280));
    }

    // ---- Settings dialog (advanced; rarely needed) ----

    private void showSettings() {
        Dialog<LauncherConfig> d = new Dialog<>();
        d.setTitle("Advanced Settings");
        d.setHeaderText("These are rarely needed. Most players can ignore this dialog.");
        d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        TextField gameDir = new TextField(config.getGameDir());
        TextField jvm = new TextField(config.getJvmArgs());

        GridPane g = new GridPane();
        g.setHgap(8); g.setVgap(8);
        g.addRow(0, new Label("Game directory (where MC gets installed):"), gameDir);
        g.addRow(1, new Label("Memory (JVM args):"), jvm);
        gameDir.setPrefWidth(360);
        jvm.setPrefWidth(360);

        d.getDialogPane().setContent(g);
        d.setResultConverter(btn -> {
            if (btn != ButtonType.OK) return null;
            config.setGameDir(gameDir.getText());
            config.setJvmArgs(jvm.getText());
            return config;
        });
        d.showAndWait().ifPresent(c -> { try { c.save(); } catch (Exception ignored) {} });
    }

    // ---- Main screen ----

    private void showMain() {
        VBox root = new VBox(12);
        root.setPadding(new Insets(28));
        root.setAlignment(Pos.CENTER);

        Label title = new Label("SK Launch");
        title.setFont(Font.font("System", FontWeight.BOLD, 24));

        Label hello = new Label("Signed in as " + (profile != null ? profile.username : "?"));

        VBox info = new VBox(4);
        info.setAlignment(Pos.CENTER);
        Label server   = new Label("Server: -");
        Label mcVer    = new Label("Minecraft: -");
        Label modCount = new Label("Mods: -");
        info.getChildren().addAll(server, mcVer, modCount);

        Button playBtn = new Button("Play");
        playBtn.setPrefWidth(260);
        playBtn.setPrefHeight(48);
        playBtn.setStyle("-fx-font-size: 16px; -fx-font-weight: bold;");

        ProgressBar bar = new ProgressBar(0);
        bar.setPrefWidth(340);

        Label status = new Label("Ready");
        status.setWrapText(true);
        status.setMaxWidth(340);

        Hyperlink signOut = new Hyperlink("Sign out");
        signOut.setOnAction(e -> {
            try { java.nio.file.Files.deleteIfExists(Path.of(System.getProperty("user.home"),
                    ".sk-launch", "token.json")); } catch (Exception ignored) {}
            profile = null;
            showLogin();
        });

        Hyperlink advanced = new Hyperlink("Advanced");
        advanced.setOnAction(e -> showSettings());

        HBox bottom = new HBox(20, signOut, advanced);
        bottom.setAlignment(Pos.CENTER);

        playBtn.setOnAction(e -> {
            playBtn.setDisable(true);
            bar.setProgress(-1);
            Task<Void> t = new Task<>() {
                @Override protected Void call() throws Exception {
                    runInstallAndLaunch(status, bar);
                    return null;
                }
            };
            t.setOnSucceeded(ev -> { playBtn.setDisable(false); bar.setProgress(1); });
            t.setOnFailed(ev -> {
                playBtn.setDisable(false);
                bar.setProgress(0);
                status.setText("Error: " + t.getException().getMessage());
            });
            new Thread(t, "launcher").start();
        });

        root.getChildren().addAll(title, hello, new Separator(), info,
                new Separator(), playBtn, bar, status, bottom);
        stage.setScene(new Scene(root, 460, 460));

        // Load manifest in background to populate labels.
        new Thread(() -> {
            try {
                manifest = loadManifest();
                Platform.runLater(() -> {
                    server.setText("Server: " + (manifest.getServerAddress() != null
                            ? manifest.getServerAddress() : "?"));
                    mcVer.setText("Minecraft " + manifest.getMinecraftVersion());
                    modCount.setText(manifest.getRequiredMods().size() + " mods ready");
                });
            } catch (Exception ex) {
                Platform.runLater(() -> status.setText("Could not load mod list: " + ex.getMessage()));
            }
        }, "manifest-load").start();
    }

    private ModpackManifest loadManifest() throws Exception {
        // 1. Baked-in URL (default for built launchers)
        String bakedUrl = LauncherConfig.resolveAzureClientId().isEmpty()
                ? "" : readBakedManifestUrl();
        if (!bakedUrl.isEmpty()) return ManifestLoader.fromUrl(bakedUrl);
        // 2. User-configured URL
        if (!config.getManifestUrl().isEmpty()) return ManifestLoader.fromUrl(config.getManifestUrl());
        throw new IllegalStateException("This launcher has no mod list configured.");
    }

    private String readBakedManifestUrl() {
        try (var in = LauncherConfig.class.getResourceAsStream("/sk-config.json")) {
            if (in == null) return "";
            JsonNode n = new com.fasterxml.jackson.databind.ObjectMapper().readTree(in);
            return n.path("manifestUrl").asText("");
        } catch (Exception e) { return ""; }
    }

    private void runInstallAndLaunch(Label status, ProgressBar bar) throws Exception {
        Path gameDir = Path.of(config.getGameDir());

        setStatus(status, "Setting up Minecraft " + manifest.getMinecraftVersion() + "...");
        JsonNode versionData = MinecraftInstaller.install(
                manifest.getMinecraftVersion(), gameDir, msg -> setStatus(status, msg));

        setStatus(status, "Setting up Fabric loader " + manifest.getFabricLoader() + "...");
        FabricInstaller.Profile fabric = FabricInstaller.install(
                manifest.getMinecraftVersion(), manifest.getFabricLoader(), gameDir);

        setStatus(status, "Downloading mods...");
        List<ModDownloader.Result> results = ModDownloader.downloadAll(manifest, gameDir.resolve("mods"));
        long failed = results.stream().filter(r -> !r.ok()).count();
        if (failed > 0) {
            StringBuilder sb = new StringBuilder("Mods installed; ").append(failed).append(" failed:");
            for (var r : results) if (!r.ok()) sb.append("\n  - ").append(r.entry.getName()).append(": ").append(r.error);
            setStatus(status, sb.toString());
        } else {
            setStatus(status, "All set! Launching...");
        }

        Process p = GameLauncher.launch(
                manifest.getMinecraftVersion(),
                fabric, versionData, results, profile, config);
        p.onExit().thenRun(() -> Platform.runLater(() ->
                setStatus(status, "Game exited (code " + p.exitValue() + ")")));
    }

    private static void setStatus(Label l, String s) {
        Platform.runLater(() -> l.setText(s));
    }

    public static void main(String[] args) {
        launch(args);
    }
}
