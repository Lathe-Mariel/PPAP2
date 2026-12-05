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

import java.util.List;

import com.ppap2.adapter.AppPreferences;

import javafx.beans.binding.Bindings;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.Line;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.QuadCurveTo;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import javafx.stage.Window;

/**
 * 校正記号の一覧を表示するポップアップウィンドウ（改修）。
 *
 * <p>ヘルプメニューの「校正記号を表示（α）」から開く。代表的な校正記号を、
 * 記号の見本（赤字の校正記号を書き込んだ例）と例文で簡易説明する。
 * アプリ本体とは独立したウィンドウで、開いたままPDFの校正作業を続けられる。</p>
 */
final class ProofreadingMarksView {

    /** 記号の種類（見本の描き分けに使う）。 */
    private enum Kind {
        REPLACE,
        DELETE_CLOSE,
        DELETE_SPACE,
        INSERT,
        SWAP,
        ITALIC,
        SUBSCRIPT,
        SUPERSCRIPT,
        LINE_BREAK,
        NO_LINE_BREAK
    }

    /** 一覧の1項目（記号の種類・名称・例文）。 */
    private record Mark(Kind kind, String name, String example) {
    }

    /** 赤字の校正記号に使う色。 */
    private static final Color MARK_COLOR = Color.web("#c62828");
    /** 例文・見本の文字色。 */
    private static final Color INK_COLOR = Color.web("#222222");

    /** 表示する校正記号（10項目）。 */
    private static final List<Mark> MARKS = List.of(
            new Mark(Kind.REPLACE, "文字を取り換える",
                    "例：「校生」→「校正」"),
            new Mark(Kind.DELETE_CLOSE, "文字を削除して詰める",
                    "例：「赤入れを」→「赤入れ」"),
            new Mark(Kind.DELETE_SPACE, "文字を削除してその部分を空ける",
                    "例：「赤入れを」→「赤入れ　」"),
            new Mark(Kind.INSERT, "文字を挿入する",
                    "例：「校正」→「校正記号」"),
            new Mark(Kind.SWAP, "文字を入れ替える",
                    "例：「生校」→「校生」"),
            new Mark(Kind.ITALIC, "イタリックにする",
                    "例：「斜体」をイタリック体にする"),
            new Mark(Kind.SUBSCRIPT, "下付き文字にする",
                    "例：「H2O」→「H₂O」"),
            new Mark(Kind.SUPERSCRIPT, "上付き文字にする",
                    "例：「m2」→「m²」"),
            new Mark(Kind.LINE_BREAK, "改行する",
                    "例：「本日は晴天なり」→「本日は／晴天なり」"),
            new Mark(Kind.NO_LINE_BREAK, "改行しない",
                    "例：「本日は／晴天なり」→「本日は晴天なり」"));

    private ProofreadingMarksView() {
    }

    /** ポップアップウィンドウを表示する（既に開いていれば前面に出す）。 */
    static void show(Window owner) {
        if (openStage != null) {
            openStage.toFront();
            openStage.requestFocus();
            return;
        }
        Label title = new Label("校正記号");
        title.getStyleClass().add("proofreading-marks-title");
        Label hint = new Label(
                "代表的な校正記号と例文です。赤字で記号を書き、余白に指示を添えます。");
        hint.getStyleClass().add("proofreading-marks-hint");
        hint.setWrapText(true);

        ListView<Mark> list = new ListView<>(
                FXCollections.observableArrayList(MARKS));
        list.getStyleClass().add("proofreading-marks-list");
        list.setCellFactory(lv -> new MarkCell());
        list.setFocusTraversable(false);
        VBox.setVgrow(list, Priority.ALWAYS);

        VBox root = new VBox(8, title, hint, list);
        root.getStyleClass().add("proofreading-marks-root");
        // アプリ全体の文字サイズ設定を反映する（改修）
        root.setStyle("-fx-font-size: "
                + AppPreferences.loadUiFontSize() + "px;");
        Scene scene = new Scene(root, 580, 600);
        scene.getStylesheets().add(ProofreadingMarksView.class
                .getResource("/css/app.css").toExternalForm());

        Stage stage = new Stage();
        if (owner != null) {
            stage.initOwner(owner);
        }
        stage.setTitle("校正記号");
        stage.setScene(scene);
        stage.setMinWidth(420);
        stage.setMinHeight(300);
        stage.setOnHidden(e -> openStage = null);
        openStage = stage;
        stage.show();
    }

    /** 開いているポップアップウィンドウ（多重表示を防ぐ）。 */
    private static Stage openStage;

    /** 1項目を「記号の見本」＋「名称・例文」で表示するセル。 */
    private static final class MarkCell extends ListCell<Mark> {

        private final Label name = new Label();
        private final Label example = new Label();
        private final VBox text = new VBox(4, name, example);
        private final HBox row = new HBox(12, text);
        private final Pane symbolHolder = new Pane();

