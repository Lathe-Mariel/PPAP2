package com.ppap2.viewmodel;

import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.paint.Color;

/**
 * ペン1〜3がそれぞれ持つ独自のプロパティ（色と線幅）。
 *
 * <p>ツールボタンを右クリックした「ペン設定ダイアログ」で編集される。</p>
 */
public final class PenSettings {

    private final ObjectProperty<Color> color;
    private final DoubleProperty strokeWidth;

    public PenSettings(Color color, double strokeWidth) {
        this.color = new SimpleObjectProperty<>(color);
        this.strokeWidth = new SimpleDoubleProperty(strokeWidth);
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
}
