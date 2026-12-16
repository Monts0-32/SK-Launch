package com.sk.installer.detect;

import javafx.scene.Node;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.*;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;

/**
 * Draws small recognizable launcher logos procedurally so the installer ships
 * with no external image assets. Each icon is a 32x32 pane with simple shapes
 * that hint at the launcher's branding.
 */
public final class LauncherIconFactory {

    private static final double SIZE = 36;

    private LauncherIconFactory() {}

    public static Node iconFor(LauncherKind kind) {
        return switch (kind) {
            case VANILLA    -> grassBlock();
            case MODRINTH   -> modrinthMark();
            case CURSEFORGE -> curseForgeFlame();
            case LUNAR      -> lunarMoon();
            case BADLION    -> badlionHead();
        };
    }

    /** Minecraft-style grass block: green top, brown body, pixel edges. */
    private static Node grassBlock() {
        Pane p = pane();
        Rectangle dirt = new Rectangle(4, 8, 28, 24);
        dirt.setFill(Color.web("#8b5a2b"));
        dirt.setStroke(Color.web("#5b3a1b"));
        dirt.setStrokeWidth(1);
        Rectangle grass = new Rectangle(4, 4, 28, 8);
        grass.setFill(Color.web("#5caa3a"));
        grass.setStroke(Color.web("#3d8a25"));
        grass.setStrokeWidth(1);
        // Pixel detail
        for (int i = 0; i < 3; i++) {
            Rectangle px = new Rectangle(8 + i * 9, 6, 2, 2);
            px.setFill(Color.web("#7fbf55"));
        }
        Rectangle outline = new Rectangle(4, 4, 28, 28);
        outline.setFill(Color.TRANSPARENT);
        outline.setStroke(Color.web("#3d2a1b"));
        outline.setStrokeWidth(1.5);
        p.getChildren().addAll(dirt, grass, outline);
        return p;
    }

    /** Modrinth mark: green rounded square with a white "M". */
    private static Node modrinthMark() {
        Pane p = pane();
        Rectangle r = new Rectangle(4, 4, 28, 28);
        r.setArcWidth(6); r.setArcHeight(6);
        r.setFill(Color.web("#1bd96a"));
        r.setStroke(Color.web("#0fa050"));
        r.setStrokeWidth(1);
        Text t = new Text("M");
        t.setFont(Font.font("System", FontWeight.BOLD, 22));
        t.setFill(Color.WHITE);
        t.setX(11); t.setY(28);
        p.getChildren().addAll(r, t);
        return p;
    }

    /** CurseForge flame: orange/red gradient flame shape. */
    private static Node curseForgeFlame() {
        Pane p = pane();
        Polygon flame = new Polygon(
                18, 4,
                26, 14,
                30, 22,
                26, 30,
                18, 32,
                10, 30,
                6, 22,
                10, 14
        );
        flame.setFill(new LinearGradient(0, 0, 0, 1, true, null,
                new Stop(0, Color.web("#f97316")),
                new Stop(1, Color.web("#dc2626"))));
        flame.setStroke(Color.web("#7c2d12"));
        flame.setStrokeWidth(1);
        Text t = new Text("CF");
        t.setFont(Font.font("System", FontWeight.BOLD, 9));
        t.setFill(Color.WHITE);
        t.setX(12); t.setY(22);
        p.getChildren().addAll(flame, t);
        return p;
    }

    /** Lunar Client crescent moon. */
    private static Node lunarMoon() {
        Pane p = pane();
        Circle moon = new Circle(18, 18, 12);
        moon.setFill(Color.web("#cbd5e1"));
        moon.setStroke(Color.web("#475569"));
        moon.setStrokeWidth(1);
        Circle shadow = new Circle(23, 14, 11);
        shadow.setFill(Color.web("#1e293b"));
        p.getChildren().addAll(moon, shadow);
        return p;
    }

    /** Badlion lion head: yellow circle with mane and face dots. */
    private static Node badlionHead() {
        Pane p = pane();
        Circle mane = new Circle(18, 18, 14);
        mane.setFill(Color.web("#a16207"));
        mane.setStroke(Color.web("#713f12"));
        mane.setStrokeWidth(1);
        Circle face = new Circle(18, 18, 9);
        face.setFill(Color.web("#fbbf24"));
        Circle eyeL = new Circle(14, 16, 1.5);
        Circle eyeR = new Circle(22, 16, 1.5);
        eyeL.setFill(Color.web("#1f2937"));
        eyeR.setFill(Color.web("#1f2937"));
        Circle nose = new Circle(18, 21, 1.5);
        nose.setFill(Color.web("#1f2937"));
        p.getChildren().addAll(mane, face, eyeL, eyeR, nose);
        return p;
    }

    private static Pane pane() {
        Pane p = new Pane();
        p.setPrefSize(SIZE, SIZE);
        p.setMinSize(SIZE, SIZE);
        p.setMaxSize(SIZE, SIZE);
        return p;
    }
}
