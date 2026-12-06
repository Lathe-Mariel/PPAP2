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

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentIcon;
import com.ppap2.model.CommentStatus;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.ImageAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;
import com.ppap2.model.ShapeAnnotation;
import com.ppap2.model.StrikeoutAnnotation;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.viewmodel.AnnotationViewModel;
import com.ppap2.viewmodel.MainViewModel;

import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.StringConverter;

/**
 * annotation のプロパティ表示ダイアログ（改修）。
 *
 * <p>設定「コンテキストメニューにプロパティを表示する」が ON のとき、
 * すべてのオブジェクトのコンテキストメニュー「プロパティ...」から開く。
 * 表示は読み取り専用で、種別・ページ・作成者・位置・サイズ・色などの共通項目と、
 * オブジェクト種別ごとの項目（本文・行数・線幅・不透明度など）を表示する。</p>
 */
final class PropertiesDialog {

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");

    private PropertiesDialog() {
    }

    /** 1つの annotation のプロパティを表示する。 */
    static void show(PdfAnnotationObject model, AnnotationViewModel vm) {
        if (model == null) {
            return;
        }
        PdfPage page = vm == null ? null : vm.pageOf(model);
        showDialog("プロパティ", gridOf(rows(model, page), model, vm), 460);
    }

    /** 複数選択した annotation のプロパティをまとめて表示する。 */
    static void showAll(List<PdfAnnotationObject> models, AnnotationViewModel vm) {
        if (models == null || models.isEmpty()) {
            return;
        }
        if (models.size() == 1) {
            show(models.get(0), vm);
            return;
        }
        VBox box = new VBox(12);
        box.setPadding(new Insets(4));
        for (int i = 0; i < models.size(); i++) {
            if (i > 0) {
                box.getChildren().add(new Separator());
            }
            PdfAnnotationObject model = models.get(i);
            PdfPage page = vm == null ? null : vm.pageOf(model);
            box.getChildren().add(gridOf(rows(model, page)));
        }
        ScrollPane scroll = new ScrollPane(box);
        scroll.setFitToWidth(true);
        showDialog(models.size() + "個のオブジェクトのプロパティ", scroll, 500);
    }

