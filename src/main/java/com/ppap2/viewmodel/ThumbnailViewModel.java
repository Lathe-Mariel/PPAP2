package com.ppap2.viewmodel;

import com.ppap2.model.PdfDocument;

import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/**
 * サムネイル一覧を管理する ViewModel。
 */
public final class ThumbnailViewModel {

    private final ObservableList<PageThumbnail> thumbnails = FXCollections.observableArrayList();
    /** 現在ページ（1始まり。0=未選択）。ビューア側の現在ページと同期する。 */
    private final IntegerProperty currentPage = new SimpleIntegerProperty(0);

    public ObservableList<PageThumbnail> getThumbnails() {
        return thumbnails;
    }

    public IntegerProperty currentPageProperty() {
        return currentPage;
    }

    public int getCurrentPage() {
        return currentPage.get();
    }

    public void setCurrentPage(int page) {
        currentPage.set(page);
    }

    /** 文書変更時に一覧を再構築する。 */
    public void rebuild(PdfDocument document) {
        thumbnails.clear();
        if (document == null) {
            return;
        }
        for (int i = 0; i < document.getPageCount(); i++) {
            double aspect = document.getPage(i).getDisplayHeight() <= 0
                    ? 1.4 : document.getPage(i).getDisplayWidth()
                    / document.getPage(i).getDisplayHeight();
            thumbnails.add(new PageThumbnail(i, aspect));
        }
    }
}
