package com.sk.installer.detect;

import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.layout.Pane;
import javafx.scene.paint.*;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

import java.io.FileInputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Draws launcher logos procedurally with proper gradients and anti-aliasing,
 * or loads a user-supplied PNG from {@code ~/.sk-launch/launcher-icons/<key>.png}
 * if one exists.
 *
 * Each icon is rendered at 40x40 pixels, fits a 40x40 pane.
 */
public final class LauncherIconFactory {

    private static final double SIZE = 40;

    private LauncherIconFactory() {}

    public static Node iconFor(LauncherKind kind) {
        String key = switch (kind) {
            case VANILLA    -> "vanilla";
            case MODRINTH   -> "modrinth";
            case CURSEFORGE -> "curseforge";
            case LUNAR      -> "lunar";
            case BADLION    -> "badlion";
        };
        // 1. User-supplied PNG wins (lets them drop in real launcher logos).
        Path override = Path.of(System.getProperty("user.home"),
                ".sk-launch", "launcher-icons", key + ".png");
        if (Files.exists(override)) {
            try (FileInputStream fis = new FileInputStream(override.toFile())) {
                Image img = new Image(fis, SIZE, SIZE, true, true);
                if (!img.isError()) {
                    Pane p = new Pane();
                    javafx.scene.image.ImageView iv = new javafx.scene.image.ImageView(img);
                    iv.setFitWidth(SIZE);
                    iv.setFitHeight(SIZE);
                    p.setPrefSize(SIZE, SIZE);
                    p.getChildren().add(iv);
                    return p;
                }
            } catch (Exception ignored) {}
        }
        // 2. Fall back to procedurally-drawn logo.
        return drawProcedural(kind);
    }

    private static Pane drawProcedural(LauncherKind kind) {
        Canvas canvas = new Canvas(SIZE, SIZE);
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.setLineCap(StrokeLineCap.ROUND);
        g.setLineJoin(StrokeLineJoin.ROUND);

        switch (kind) {
            case VANILLA    -> drawVanilla(g);
            case MODRINTH   -> drawModrinth(g);
            case CURSEFORGE -> drawCurseForge(g);
            case LUNAR      -> drawLunar(g);
            case BADLION    -> drawBadlion(g);
        }

        Pane p = new Pane();
        p.setPrefSize(SIZE, SIZE);
        p.setMinSize(SIZE, SIZE);
        p.setMaxSize(SIZE, SIZE);
        p.getChildren().add(canvas);
        return p;
    }

    // ---- Minecraft (grass block) ----

    private static void drawVanilla(GraphicsContext g) {
        // Dirt base with shading
        g.setFill(new LinearGradient(0, 0, 0, 1, true, null,
                new Stop(0, Color.web("#8b5a2b")),
                new Stop(1, Color.web("#5b3a1b"))));
        g.fillRoundRect(4, 8, 32, 28, 4, 4);

        // Dirt texture spots
        g.setFill(Color.web("#6b4220"));
        g.fillOval(10, 16, 3, 3);
        g.fillOval(22, 22, 2, 2);
        g.fillOval(15, 28, 3, 3);
        g.fillOval(28, 30, 2, 2);
        g.fillOval(30, 14, 2, 2);

        // Grass top
        g.setFill(new LinearGradient(0, 0, 0, 1, true, null,
                new Stop(0, Color.web("#7fbf55")),
                new Stop(1, Color.web("#3d8a25"))));
        g.fillRoundRect(4, 4, 32, 8, 4, 4);

        // Grass tufts hanging down
        g.setFill(Color.web("#3d8a25"));
        g.fillRect(8, 10, 3, 4);
        g.fillRect(18, 11, 3, 5);
        g.fillRect(28, 10, 3, 4);

        // Highlight on top
        g.setStroke(Color.web("#9edb6c"));
        g.setLineWidth(1);
        g.strokeLine(8, 6, 14, 6);

        // Outline
        g.setStroke(Color.web("#1f1208"));
        g.setLineWidth(1.2);
        g.strokeRoundRect(4, 4, 32, 32, 4, 4);
    }

    // ---- Modrinth (green rounded square with white M) ----

    private static void drawModrinth(GraphicsContext g) {
        // Background square with gradient
        g.setFill(new LinearGradient(0, 0, 0, 1, true, null,
                new Stop(0, Color.web("#1bd96a")),
                new Stop(1, Color.web("#0fa050"))));
        g.fillRoundRect(3, 3, 34, 34, 7, 7);

        // Highlight
        g.setFill(Color.web("#5cf294"));
        g.setGlobalAlpha(0.4);
        g.fillRoundRect(5, 5, 30, 14, 5, 5);
        g.setGlobalAlpha(1.0);

        // White M
        g.setFill(Color.WHITE);
        double[] xs = { 10, 14, 20, 26, 30 };
        double[] ys = { 26, 14, 22, 14, 26 };
        g.beginPath();
        g.moveTo(xs[0], ys[0]);
        for (int i = 0; i < xs.length; i++) g.lineTo(xs[i], ys[i]);
        g.lineTo(28, 26);
        g.lineTo(28, 28);
        g.lineTo(12, 28);
        g.lineTo(12, 26);
        g.closePath();
        g.fill();

        // Simpler approach: just draw two filled triangles for the M
        g.setFill(Color.WHITE);
        // Left stroke of M
        g.fillPolygon(new double[]{10, 13, 13, 12, 10}, new double[]{28, 14, 28, 28, 28}, 5);
        // Diagonal down to middle
        g.fillPolygon(new double[]{13, 14, 20, 19, 13}, new double[]{14, 14, 22, 22, 22}, 5);
        // Diagonal up from middle
        g.fillPolygon(new double[]{20, 19, 26, 27, 20}, new double[]{22, 22, 14, 14, 14}, 5);
        // Right stroke of M
        g.fillPolygon(new double[]{27, 28, 30, 28, 27}, new double[]{14, 14, 28, 28, 28}, 5);

        // Outline
        g.setStroke(Color.web("#0a7d3c"));
        g.setLineWidth(1);
        g.strokeRoundRect(3, 3, 34, 34, 7, 7);
    }