        MarkCell() {
            symbolHolder.setMinSize(152, 48);
            symbolHolder.setPrefSize(152, 48);
            symbolHolder.setMaxSize(152, 48);
            name.getStyleClass().add("proofreading-mark-name");
            example.getStyleClass().add("proofreading-mark-example");
            example.setWrapText(true);
            example.setMinWidth(0);
            name.setMinWidth(0);
            HBox.setHgrow(text, Priority.ALWAYS);
            text.setMaxWidth(Double.MAX_VALUE);
            text.setMinWidth(0);
            text.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("proofreading-mark-row");
            row.setAlignment(Pos.CENTER_LEFT);
            row.getChildren().add(0, symbolHolder);
            // 説明が長くても横スクロールバーを出さないよう、行幅をセル幅に合わせる
            row.prefWidthProperty().bind(Bindings.createDoubleBinding(
                    () -> Math.max(0, getWidth() - 4), widthProperty()));
        }

        @Override
        protected void updateItem(Mark mark, boolean empty) {
            super.updateItem(mark, empty);
            if (empty || mark == null) {
                setGraphic(null);
                return;
            }
            name.setText(mark.name());
            example.setText(mark.example());
            symbolHolder.getChildren().setAll(buildSample(mark.kind()));
            setGraphic(row);
        }
    }

    // ------------------------------------------------------ 記号の見本

    /** 記号の見本（白い紙に赤字の校正記号を書き込んだ例）を作る。 */
    private static Node buildSample(Kind kind) {
        Pane paper = new Pane();
        paper.getStyleClass().add("proofreading-mark-paper");
        paper.setMinSize(152, 48);
        paper.setPrefSize(152, 48);
        paper.setMaxSize(152, 48);
        switch (kind) {
            case REPLACE -> {
                paper.getChildren().add(ink("校生", 14, 34, 17));
                paper.getChildren().add(oval(41, 28, 12, 12));
                paper.getChildren().add(arrow(55, 16, 71, 16));
                paper.getChildren().add(mark("正", 77, 20, 14));
            }
            case DELETE_CLOSE -> {
                paper.getChildren().add(ink("赤入れを", 8, 34, 14));
                paper.getChildren().add(oval(62, 28, 9, 11));
                paper.getChildren().add(line(51, 16, 73, 40));
                paper.getChildren().add(mark("トル", 78, 18, 11));
            }
            case DELETE_SPACE -> {
                paper.getChildren().add(ink("赤入れを", 8, 34, 14));
                paper.getChildren().add(oval(62, 28, 9, 11));
                paper.getChildren().add(line(51, 16, 73, 40));
                paper.getChildren().addAll(
                        mark("トル", 78, 17, 11), mark("アキ", 78, 33, 10));
            }
            case INSERT -> {
                paper.getChildren().add(ink("校正", 14, 34, 17));
                paper.getChildren().add(caret(46, 34));
                paper.getChildren().add(mark("記号", 38, 16, 11));
                paper.getChildren().add(line(50, 20, 50, 23));
                paper.getChildren().add(arrowHead(50, 24, Math.PI / 2));
            }
            case SWAP -> {
                paper.getChildren().add(ink("生校", 14, 32, 17));
                paper.getChildren().add(curve(16, 15, 31, 5, 46, 15));
                paper.getChildren().add(arrowHead(46, 15,
                        Math.atan2(15 - 5, 46 - 31)));
                paper.getChildren().add(curve(46, 35, 31, 45, 16, 35));
                paper.getChildren().add(arrowHead(16, 35,
                        Math.atan2(35 - 45, 16 - 31)));
                paper.getChildren().add(mark("逆", 58, 24, 12));
            }
            case ITALIC -> {
                paper.getChildren().add(ink("斜体", 14, 31, 17));
                paper.getChildren().add(wave(14, 4, 38));
                paper.getChildren().add(mark("イタ", 56, 24, 11));
            }
            case SUBSCRIPT -> {
                paper.getChildren().add(ink("H2O", 14, 34, 17));
                paper.getChildren().add(oval(32, 28, 8, 11));
                paper.getChildren().add(mark("下", 62, 21, 13));
                paper.getChildren().add(line(59, 17, 46, 22));
                paper.getChildren().add(arrowHead(45, 22,
                        Math.atan2(22 - 17, 45 - 46)));
            }
            case SUPERSCRIPT -> {
                paper.getChildren().add(ink("m2", 14, 34, 17));
                paper.getChildren().add(oval(37, 28, 8, 11));
                paper.getChildren().add(mark("上", 62, 21, 13));
                paper.getChildren().add(line(59, 25, 49, 20));
                paper.getChildren().add(arrowHead(48, 20,
                        Math.atan2(20 - 25, 48 - 49)));
            }
            case LINE_BREAK -> {
                paper.getChildren().add(ink("本日は晴", 8, 18, 12));
                paper.getChildren().add(ink("天なり", 30, 38, 12));
                paper.getChildren().add(line(68, 8, 68, 40));
                paper.getChildren().add(line(68, 40, 56, 40));
                paper.getChildren().add(arrowHead(55, 40, Math.PI));
                paper.getChildren().add(mark("キリ", 78, 18, 10));
            }
            case NO_LINE_BREAK -> {
                paper.getChildren().add(ink("本日は", 6, 16, 12));
                paper.getChildren().add(ink("晴天なり", 6, 38, 12));
                // 2行の行末・行頭を右余白でつなぐ「ツナギ」の記号
                paper.getChildren().add(line(104, 16, 104, 38));
                paper.getChildren().add(line(104, 16, 92, 16));
                paper.getChildren().add(line(104, 38, 92, 38));
                paper.getChildren().add(arrowHead(91, 16, Math.PI));
                paper.getChildren().add(arrowHead(91, 38, Math.PI));
                paper.getChildren().add(mark("ツナギ", 112, 28, 9));
            }
        }
        return paper;
    }

