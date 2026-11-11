package com.ppap2.view;

import java.time.format.DateTimeFormatter;

import com.ppap2.model.CommentStatus;
import com.ppap2.viewmodel.MainViewModel;

import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * コメント一覧パネル（仕様12：ページ番号・作成者・作成日時・内容・状態）。
 * 選択で対象ページへジャンプし、該当コメントを選択状態にする。
 *
 * <p>改修: パネル右上の「×」ボタンでパネルを非表示にする。</p>
 */
public final class CommentListView {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");

    private final VBox root = new VBox();

    public CommentListView(MainViewModel vm, Runnable onClose) {
        root.getStyleClass().add("comment-list-panel");

        // タイトル行（右上に「×」閉じボタン。改修）
        root.getChildren().add(PanelHeader.titleRow("コメント一覧", onClose));

        ListView<MainViewModel.CommentEntry> list = new ListView<>(vm.getComments());
        list.getStyleClass().add("comment-list");
        list.setCellFactory(lv -> new CommentCell());
        VBox.setVgrow(list, javafx.scene.layout.Priority.ALWAYS);
        list.getSelectionModel().selectedItemProperty().addListener((o, ov, nv) -> {
            if (nv != null) {
                vm.jumpToComment(nv);
            }
        });

        root.getChildren().add(list);
    }

    public javafx.scene.Node getNode() {
        return root;
    }

    private static class CommentCell extends ListCell<MainViewModel.CommentEntry> {

        @Override
        protected void updateItem(MainViewModel.CommentEntry entry, boolean empty) {
            super.updateItem(entry, empty);
            if (empty || entry == null) {
                setGraphic(null);
                setText(null);
                return;
            }
            Label meta = new Label("p." + (entry.pageIndex() + 1) + "  •  "
                    + (entry.comment().getAuthor().isEmpty() ? "作成者なし" : entry.comment().getAuthor())
                    + "  •  "
                    + (entry.comment().getCreatedAt() == null ? ""
                            : entry.comment().getCreatedAt().format(DATE_FORMAT))
                    + (entry.comment().getStatus() == CommentStatus.RESOLVED ? "  •  対応済み" : ""));
            meta.getStyleClass().add("comment-cell-meta");
            Label text = new Label(entry.comment().getText().isEmpty()
                    ? "（本文なし）" : entry.comment().getText());
            text.getStyleClass().add("comment-cell-text");
            text.setWrapText(true);
            text.setMaxHeight(56);
            VBox box = new VBox(2, meta, text);
            box.getStyleClass().add("comment-cell");
            HBox.setHgrow(box, Priority.ALWAYS);
            setGraphic(box);
            setText(null);
        }
    }
}
