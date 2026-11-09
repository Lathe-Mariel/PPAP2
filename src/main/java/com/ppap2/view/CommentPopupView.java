package com.ppap2.view;

import java.time.format.DateTimeFormatter;

import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentStatus;
import com.ppap2.viewmodel.AnnotationViewModel;

import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Popup;

/**
 * コメントのミニウィンドウ（仕様12：本文・作成者・作成日時を表示、編集可）。
 * アイコンのクリックで表示する。本文・状態の編集は確定時に1 Undo。
 */
public final class CommentPopupView {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");

    private final AnnotationViewModel vm;
    private final Popup popup = new Popup();
    private final Label authorLabel = new Label();
    private final Label dateLabel = new Label();
    private final TextArea body = new TextArea();
    private final ToggleButton statusButton = new ToggleButton("対応済み");

    private CommentAnnotation current;

    public CommentPopupView(AnnotationViewModel vm) {
        this.vm = vm;
        popup.setAutoHide(true);
        popup.setAutoFix(true);
        popup.setHideOnEscape(true);

        VBox content = new VBox(6);
        content.getStyleClass().add("comment-popup");

        authorLabel.getStyleClass().add("comment-popup-author");
        dateLabel.getStyleClass().add("comment-popup-date");
        HBox header = new HBox(8, authorLabel, dateLabel);

        body.getStyleClass().add("comment-popup-body");
        body.setPrefRowCount(4);
        body.setPrefColumnCount(24);
        body.setWrapText(true);

        statusButton.getStyleClass().add("comment-popup-status");
        statusButton.setOnAction(e -> {
            if (current != null) {
                vm.changeCommentStatus(current,
                        statusButton.isSelected() ? CommentStatus.RESOLVED : CommentStatus.OPEN);
            }
        });

        Button deleteButton = new Button("削除");
        deleteButton.getStyleClass().add("comment-popup-button");
        deleteButton.setOnAction(e -> {
            if (current != null) {
                vm.delete(java.util.List.of(current));
                hide();
            }
        });
        Button closeButton = new Button("閉じる");
        closeButton.getStyleClass().add("comment-popup-button");
        closeButton.setOnAction(e -> hide());

        HBox buttons = new HBox(6, statusButton, deleteButton, closeButton);
        HBox.setHgrow(statusButton, Priority.ALWAYS);

        content.getChildren().addAll(header, body, buttons);
        popup.getContent().add(content);
        popup.setOnHidden(e -> commit());
    }

    /** コメントを表示する（既に開いていた内容は確定する）。 */
    public void show(CommentAnnotation comment, Node anchor) {
        commit();
        current = comment;
        authorLabel.setText(comment.getAuthor().isEmpty() ? "作成者なし" : comment.getAuthor());
        dateLabel.setText(comment.getCreatedAt() == null ? ""
                : comment.getCreatedAt().format(DATE_FORMAT));
        body.setText(comment.getText());
        statusButton.setSelected(comment.getStatus() == CommentStatus.RESOLVED);

        double screenX;
        double screenY;
        Bounds sb = anchor.localToScreen(anchor.getBoundsInLocal());
        if (sb != null) {
            screenX = sb.getMaxX() + 6;
            screenY = sb.getMinY() - 4;
        } else {
            Bounds wb = anchor.getScene().getWindow().getScene()
                    .getRoot().getLayoutBounds();
            screenX = wb.getMaxX() - 280;
            screenY = wb.getMinY() + 60;
        }
        popup.show(anchor, screenX, screenY);
        body.requestFocus();
    }

    public void hide() {
        if (popup.isShowing()) {
            popup.hide();
        } else {
            commit();
        }
    }

    /** 開いているコメントの編集内容を確定する（未変更なら何もしない）。 */
    private void commit() {
        if (current != null) {
            CommentAnnotation target = current;
            current = null;
            vm.changeCommentText(target, body.getText());
        }
    }

    public boolean isShowing() {
        return popup.isShowing();
    }
}
