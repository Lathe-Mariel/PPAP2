package com.ppap2.view;

import com.ppap2.viewmodel.CorrectionViewModel;
import com.ppap2.viewmodel.MainViewModel;

import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * 校正指示一覧パネル（仕様17・20）。
 *
 * <p>CorrectionObject はPDFへ保存されないため、本パネルはアプリ起動中に
 * 作成した指示のみ表示する（再読込後は annotation 単位で編集する）。
 * 選択で対象ページへ移動し、該当グループ全体を選択状態にする。</p>
 *
 * <p>改修: パネル右上の「×」ボタンでパネルを非表示にする。</p>
 */
public final class CorrectionPanelView {

    private final VBox root = new VBox();

    public CorrectionPanelView(MainViewModel vm, Runnable onClose) {
        root.getStyleClass().add("correction-panel");

        // タイトル行（右上に「×」閉じボタン。改修）
        root.getChildren().add(PanelHeader.titleRow("校正指示", onClose));

        ListView<CorrectionViewModel.CorrectionEntry> list =
                new ListView<>(vm.getCorrections().getCorrections());
        list.getStyleClass().add("correction-list");
        list.setCellFactory(lv -> new CorrectionCell());
        list.setPlaceholder(new Label("（このセッションの指示はありません）"));
        VBox.setVgrow(list, Priority.ALWAYS);
        list.getSelectionModel().selectedItemProperty().addListener((o, ov, nv) -> {
            if (nv != null) {
                vm.jumpToCorrection(nv);
            }
        });

        Label hint = new Label("Text Select で範囲を選び、右クリックから作成します");
        hint.getStyleClass().add("panel-hint");
        hint.setWrapText(true);

        root.getChildren().addAll(list, hint);
    }

    public javafx.scene.Node getNode() {
        return root;
    }

    private static final class CorrectionCell
            extends ListCell<CorrectionViewModel.CorrectionEntry> {

        @Override
        protected void updateItem(CorrectionViewModel.CorrectionEntry entry, boolean empty) {
            super.updateItem(entry, empty);
            if (empty || entry == null) {
                setGraphic(null);
                setText(null);
                return;
            }
            Label meta = new Label("p." + (entry.pageIndex() + 1) + "  •  "
                    + entry.type().getLabel());
            meta.getStyleClass().add("correction-cell-meta");
            Label text = new Label(entry.note() == null || entry.note().isBlank()
                    ? "（注記なし）" : entry.note());
            text.getStyleClass().add("correction-cell-text");
            text.setWrapText(true);
            text.setMaxHeight(40);
            VBox box = new VBox(2, meta, text);
            box.getStyleClass().add("correction-cell");
            setGraphic(box);
            setText(null);
        }
    }
}