    /** 見本の黒文字。 */
    private static Text ink(String text, double x, double baseline, double size) {
        Text node = new Text(x, baseline, text);
        node.setFill(INK_COLOR);
        node.setFont(Font.font(size));
        return node;
    }

    /** 見本の赤文字（校正記号・指示）。 */
    private static Text mark(String text, double x, double baseline, double size) {
        Text node = new Text(x, baseline, text);
        node.setFill(MARK_COLOR);
        node.setFont(Font.font(size));
        return node;
    }

    /** 赤字の楕円（対象文字を囲む）。 */
    private static Ellipse oval(double cx, double cy, double rx, double ry) {
        Ellipse ellipse = new Ellipse(cx, cy, rx, ry);
        ellipse.setFill(Color.TRANSPARENT);
        ellipse.setStroke(MARK_COLOR);
        ellipse.setStrokeWidth(1.4);
        return ellipse;
    }

    /** 赤字の直線。 */
    private static Line line(double x1, double y1, double x2, double y2) {
        Line line = new Line(x1, y1, x2, y2);
        line.setStroke(MARK_COLOR);
        line.setStrokeWidth(1.4);
        return line;
    }

    /** 赤字の矢印（線＋矢じり）。 */
    private static Node arrow(double x1, double y1, double x2, double y2) {
        return new Group(line(x1, y1, x2, y2),
                arrowHead(x2, y2, Math.atan2(y2 - y1, x2 - x1)));
    }

    /** 挿入位置を示す山形（∧）。 */
    private static Polyline caret(double x, double baseline) {
        Polyline caret = new Polyline(x, baseline - 1, x + 4, baseline - 9,
                x + 8, baseline - 1);
        caret.setStroke(MARK_COLOR);
        caret.setStrokeWidth(1.4);
        caret.setFill(Color.TRANSPARENT);
        return caret;
    }

    /** 赤字の曲線（2次ベジェ）。 */
    private static Path curve(double x1, double y1, double cx, double cy,
            double x2, double y2) {
        Path path = new Path(new MoveTo(x1, y1),
                new QuadCurveTo(cx, cy, x2, y2));
        path.setStroke(MARK_COLOR);
        path.setStrokeWidth(1.4);
        path.setFill(Color.TRANSPARENT);
        return path;
    }

    /** 赤字の波線（イタリックを示す）。 */
    private static Path wave(double startX, double amplitude, double width) {
        double y = 38;
        Path path = new Path(new MoveTo(startX, y));
        double step = width / 3;
        for (int i = 0; i < 3; i++) {
            double cx = startX + step * (i + 0.5);
            double x = startX + step * (i + 1);
            path.getElements().add(new QuadCurveTo(cx,
                    y + (i % 2 == 0 ? -amplitude : amplitude), x, y));
        }
        path.setStroke(MARK_COLOR);
        path.setStrokeWidth(1.2);
        path.setFill(Color.TRANSPARENT);
        return path;
    }

    /** 矢印の矢じり（tipX, tipY が先端、angle は進む方向）。 */
    private static Polygon arrowHead(double tipX, double tipY, double angle) {
        double length = 7;
        double spread = 0.5;
        double x1 = tipX - length * Math.cos(angle - spread);
        double y1 = tipY - length * Math.sin(angle - spread);
        double x2 = tipX - length * Math.cos(angle + spread);
        double y2 = tipY - length * Math.sin(angle + spread);
        Polygon head = new Polygon(tipX, tipY, x1, y1, x2, y2);
        head.setFill(MARK_COLOR);
        head.setStroke(Color.TRANSPARENT);
        return head;
    }
}
