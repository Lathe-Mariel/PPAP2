package com.ppap2.view;

import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;

/**
 * ステータスバー。状態メッセージ・スキャン判定・ページ情報を表示する。
 */
public class StatusBarView {

    private final HBox node;
    private final StringProperty message = new SimpleStringProperty("");
    private final StringProperty textInfoStatus = new SimpleStringProperty("");
    private final StringProperty pageInfo = new SimpleStringProperty("");

    public StatusBarView() {
        node = new HBox(10);
        node.getStyleClass().add("status-bar");

        Label messageLabel = new Label();
        messageLabel.textProperty().bind(message);
        messageLabel.getStyleClass().add("status-message");

        Label textInfoLabel = new Label();
        textInfoLabel.textProperty().bind(textInfoStatus);
        textInfoLabel.getStyleClass().add("status-text-info");

        Label pageLabel = new Label();
        pageLabel.textProperty().bind(pageInfo);
        pageLabel.getStyleClass().add("status-page");
        HBox.setHgrow(pageLabel, Priority.ALWAYS);
        pageLabel.setMaxWidth(Double.MAX_VALUE);

        node.getChildren().addAll(messageLabel, textInfoLabel, pageLabel);
    }

    public Node getNode() {
        return node;
    }

    public StringProperty messageProperty() {
        return message;
    }

    /** スキャンPDF判定メッセージ（未表示時は空文字列）。 */
    public StringProperty textInfoStatusProperty() {
        return textInfoStatus;
    }

    public StringProperty pageInfoProperty() {
        return pageInfo;
    }
}
