package com.ppap2.view;

import java.text.MessageFormat;

import javafx.scene.Node;
import javafx.scene.control.Label;

/**
 * メニューバー右端にページ番号とズーム倍率を表示する（改修: ステータスバー廃止）。
 */
public final class PageZoomIndicatorView {

    private final Label label = new Label();

    public PageZoomIndicatorView() {
        label.getStyleClass().add("page-zoom-indicator");
    }

    public Node getNode() {
        return label;
    }

    /** ページ番号（1始まり）・総ページ数・ズーム倍率を表示する。 */
    public void setInfo(int page, int pageCount, double zoom) {
        label.setText(MessageFormat.format(
                "{0} / {1} ページ  •  ズーム {2,number,percent}",
                page, pageCount, zoom));
    }
}
