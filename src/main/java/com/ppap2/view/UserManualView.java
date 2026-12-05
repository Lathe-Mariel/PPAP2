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

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.ppap2.adapter.AppPreferences;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.stage.Stage;
import javafx.stage.Window;

/**
 * ユーザマニュアルを表示するポップアップウィンドウ（改修）。
 *
 * <p>ヘルプメニューの「ユーザマニュアル（β）」から開く。マニュアル本体は
 * {@code docs/user-manual.md}（Markdown）として管理し、クラスパス上の
 * {@code /docs/user-manual.md} を読み込んで簡易レンダリングする。
 * 対応する書式は見出し・段落・箇条書き・表・コードブロック・
 * 水平線・インラインの太字／コード。</p>
 */
final class UserManualView {

    /** マニュアルの Markdown リソース。 */
    private static final String MANUAL_RESOURCE = "/docs/user-manual.md";

    /** 開いているポップアップウィンドウ（多重表示を防ぐ）。 */
    private static Stage openStage;

    private UserManualView() {
    }

    /** ポップアップウィンドウを表示する（既に開いていれば前面に出す）。 */
    static void show(Window owner) {
        if (openStage != null) {
            openStage.toFront();
            openStage.requestFocus();
            return;
        }
        VBox content;
        try {
            content = render(loadManualMarkdown());
        } catch (IOException e) {
            Label error = new Label("ユーザマニュアルを読み込めませんでした。\n"
                    + e.getMessage());
            error.setWrapText(true);
            content = new VBox(error);
        }
        content.getStyleClass().add("user-manual-root");
        // アプリ全体の文字サイズ設定を反映する（改修）
        content.setStyle("-fx-font-size: "
                + AppPreferences.loadUiFontSize() + "px;");

        ScrollPane scroll = new ScrollPane(content);
        scroll.getStyleClass().add("user-manual-scroll");
        scroll.setFitToWidth(true);
        scroll.setPannable(true);

        Scene scene = new Scene(scroll, 880, 720);
        scene.getStylesheets().add(UserManualView.class
                .getResource("/css/app.css").toExternalForm());

        Stage stage = new Stage();
        if (owner != null) {
            stage.initOwner(owner);
        }
        stage.setTitle("ユーザマニュアル");
        stage.setScene(scene);
        stage.setMinWidth(480);
        stage.setMinHeight(320);
        stage.setOnHidden(e -> openStage = null);
        openStage = stage;
        stage.show();
    }

