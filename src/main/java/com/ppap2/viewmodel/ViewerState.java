package com.ppap2.viewmodel;

import javafx.beans.property.DoubleProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleIntegerProperty;

/**
 * 分割表示の各ビューが独立して保持する状態。
 *
 * <ul>
 *   <li>page: 表示ページ（1始まり）</li>
 *   <li>zoom: 拡大率（1.0 = 100%）</li>
 *   <li>scrollPosition: スクロール位置（ScrollPaneのvvalue相当: 0.0〜1.0）</li>
 * </ul>
 */
public final class ViewerState {

    private final IntegerProperty page = new SimpleIntegerProperty(1);
    private final DoubleProperty zoom = new SimpleDoubleProperty(1.0);
    private final DoubleProperty scrollPosition = new SimpleDoubleProperty(0.0);

    public IntegerProperty pageProperty() {
        return page;
    }

    public int getPage() {
        return page.get();
    }

    public void setPage(int page) {
        this.page.set(page);
    }

    public DoubleProperty zoomProperty() {
        return zoom;
    }

    public double getZoom() {
        return zoom.get();
    }

    public void setZoom(double zoom) {
        this.zoom.set(zoom);
    }

    public DoubleProperty scrollPositionProperty() {
        return scrollPosition;
    }

    public double getScrollPosition() {
        return scrollPosition.get();
    }

    public void setScrollPosition(double pos) {
        scrollPosition.set(pos);
    }
}
