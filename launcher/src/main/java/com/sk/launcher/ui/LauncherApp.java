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
import javafx.stage.Stage;

import java.nio.file.Path;
import java.util.List;

/**
 * JavaFX launcher UI. Single-window, two states:
 *   1) Login (if no saved Microsoft token)
 *   2) Main (manifest info + "Play" button)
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

        // Try to load cached login
        try {
            profile = MicrosoftAuth.loadSaved(Path.of(System.getProperty("user.home"), ".sk-launch", "token.json"));
        } catch (Exception ignored) { profile = null; }

        if (profile == null || profile.mcAccessToken == null) {
            showLogin();
        } else {
            showMain();
        }

        stage.setTitle("SK Launch");
        stage.show();
    }

    // ---- Login screen ----

    private void showLogin() {
        Label title = new Label("SK Launch");
        title.setFont(Font.font(24));
        Label subtitle = new Label("Sign in with your Microsoft account to play.");
        Button loginBtn = new Button("Sign in with Microsoft");
        Button settingsBtn = new Button("Settings");
        Hyperlink help = new Hyperlink("Need help setting up the launcher?");
        Label status = new Label();

        loginBtn.setOnAction(e -> {
            loginBtn.setDisable(true);
            status.setText("Opening browser...");
            Task<McProfile> t = new Task<>() {
                @Override protected McProfile call() throws Exception {
                    return MicrosoftAuth.login(config.getAzureClientId());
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
            });
            new Thread(t, "ms-auth").start();
        });

        settingsBtn.setOnAction(e -> showSettings());

        VBox root = new VBox(12, title, subtitle, loginBtn, settingsBtn, help, status);
        root.setPadding(new Insets(24));
        root.setAlignment(Pos.CENTER);
        stage.setScene(new Scene(root, 420, 320));
    }

    // ---- Settings dialog ----

    private void showSettings() {
        Dialog<LauncherConfig> d = new Dialog<>();
        d.setTitle("Launcher Settings");
        d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        TextField clientId = new TextField(config.getAzureClientId());
        TextField manifest = new TextField(config.getManifestUrl());
        TextField gameDir = new TextField(config.getGameDir());
        TextField jvm = new TextField(config.getJvmArgs());

        GridPane g = new GridPane();
        g.setHgap(8); g.setVgap(8);
        g.addRow(0, new Label("Azure client id:"),  clientId);
        g.addRow(1, new Label("Manifest URL:"),    manifest);
        g.addRow(2, new Label("Game directory:"),  gameDir);
        g.addRow(3, new Label("JVM args:"),        jvm);
        clientId.setPrefWidth(280);

        d.getDialogPane().setContent(g);
        d.setResultConverter(btn -> {
            if (btn != ButtonType.OK) return null;
            config.setAzureClientId(clientId.getText());
            config.setManifestUrl(manifest.getText());
            config.setGameDir(gameDir.getText());
            config.setJvmArgs(jvm.getText());
            return config;
        });
        d.showAndWait().ifPresent(c -> { try { c.save(); } catch (Exception ignored) {} });
    }

    // ---- Main screen ----

    private void showMain() {
        Label title = new Label("SK Launch");
        title.setFont(Font.font(22));

        Label hello = new Label("Signed in as " + (profile != null ? profile.username : "?"));
        Label server = new Label("Server: -");
        Label mcVer = new Label("Minecraft: -");
        Label fabricVer = new Label("Fabric Loader: -");
        Label modCount = new Label("Mods: -");

        Button playBtn = new Button("Play");
        playBtn.setPrefWidth(200);
        Button settingsBtn = new Button("Settings");
        ProgressBar bar = new ProgressBar(0);
        bar.setPrefWidth(360);
        Label status = new Label("Ready");

        playBtn.setOnAction(e -> {
            playBtn.setDisable(true);
            bar.setProgress(-1); // indeterminate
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

        HBox buttons = new HBox(8, playBtn, settingsBtn);
        buttons.setAlignment(Pos.CENTER);

        VBox root = new VBox(10,
                title, hello, new Separator(),
                server, mcVer, fabricVer, modCount, new Separator(),
                buttons, bar, status);
        root.setPadding(new Insets(24));
        root.setAlignment(Pos.CENTER);
        stage.setScene(new Scene(root, 460, 420));

        settingsBtn.setOnAction(e -> showSettings());

        // Load manifest in background to populate the labels.
        new Thread(() -> {
            try {
                manifest = loadManifest();
                Platform.runLater(() -> {
                    server.setText("Server: " + (manifest.getServerAddress() != null ? manifest.getServerAddress() : "?"));
                    mcVer.setText("Minecraft: " + manifest.getMinecraftVersion());
                    fabricVer.setText("Fabric Loader: " + manifest.getFabricLoader());
                    modCount.setText("Mods: " + manifest.getRequiredMods().size());
                });
            } catch (Exception ex) {
                Platform.runLater(() -> status.setText("Manifest error: " + ex.getMessage()));
            }
        }, "manifest-load").start();
    }

    private ModpackManifest loadManifest() throws Exception {
        if (!config.getManifestUrl().isEmpty()) {
            return ManifestLoader.fromUrl(config.getManifestUrl());
        }
        throw new IllegalStateException("No manifest URL configured. Open Settings and set one.");
    }

    private void runInstallAndLaunch(Label status, ProgressBar bar) throws Exception {
        Path gameDir = Path.of(config.getGameDir());

        setStatus(status, "Installing Minecraft " + manifest.getMinecraftVersion() + "...");
        JsonNode versionData = MinecraftInstaller.install(
                manifest.getMinecraftVersion(), gameDir, msg -> setStatus(status, msg));

        setStatus(status, "Installing Fabric loader " + manifest.getFabricLoader() + "...");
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
            setStatus(status, "Installed " + results.size() + " mods. Launching...");
        }

        Process p = GameLauncher.launch(
                manifest.getMinecraftVersion(),
                fabric, versionData, results, profile, config);
        // Don't waitFor() — the player wants to play, not sit in the launcher UI.
        // The launched game inherits our console (inheritIO()) so logs still show.
        // Attach an exit handler so we don't leave a zombie process behind if the
        // launcher UI is closed while the game is running.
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