    /** クラスパスからマニュアルの Markdown を読み込む。 */
    static String loadManualMarkdown() throws IOException {
        try (InputStream in = UserManualView.class
                .getResourceAsStream(MANUAL_RESOURCE)) {
            if (in == null) {
                throw new IOException("マニュアルが見つかりません: " + MANUAL_RESOURCE);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    // ---------------------------------------------------------- Markdown

    /** Markdown を JavaFX のノードへ簡易レンダリングする。 */
    static VBox render(String markdown) {
        List<String> lines = List.of(markdown
                .replace("\r\n", "\n").replace('\r', '\n').split("\n", -1));
        VBox box = new VBox(8);
        box.setFillWidth(true);
        int i = 0;
        while (i < lines.size()) {
            String line = lines.get(i);
            String trimmed = line.strip();
            if (trimmed.isEmpty()) {
                i++;
                continue;
            }
            if (trimmed.startsWith("```")) {
                List<String> code = new ArrayList<>();
                i++;
                while (i < lines.size()
                        && !lines.get(i).strip().startsWith("```")) {
                    code.add(lines.get(i));
                    i++;
                }
                if (i < lines.size()) {
                    i++; // 閉じるフェンス
                }
                box.getChildren().add(codeBlock(code));
                continue;
            }
            if (trimmed.startsWith("|")) {
                List<String> tableLines = new ArrayList<>();
                while (i < lines.size()
                        && lines.get(i).strip().startsWith("|")) {
                    tableLines.add(lines.get(i).strip());
                    i++;
                }
                box.getChildren().add(table(tableLines));
                continue;
            }
            if (trimmed.startsWith("#")) {
                int level = 0;
                while (level < trimmed.length() && trimmed.charAt(level) == '#') {
                    level++;
                }
                box.getChildren().add(heading(level, trimmed.substring(level).strip()));
                i++;
                continue;
            }
            if (isHorizontalRule(trimmed)) {
                Separator rule = new Separator();
                rule.getStyleClass().add("user-manual-rule");
                box.getChildren().add(rule);
                i++;
                continue;
            }
            if (isListItem(line)) {
                VBox items = new VBox(3);
                while (i < lines.size() && isListItem(lines.get(i))) {
                    items.getChildren().add(listItem(lines.get(i)));
                    i++;
                }
                box.getChildren().add(items);
                continue;
            }
            // 段落（空行・別ブロックまでを1つにまとめる）
            StringBuilder paragraph = new StringBuilder(trimmed);
            i++;
            while (i < lines.size()) {
                String next = lines.get(i).strip();
                if (next.isEmpty() || startsBlock(next)) {
                    break;
                }
                appendWithSmartSpace(paragraph, next);
                i++;
            }
            TextFlow flow = inlineFlow(paragraph.toString(), false);
            flow.getStyleClass().add("user-manual-paragraph");
            flow.setMaxWidth(Double.MAX_VALUE);
            box.getChildren().add(flow);
        }
        return box;
    }

    /** 見出し（# の数に応じたスタイル）。 */
    private static Label heading(int level, String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.setMaxWidth(Double.MAX_VALUE);
        int normalized = Math.min(Math.max(level, 1), 4);
        label.getStyleClass().add("user-manual-h" + normalized);
        return label;
    }

    /** 箇条書きの1項目（インデント付き）。 */
    private static Node listItem(String raw) {
        int indent = 0;
        while (indent < raw.length() && raw.charAt(indent) == ' ') {
            indent++;
        }
        String content = raw.substring(indent).strip();
        // 先頭の - / * / + を除く
        content = content.substring(1).strip();
        Label bullet = new Label(indent >= 2 ? "◦" : "•");
        bullet.getStyleClass().add("user-manual-bullet");
        TextFlow flow = inlineFlow(content, false);
        flow.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(flow, Priority.ALWAYS);
        HBox row = new HBox(6, bullet, flow);
        row.getStyleClass().add("user-manual-list-item");
        row.setAlignment(Pos.TOP_LEFT);
        row.setPadding(new Insets(0, 0, 0, (indent / 2) * 16));
        return row;
    }

    /** Markdown の表を GridPane で表示する。 */
    private static GridPane table(List<String> rows) {
        GridPane grid = new GridPane();
        grid.getStyleClass().add("user-manual-table");
        grid.setMaxWidth(Double.MAX_VALUE);
        List<List<String>> cells = new ArrayList<>();
        for (String row : rows) {
            List<String> parsed = parseTableRow(row);
            if (!isTableSeparator(parsed)) {
                cells.add(parsed);
            }
        }
        int columns = cells.stream().mapToInt(List::size).max().orElse(0);
        if (columns == 0) {
            return grid;
        }
        for (int c = 0; c < columns; c++) {
            ColumnConstraints constraints = new ColumnConstraints();
            constraints.setPercentWidth(100.0 / columns);
            constraints.setHgrow(Priority.ALWAYS);
            grid.getColumnConstraints().add(constraints);
        }
        for (int r = 0; r < cells.size(); r++) {
            List<String> row = cells.get(r);
            for (int c = 0; c < columns; c++) {
                String text = c < row.size() ? row.get(c) : "";
                TextFlow cell = inlineFlow(text, r == 0);
                cell.getStyleClass().add(r == 0
                        ? "user-manual-table-header" : "user-manual-table-cell");
                cell.setMaxWidth(Double.MAX_VALUE);
                grid.add(cell, c, r);
            }
        }
        return grid;
    }

    /** 表の1行をセルへ分割する。 */
    private static List<String> parseTableRow(String row) {
        String line = row.strip();
        if (line.startsWith("|")) {
            line = line.substring(1);
        }
        if (line.endsWith("|")) {
            line = line.substring(0, line.length() - 1);
        }
        List<String> cells = new ArrayList<>();
        for (String cell : line.split("\\|", -1)) {
            cells.add(cell.strip());
        }
        return cells;
    }

    /** 表の区切り行（| --- | :---: | など）か。 */
    private static boolean isTableSeparator(List<String> cells) {
        if (cells.isEmpty()) {
            return false;
        }
        for (String cell : cells) {
            if (!cell.matches(":?-{3,}:?")) {
                return false;
            }
        }
        return true;
    }

    /** コードブロック（等幅・折り返しなし）。 */
    private static Node codeBlock(List<String> code) {
        Label label = new Label(String.join("\n", code));
        label.getStyleClass().add("user-manual-code-block");
        label.setWrapText(false);
        VBox box = new VBox(label);
        box.getStyleClass().add("user-manual-code-box");
        box.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    /** インライン書式（**太字** と `コード`）を TextFlow にする。 */
    private static TextFlow inlineFlow(String text, boolean boldAll) {
        TextFlow flow = new TextFlow();
        flow.setLineSpacing(2);
        int index = 0;
        while (index < text.length()) {
            int bold = text.indexOf("**", index);
            int code = text.indexOf('`', index);
            int next = minPositive(bold, code);
            if (next < 0) {
                flow.getChildren().add(textNode(text.substring(index),
                        boldAll, false));
                break;
            }
            if (next > index) {
                flow.getChildren().add(textNode(text.substring(index, next),
                        boldAll, false));
            }
            if (next == code) {
                int end = text.indexOf('`', next + 1);
                if (end < 0) {
                    flow.getChildren().add(textNode(text.substring(next),
                            boldAll, false));
                    break;
                }
                flow.getChildren().add(textNode(
                        text.substring(next + 1, end), boldAll, true));
                index = end + 1;
            } else {
                int end = text.indexOf("**", next + 2);
                if (end < 0) {
                    flow.getChildren().add(textNode(text.substring(next),
                            boldAll, false));
                    break;
                }
                flow.getChildren().add(textNode(
                        text.substring(next + 2, end), true, false));
                index = end + 2;
            }
        }
        return flow;
    }

    private static Text textNode(String text, boolean bold, boolean code) {
        Text node = new Text(text);
        node.getStyleClass().add("user-manual-text");
        if (bold) {
            node.getStyleClass().add("user-manual-bold");
        }
        if (code) {
            node.getStyleClass().add("user-manual-code");
        }
        return node;
    }

    /** 2つのインデックスのうち、見つかっている小さい方（無ければ他方）。 */
    private static int minPositive(int a, int b) {
        if (a < 0) {
            return b;
        }
        if (b < 0) {
            return a;
        }
        return Math.min(a, b);
    }

    /** 水平線（--- / *** / ___）か。 */
    private static boolean isHorizontalRule(String line) {
        return line.matches("-{3,}|\\*{3,}|_{3,}");
    }

    /** 箇条書きの行か（先頭の空白を許す）。 */
    private static boolean isListItem(String line) {
        return line.matches("\\s*[-*+]\\s+.*");
    }

    /** 段落を終えるブロックの開始行か。 */
    private static boolean startsBlock(String line) {
        return line.startsWith("#") || line.startsWith("```")
                || line.startsWith("|") || isListItem(line)
                || isHorizontalRule(line);
    }

    /**
     * 段落内の改行をつなぐ。日本語同士の境界では空白を入れず、
     * それ以外（英数字と日本語の境界など）では空白を1つ入れる。
     */
    private static void appendWithSmartSpace(StringBuilder paragraph, String next) {
        if (paragraph.length() > 0 && !next.isEmpty()) {
            char previous = paragraph.charAt(paragraph.length() - 1);
            if (!(isCjk(previous) && isCjk(next.charAt(0)))) {
                paragraph.append(' ');
            }
        }
        paragraph.append(next);
    }

    /** 日本語（ひらがな・カタカナ・漢字・全角記号）の文字か。 */
    private static boolean isCjk(char c) {
        return (c >= 0x3000 && c <= 0x30FF)
                || (c >= 0x3400 && c <= 0x9FFF)
                || (c >= 0xFF00 && c <= 0xFFEF);
    }
}
