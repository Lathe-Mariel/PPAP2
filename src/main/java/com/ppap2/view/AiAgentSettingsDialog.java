/*
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.ppap2.view;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.ppap2.ai.AiAgent;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.cell.CheckBoxTableCell;
import javafx.scene.control.cell.TextFieldTableCell;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/**
 * AIエージェント名・起動コード・「画像で渡す」・「校正記号で赤入れ」の
 * 対応表を編集するダイアログ（改修）。
 *
 * <p>「設定」ボタンから開く。表の行をダブルクリックして編集し、「追加」「削除」で
 * 行を増減できる。OK で {@link #showAndApply()} が新しい一覧を返す。</p>
 */
final class AiAgentSettingsDialog extends Dialog<ButtonType> {

    private final TableView<AgentRow> table = new TableView<>();
    private List<AiAgent> result;

    AiAgentSettingsDialog(Window owner, List<AiAgent> agents) {
        if (owner != null) {
            initOwner(owner);
        }
        setTitle("AIエージェントの設定");
        setHeaderText(null);

        table.setEditable(true);
        table.getSelectionModel().setCellSelectionEnabled(false);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("「追加」で AI エージェントを登録してください"));

        TableColumn<AgentRow, String> nameColumn = new TableColumn<>("AIエージェント");
        nameColumn.setCellValueFactory(cell -> cell.getValue().name);
        nameColumn.setCellFactory(TextFieldTableCell.forTableColumn());
        nameColumn.setOnEditCommit(event ->
                event.getRowValue().name.set(event.getNewValue()));
        nameColumn.setPrefWidth(170);

        TableColumn<AgentRow, String> commandColumn = new TableColumn<>("起動コード");
        commandColumn.setCellValueFactory(cell -> cell.getValue().command);
        commandColumn.setCellFactory(TextFieldTableCell.forTableColumn());
        commandColumn.setOnEditCommit(event ->
                event.getRowValue().command.set(event.getNewValue()));
        commandColumn.setPrefWidth(300);

        TableColumn<AgentRow, Boolean> imagesColumn = new TableColumn<>("画像で渡す");
        imagesColumn.setCellValueFactory(cell -> cell.getValue().sendAsImages);
        imagesColumn.setCellFactory(CheckBoxTableCell.forTableColumn(imagesColumn));
        imagesColumn.setEditable(true);
        imagesColumn.setPrefWidth(90);

        // 校正記号（赤入れ）で指摘させるか（改修）
        TableColumn<AgentRow, Boolean> marksColumn = new TableColumn<>("校正記号で赤入れ");
        marksColumn.setCellValueFactory(cell -> cell.getValue().correctionMarks);
        marksColumn.setCellFactory(CheckBoxTableCell.forTableColumn(marksColumn));
        marksColumn.setEditable(true);
        marksColumn.setPrefWidth(120);

        table.getColumns().addAll(nameColumn, commandColumn, imagesColumn, marksColumn);

        if (agents != null) {
            for (AiAgent agent : agents) {
                table.getItems().add(new AgentRow(agent.name(), agent.command(),
                        agent.sendAsImages(), agent.correctionMarks()));
            }
        }

        Button addButton = new Button("追加");
        addButton.setOnAction(e -> {
            AgentRow row = new AgentRow(
                    "AIエージェント" + (table.getItems().size() + 1), "", false, false);
            table.getItems().add(row);
            table.getSelectionModel().select(row);
            table.scrollTo(row);
        });
        Button removeButton = new Button("削除");
        removeButton.setOnAction(e -> {
            AgentRow row = table.getSelectionModel().getSelectedItem();
            if (row != null) {
                table.getItems().remove(row);
            }
        });
        HBox buttons = new HBox(8, addButton, removeButton);
        buttons.setAlignment(Pos.CENTER_LEFT);

        Label hint = new Label("行をダブルクリックして編集します。AI エージェントを"
                + "起動するコマンドだけを入力してください。開いている PDF のパスは"
                + "アプリが自動で渡します。Ollama のモデルで Claude Code を使う場合は"
                + "「ollama launch claude --model <モデル名>」の形式で入力してください"
                + "（「ollama --model ...」では PDF のパスがサブコマンドとして解釈されて"
                + "失敗します。「ollama run ...」は会話モデルを直接起動するだけで PDF を"
                + "読めないため使用できません）。「画像で渡す」を ON にすると、PDF を"
                + "ページ画像（JPEG）に変換して AI エージェントへ渡します。"
                + "「校正記号で赤入れ」を ON にすると、AI は訂正箇所を校正記号"
                + "（削除・挿入・訂正・注記）付きで返し、PDF を変更せずに"
                + "ビューワへ重ねて表示します。");
        hint.setWrapText(true);

        VBox content = new VBox(8, table, buttons, hint);
        VBox.setVgrow(table, Priority.ALWAYS);
        getDialogPane().setContent(content);
        getDialogPane().setPrefWidth(760);
        getDialogPane().setPrefHeight(380);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        Button okButton = (Button) getDialogPane().lookupButton(ButtonType.OK);
        okButton.addEventFilter(ActionEvent.ACTION, event -> {
            List<AiAgent> collected = collect();
            String error = validate(collected);
            if (error != null) {
                event.consume();
                showValidationError(error);
                return;
            }
            result = collected;
        });
    }

    /** OK のときだけ新しい一覧を返す（取消・ウィンドウを閉じた場合は null）。 */
    List<AiAgent> showAndApply() {
        showAndWait().filter(button -> button == ButtonType.OK);
        return result;
    }

    private List<AiAgent> collect() {
        List<AiAgent> agents = new ArrayList<>();
        for (AgentRow row : table.getItems()) {
            String name = row.name.get() == null ? "" : row.name.get().strip();
            String command = row.command.get() == null ? "" : row.command.get().strip();
            if (name.isEmpty() && command.isEmpty()) {
                continue;
            }
            agents.add(new AiAgent(name, command, row.sendAsImages.get(),
                    row.correctionMarks.get()));
        }
        return agents;
    }

    private static String validate(List<AiAgent> agents) {
        Set<String> names = new HashSet<>();
        for (AiAgent agent : agents) {
            if (agent.name().isEmpty()) {
                return "AIエージェント名を入力してください。";
            }
            if (!names.add(agent.name().toLowerCase(java.util.Locale.ROOT))) {
                return "AIエージェント名が重複しています: " + agent.name();
            }
        }
        return null;
    }

    private void showValidationError(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(getDialogPane().getScene().getWindow());
        alert.setTitle("AIエージェントの設定");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    /** 表の1行（編集可能なプロパティ）。 */
    private static final class AgentRow {
        private final SimpleStringProperty name;
        private final SimpleStringProperty command;
        private final BooleanProperty sendAsImages;
        /** 校正記号（赤入れ）で指摘させるか（改修）。 */
        private final BooleanProperty correctionMarks;

        private AgentRow(String name, String command, boolean sendAsImages,
                boolean correctionMarks) {
            this.name = new SimpleStringProperty(name);
            this.command = new SimpleStringProperty(command);
            this.sendAsImages = new SimpleBooleanProperty(sendAsImages);
            this.correctionMarks = new SimpleBooleanProperty(correctionMarks);
        }
    }
}