    // ---- CurseForge (orange flame) ----

    private static void drawCurseForge(GraphicsContext g) {
        // Body
        g.setFill(new LinearGradient(0, 0, 0, 1, true, null,
                new Stop(0, Color.web("#fb923c")),
                new Stop(0.5, Color.web("#f97316")),
                new Stop(1, Color.web("#b91c1c"))));
        g.beginPath();
        g.moveTo(20, 4);
        g.bezierCurveTo(28, 12, 32, 18, 32, 22);
        g.bezierCurveTo(32, 30, 26, 34, 20, 34);
        g.bezierCurveTo(14, 34, 8, 30, 8, 22);
        g.bezierCurveTo(8, 16, 14, 10, 20, 4);
        g.closePath();
        g.fill();

        // Inner glow
        g.setFill(Color.web("#fed7aa"));
        g.setGlobalAlpha(0.5);
        g.beginPath();
        g.moveTo(20, 12);
        g.bezierCurveTo(24, 16, 25, 19, 25, 22);
        g.bezierCurveTo(25, 26, 22, 28, 20, 28);
        g.bezierCurveTo(18, 28, 15, 26, 15, 22);
        g.bezierCurveTo(15, 19, 17, 15, 20, 12);
        g.closePath();
        g.fill();
        g.setGlobalAlpha(1.0);

        // Outline
        g.setStroke(Color.web("#7c2d12"));
        g.setLineWidth(1);
        g.beginPath();
        g.moveTo(20, 4);
        g.bezierCurveTo(28, 12, 32, 18, 32, 22);
        g.bezierCurveTo(32, 30, 26, 34, 20, 34);
        g.bezierCurveTo(14, 34, 8, 30, 8, 22);
        g.bezierCurveTo(8, 16, 14, 10, 20, 4);
        g.closePath();
        g.stroke();
    }

    // ---- Lunar Client (crescent moon) ----

    private static void drawLunar(GraphicsContext g) {
        // Outer glow
        g.setFill(Color.web("#cbd5e1"));
        g.setGlobalAlpha(0.25);
        g.fillOval(2, 2, 36, 36);
        g.setGlobalAlpha(1.0);

        // Full moon
        g.setFill(new LinearGradient(0, 0, 1, 1, true, null,
                new Stop(0, Color.web("#f1f5f9")),
                new Stop(1, Color.web("#94a3b8"))));
        g.fillOval(6, 6, 28, 28);

        // Craters
        g.setFill(Color.web("#cbd5e1"));
        g.setGlobalAlpha(0.6);
        g.fillOval(13, 12, 4, 4);
        g.fillOval(22, 20, 5, 5);
        g.fillOval(14, 24, 3, 3);
        g.setGlobalAlpha(1.0);

        // Cut out crescent (background-colored circle offset)
        g.setFill(Color.web("#1e293b"));  // matches installer bg
        g.fillOval(16, 4, 26, 26);

        // Outline of the visible moon
        g.setStroke(Color.web("#475569"));
        g.setLineWidth(1);
        g.strokeOval(6, 6, 28, 28);
    }

    // ---- Badlion Client (lion face) ----

    private static void drawBadlion(GraphicsContext g) {
        // Mane
        g.setFill(new LinearGradient(0, 0, 0, 1, true, null,
                new Stop(0, Color.web("#ca8a04")),
                new Stop(1, Color.web("#854d0e"))));
        g.fillOval(4, 4, 32, 32);

        // Mane spikes
        g.setFill(Color.web("#854d0e"));
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            double cx = 20 + Math.cos(a) * 14;
            double cy = 20 + Math.sin(a) * 14;
            g.fillOval(cx - 3, cy - 3, 6, 6);
        }

        // Face
        g.setFill(new RadialGradient(0, 0, 0.5, 0.5, 0.5, true, null,
                new Stop(0, Color.web("#fde68a")),
                new Stop(1, Color.web("#f59e0b"))));
        g.fillOval(8, 8, 24, 24);

        // Eyes
        g.setFill(Color.web("#1f2937"));
        g.fillOval(13, 15, 4, 5);
        g.fillOval(23, 15, 4, 5);

        // Eye highlights
        g.setFill(Color.WHITE);
        g.fillOval(14, 16, 1.5, 1.5);
        g.fillOval(24, 16, 1.5, 1.5);

        // Nose
        g.setFill(Color.web("#7c2d12"));
        g.fillOval(18, 22, 4, 3);

        // Mouth
        g.setStroke(Color.web("#7c2d12"));
        g.setLineWidth(1.2);
        g.strokeLine(20, 25, 20, 27);
        g.strokeLine(17, 28, 23, 28);

        // Mane outline
        g.setStroke(Color.web("#713f12"));
        g.setLineWidth(1);
        g.strokeOval(4, 4, 32, 32);
    }
}
