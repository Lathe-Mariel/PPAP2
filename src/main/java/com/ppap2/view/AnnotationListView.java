package com.ppap2.view;

import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.viewmodel.MainViewModel;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

/**
 * annotation の一覧パネル（改修）。赤入れ一覧と作業一覧で共用する。
 *
 * <p>行を選択すると対象ページへジャンプし、該当 annotation を選択状態にする。
 * 逆に、PDF上で annotation を選択すると、一覧の該当アイテムも選択
 * （ハイライト）される。</p>
 *
 * <p>パネルの表示/非表示は呼び出し側のメニュー項目で切り替える。</p>
 */
public final class AnnotationListView {

    private final MainViewModel vm;
    private final ObservableList<MainViewModel.AnnotationEntry> entries;
    private final VBox root = new VBox();
    private final ListView<MainViewModel.AnnotationEntry> list;
    /** 一覧側から選択 → ジャンプの再入を防ぐフラグ。 */
    private boolean syncing;
    /** 一覧再構築後の選択復元を1回にまとめるフラグ。 */
    private boolean syncScheduled;
    /** 一覧のクリック起点のジャンプ中は、この一覧をスクロールしない（改修）。 */
    private boolean suppressScroll;

    /**
     * @param vm        MainViewModel
     * @param entries   表示する一覧（赤入れ一覧または作業一覧）
     * @param title     パネルタイトル（件数を自動付加する）
     * @param emptyHint 一覧が空のときに表示する文言
     * @param onClose   右上の「×」で呼ぶ処理
     */
    public AnnotationListView(MainViewModel vm,
            ObservableList<MainViewModel.AnnotationEntry> entries,
            String title, String emptyHint, Runnable onClose) {
        this.vm = vm;
        this.entries = entries;
        root.getStyleClass().add("annotation-list-panel");

        // タイトル行（件数表示 + 右上の「×」閉じボタン）
        HBox header = PanelHeader.closeRow(onClose);
        Label titleLabel = new Label();
        titleLabel.getStyleClass().add("panel-title");
        titleLabel.textProperty().bind(Bindings.createStringBinding(
                () -> title + " (" + entries.size() + ")", entries));
        header.getChildren().add(0, titleLabel);
        root.getChildren().add(header);

        list = new ListView<>(entries);
        list.getStyleClass().add("annotation-list");
        list.setCellFactory(lv -> new EntryCell());
        Label empty = new Label(emptyHint);
        empty.getStyleClass().add("annotation-list-empty");
        list.setPlaceholder(empty);
        VBox.setVgrow(list, Priority.ALWAYS);
        list.getSelectionModel().selectedItemProperty().addListener((o, ov, nv) -> {
            // 一覧側のプログラム選択（PDF側の選択同期）ではジャンプしない
            if (nv != null && !syncing) {
                jumpFromList(nv);
            }
        });
        // 既に選択中の行を再クリックしてもジャンプできるようにする
        list.setOnMouseClicked(e -> {
            MainViewModel.AnnotationEntry selected = list.getSelectionModel().getSelectedItem();
            if (e.getClickCount() == 1 && selected != null) {
                jumpFromList(selected);
            }
        });

        root.getChildren().add(list);

        // PDF上で annotation を選択したら、一覧の該当アイテムをハイライトする
        vm.getAnnotations().getSelection().addListener(
                (ListChangeListener<PdfAnnotationObject>) c -> syncSelectionToList());
        // 一覧はコマンド実行のたびに作り直されるため、再構築後に選択を復元する
        entries.addListener(
                (ListChangeListener<MainViewModel.AnnotationEntry>) c -> scheduleSyncSelection());
        syncSelectionToList();
    }

    /**
     * PDF上で選択されている annotation に対応する一覧の行を選択
     * （ハイライト）する。対応する行が無ければ一覧の選択を解除する。
     */
    private void syncSelectionToList() {
        MainViewModel.AnnotationEntry current = list.getSelectionModel().getSelectedItem();
        MainViewModel.AnnotationEntry target = MainViewModel.findEntryForSelection(
                entries, vm.getAnnotations().getSelection(), current);
        if (target == current) {
            // 既に選択中の行はスクロールしない（クリック時に一覧が動くのを防ぐ）
            return;
        }
        setListSelection(target);
    }

    /** 一覧の選択をプログラム的に切り替える（ジャンプの再入を抑止する）。 */
    private void setListSelection(MainViewModel.AnnotationEntry target) {
        syncing = true;
        try {
            if (target == null) {
                list.getSelectionModel().clearSelection();
            } else {
                list.getSelectionModel().select(target);
                // 一覧をクリックした起点のジャンプではスクロールしない（改修）
                if (!suppressScroll) {
                    list.scrollTo(target);
                }
            }
        } finally {
            syncing = false;
        }
    }

    /**
     * 一覧の行クリックによるジャンプ（改修）。
     * ジャンプ中に発生する選択同期では、この一覧をスクロールしない。
     */
    private void jumpFromList(MainViewModel.AnnotationEntry entry) {
        suppressScroll = true;
        try {
            vm.jumpToEntry(entry);
        } finally {
            suppressScroll = false;
        }
    }

    /** 一覧の再構築中は複数回通知されるため、選択復元を1回にまとめる。 */
    private void scheduleSyncSelection() {
        if (syncScheduled) {
            return;
        }
        syncScheduled = true;
        Platform.runLater(() -> {
            syncScheduled = false;
            syncSelectionToList();
        });
    }

    public Node getNode() {
        return root;
    }

    private static class EntryCell extends ListCell<MainViewModel.AnnotationEntry> {

        @Override
        protected void updateItem(MainViewModel.AnnotationEntry entry, boolean empty) {
            super.updateItem(entry, empty);
            if (empty || entry == null) {
                setGraphic(null);
                setText(null);
                return;
            }
            Label meta = new Label("p." + (entry.pageIndex() + 1) + "  •  "
                    + entry.typeLabel());
            meta.getStyleClass().add("annotation-cell-meta");

            VBox box = new VBox(2, meta);
            box.getStyleClass().add("annotation-cell");
            if (!entry.summary().isEmpty()) {
                Label text = new Label(entry.summary());
                text.getStyleClass().add("annotation-cell-text");
                text.setWrapText(true);
                text.setMaxHeight(56);
                box.getChildren().add(text);
            }
            HBox.setHgrow(box, Priority.ALWAYS);

            PdfAnnotationObject annotation = entry.annotation();
            Color color = annotation.getColor();
            if (color == null) {
                setGraphic(box);
            } else {
                Region swatch = new Region();
                swatch.getStyleClass().add("annotation-color-swatch");
                swatch.setStyle("-fx-background-color: " + toCssColor(color) + ";");
                HBox row = new HBox(6, swatch, box);
                row.setAlignment(Pos.TOP_LEFT);
                row.getStyleClass().add("annotation-cell-row");
                setGraphic(row);
            }
            setText(null);
        }

        /** JavaFX Color（透明度含む）を CSS の #RRGGBB 表記へ変換する。 */
        private static String toCssColor(Color c) {
            return String.format("#%02X%02X%02X",
                    (int) Math.round(c.getRed() * 255),
                    (int) Math.round(c.getGreen() * 255),
                    (int) Math.round(c.getBlue() * 255));
        }
    }
}