    private static void showDialog(String title, Node content, double width) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(title);
        dialog.setHeaderText(null);
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.getDialogPane().setPrefWidth(width);
        // ContextMenu の PopupWindow ではなく、メインウィンドウ（Stage）を所有者にする
        Window owner = Window.getWindows().stream()
                .filter(window -> window instanceof Stage)
                .filter(Window::isFocused)
                .findFirst()
                .orElse(null);
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.showAndWait();
    }

    private static GridPane gridOf(List<String[]> rows) {
        return gridOf(rows, null, null);
    }

    /**
     * プロパティ行をグリッドへ並べる（改修）。
     *
     * <p>単一コメントの「アイコン」行だけは、Acrobat のプロパティと同じく
     * コンボボックスで種別を選択できるようにする。それ以外は読み取り専用。</p>
     */
    private static GridPane gridOf(List<String[]> rows, PdfAnnotationObject model,
            AnnotationViewModel vm) {
        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(6);
        grid.setPadding(new Insets(4));
        int row = 0;
        for (String[] values : rows) {
            Label key = new Label(values[0]);
            key.getStyleClass().add("property-label");
            grid.addRow(row++, key, valueNode(values, model, vm));
        }
        return grid;
    }

    /** プロパティ値ノード。コメントの「アイコン」だけは選択可能なコンボボックス。 */
    private static Node valueNode(String[] values, PdfAnnotationObject model,
            AnnotationViewModel vm) {
        if (vm != null && model instanceof CommentAnnotation comment
                && "アイコン".equals(values[0])) {
            return iconCombo(comment, vm);
        }
        Label value = new Label(values[1]);
        value.setWrapText(true);
        value.setMaxWidth(340);
        value.getStyleClass().add("property-value");
        return value;
    }

    /** コメントのアイコン種別を選択するコンボボックス（Acrobat 互換・改修）。 */
    private static ComboBox<CommentIcon> iconCombo(CommentAnnotation comment,
            AnnotationViewModel vm) {
        ComboBox<CommentIcon> combo = new ComboBox<>();
        combo.getStyleClass().add("property-value");
        combo.getItems().setAll(CommentIcon.values());
        combo.setValue(comment.getIcon());
        combo.setMaxWidth(Double.MAX_VALUE);
        combo.setConverter(new StringConverter<>() {
            @Override
            public String toString(CommentIcon icon) {
                return icon == null ? "" : icon.getGlyph() + " " + icon.getLabel();
            }

            @Override
            public CommentIcon fromString(String text) {
                return comment.getIcon();
            }
        });
        combo.valueProperty().addListener((observable, oldValue, newValue) -> {
            if (newValue != null) {
                vm.changeCommentIcon(comment, newValue);
            }
        });
        return combo;
    }

    /**
     * プロパティ表示行（ラベル, 値）を作る。UI に依存しないためテスト可能。
     */
    static List<String[]> rows(PdfAnnotationObject model, PdfPage page) {
        List<String[]> rows = new ArrayList<>();
        rows.add(row("種類", MainViewModel.entryTypeLabel(model)));
        rows.add(row("PDF種別", model.getSubtype()));
        if (page != null && page.getPageIndex() >= 0) {
            rows.add(row("ページ", (page.getPageIndex() + 1) + "ページ"));
        }
        String author = model.getAuthor();
        if (author == null || author.isBlank()) {
            author = MainViewModel.entryAuthor(model);
        }
        if (author != null && !author.isBlank()) {
            rows.add(row("作成者", author));
        }
        Rectangle2D bounds = model.getBounds();
        rows.add(row("位置", String.format(Locale.ROOT, "x=%.1f, y=%.1f pt",
                bounds.getMinX(), bounds.getMinY())));
        rows.add(row("サイズ", String.format(Locale.ROOT, "%.1f × %.1f pt",
                bounds.getWidth(), bounds.getHeight())));
        if (model.getColor() != null) {
            rows.add(row("色", colorText(model.getColor())));
        }
        String note = MainViewModel.entryPopupNote(model);
        if (note != null && !note.isBlank()) {
            rows.add(row("ポップアップノート", note));
        }

        switch (model) {
            case CommentAnnotation comment -> {
                rows.add(row("アイコン", comment.getIcon().getLabel()));
                rows.add(row("本文", orDash(comment.getText())));
                rows.add(row("状態", comment.getStatus() == CommentStatus.RESOLVED
                        ? "解決済み" : "未解決"));
                if (comment.getCreatedAt() != null) {
                    rows.add(row("作成日時", DATE_TIME.format(comment.getCreatedAt())));
                }
            }
            case TextMemoAnnotation memo -> {
                rows.add(row("本文", orDash(memo.getText())));
                rows.add(row("フォント", TextMemoAnnotation.FONT_MINCHO.equals(
                        memo.getFontFamily()) ? "明朝" : "ゴシック"));
                rows.add(row("フォントサイズ", number(memo.getFontSize()) + "pt"));
                rows.add(row("行間", number(memo.getLineSpacing()) + "倍"));
                rows.add(row("回転", memo.getRotation() + "°"));
                rows.add(row("不透明度", percent(memo.getOpacity())));
                if (memo.getFillColor() != null) {
                    rows.add(row("塗りつぶし色", colorText(memo.getFillColor())));
                }
                if (memo.getBorderColor() != null) {
                    rows.add(row("境界線色", colorText(memo.getBorderColor())));
                }
                if (memo.getBorderStyle() != TextMemoAnnotation.BorderStyle.NONE) {
                    rows.add(row("境界線スタイル", memo.getBorderStyle().getLabel()));
                }
            }
            case HighlightAnnotation highlight -> {
                rows.add(row("行数", highlight.getQuads().size() + "行"));
                rows.add(row("不透明度", percent(highlight.getColor().getOpacity())));
            }
            case StrikeoutAnnotation strikeout -> {
                rows.add(row("行数", strikeout.getQuads().size() + "行"));
                rows.add(row("線幅", number(strikeout.getStrokeWidth()) + "pt"));
                rows.add(row("不透明度", percent(strikeout.getOpacity())));
            }
            case InkAnnotation ink -> {
                rows.add(row("ストローク数", ink.getStrokes().size() + "ストローク"));
                rows.add(row("線幅", number(ink.getStrokeWidth()) + "pt"));
                rows.add(row("不透明度", percent(ink.getOpacity())));
            }
            case LineAnnotation line -> {
                rows.add(row("始点", pointText(line.getStart())));
                rows.add(row("終点", pointText(line.getEnd())));
                rows.add(row("始点の線端", line.getStartEnding().getLabel()));
                rows.add(row("終点の線端", line.getEndEnding().getLabel()));
                rows.add(row("線幅", number(line.getStrokeWidth()) + "pt"));
                rows.add(row("不透明度", percent(line.getOpacity())));
            }
            case CircleAnnotation circle -> {
                rows.add(row("線幅", number(circle.getStrokeWidth()) + "pt"));
                rows.add(row("不透明度", percent(circle.getOpacity())));
                // 改修: 円の塗りつぶし色（カラーなしのときは表示しない）
                if (circle.getFillColor() != null) {
                    rows.add(row("塗りつぶし色", colorText(circle.getFillColor())));
                }
            }
            case ShapeAnnotation shape -> {
                rows.add(row("線幅", number(shape.getStrokeWidth()) + "pt"));
                rows.add(row("不透明度", percent(shape.getOpacity())));
            }
            case ImageAnnotation image -> {
                rows.add(row("形式", image.getFormat() == null
                        ? "—" : image.getFormat().toUpperCase(Locale.ROOT)));
                rows.add(row("回転", Math.round(image.getRotation()) + "°"));
                if (image.getImage() != null) {
                    rows.add(row("画像サイズ",
                            (int) image.getImage().getWidth() + " × "
                                    + (int) image.getImage().getHeight() + " px"));
                }
            }
            default -> {
                // 対応型以外は共通項目のみ
            }
        }
        return rows;
    }

    private static String[] row(String label, String value) {
        return new String[]{label, value == null || value.isBlank() ? "—" : value};
    }

    private static String orDash(String text) {
        return text == null || text.isBlank() ? "—" : text;
    }

    private static String pointText(Point2D point) {
        return String.format(Locale.ROOT, "x=%.1f, y=%.1f pt",
                point.getX(), point.getY());
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static String percent(double value) {
        return Math.round(value * 100) + "%";
    }

    /** 色を #RRGGBB（半透明なら不透明度付き）で表す。 */
    private static String colorText(Color color) {
        String hex = String.format("#%02X%02X%02X",
                channel(color.getRed()), channel(color.getGreen()), channel(color.getBlue()));
        double opacity = color.getOpacity();
        return opacity < 0.999
                ? hex + "（不透明度 " + percent(opacity) + "）" : hex;
    }

    private static int channel(double value) {
        return (int) Math.round(Math.max(0, Math.min(1, value)) * 255);
    }
}
