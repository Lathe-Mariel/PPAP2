package com.ppap2.viewmodel;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.image.Image;

/**
 * サムネイル1枚分のViewModel。
 */
public final class PageThumbnail {

    private final int pageIndex;
    private final double aspectRatio;
    private final ObjectProperty<Image> image = new SimpleObjectProperty<>();

    /**
     * @param pageIndex  0始まりのページインデックス
     * @param aspectRatio 幅/高さ比（プレースホルダの表示に使用）
     */
    public PageThumbnail(int pageIndex, double aspectRatio) {
        this.pageIndex = pageIndex;
        this.aspectRatio = aspectRatio;
    }

    public int getPageIndex() {
        return pageIndex;
    }

    public double getAspectRatio() {
        return aspectRatio;
    }

    public ObjectProperty<Image> imageProperty() {
        return image;
    }

    public Image getImage() {
        return image.get();
    }
}
