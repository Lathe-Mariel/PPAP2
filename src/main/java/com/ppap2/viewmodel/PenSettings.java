package com.ppap2.viewmodel;

import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.paint.Color;

/**
 * ツールごとに保持する属性（色・線幅・不透明度）。
 *
 * <p>ペン1〜3、および図形（直線・四角・円・矢印）がそれぞれ持つ。
 * ツールボタンを右クリックした設定ダイアログで編集され、アプリケーション設定として
 * 永続化される。不透明度はペンのみ有効（改修: ペン設定ダイアログで設定）。</p>
 */
public final class PenSettings {

    private final ObjectProperty<Color> color;
    private final DoubleProperty strokeWidth;
    /** 不透明度（0.0〜1.0。ペンの描画に適用。図形では未使用）。 */
    private final DoubleProperty opacity;

    public PenSettings(Color color, double strokeWidth) {
        this(color, strokeWidth, 1.0);
    }

    public PenSettings(Color color, double strokeWidth, double opacity) {
        this.color = new SimpleObjectProperty<>(color);
        this.strokeWidth = new SimpleDoubleProperty(strokeWidth);
        this.opacity = new SimpleDoubleProperty(opacity);
    }

    public ObjectProperty<Color> colorProperty() {
        return color;
    }

    public Color getColor() {
        return color.get();
    }

    public void setColor(Color color) {
        this.color.set(color);
    }

    public DoubleProperty strokeWidthProperty() {
        return strokeWidth;
    }

    public double getStrokeWidth() {
        return strokeWidth.get();
    }

    public void setStrokeWidth(double width) {
        strokeWidth.set(width);
    }

    public DoubleProperty opacityProperty() {
        return opacity;
    }

    public double getOpacity() {
        return opacity.get();
    }

    public void setOpacity(double opacity) {
        this.opacity.set(opacity);
    }
}
