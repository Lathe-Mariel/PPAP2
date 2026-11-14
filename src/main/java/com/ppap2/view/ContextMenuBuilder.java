package com.ppap2.view;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.ArrowStyle;
import com.ppap2.model.CorrectionType;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;
import com.ppap2.model.PdfSelection;
import com.ppap2.model.ShapeAnnotation;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.service.PageCoordinateMapper;
import com.ppap2.service.WebSearchService;
import com.ppap2.viewmodel.AnnotationViewModel;
import com.ppap2.viewmodel.CorrectionViewModel;
import com.ppap2.viewmodel.ToolPanelViewModel;

import javafx.geometry.Rectangle2D;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextInputDialog;
import javafx.scene.paint.Color;

/**
 * Selectツールで選択した annotation のコンテキストメニュー、および
 * Text Select の選択範囲コンテキストメニュー（仕様10: 5項目）を構築する。
 */
final class ContextMenuBuilder {

    private static final Color[] INK_COLORS = {
            Color.rgb(220, 40, 40), Color.rgb(30, 90, 220), Color.rgb(20, 130, 60),
            Color.rgb(40, 40, 40)};

    private ContextMenuBuilder() {
    }

    static ContextMenu build(PdfAnnotationObject model, AnnotationViewModel vm,
            Runnable openCommentPopup) {
        ContextMenu menu = new ContextMenu();
        switch (model) {
            case CommentAnnotation comment -> buildComment(menu, comment, vm, openCommentPopup);
            case TextMemoAnnotation memo -> buildMemo(menu, memo, vm);
            case HighlightAnnotation highlight -> buildHighlight(menu, highlight, vm);
            case LineAnnotation line -> buildShape(menu, line, vm, true);
            case ShapeAnnotation shape -> buildShape(menu, shape, vm, false);
            case InkAnnotation ink -> buildInk(menu, ink, vm);
            case com.ppap2.model.ImageAnnotation image -> buildImage(menu, image, vm);
            default -> {
            }
        }
        if (menu.getItems().isEmpty()) {
            return null;
        }
        return menu;
    }

    private static void buildComment(ContextMenu menu, CommentAnnotation comment,
            AnnotationViewModel vm, Runnable openCommentPopup) {
        MenuItem open = new MenuItem("コメントを開く");
        open.setOnAction(e -> openCommentPopup.run());
        MenuItem duplicate = duplicateItem(comment, vm);
        MenuItem delete = deleteItem(comment, vm);
        menu.getItems().addAll(open, duplicate, delete);
    }

    private static void buildMemo(ContextMenu menu, TextMemoAnnotation memo, AnnotationViewModel vm) {
        Menu fontMenu = new Menu("フォント");
        MenuItem gothic = new MenuItem("ゴシック");
        gothic.setOnAction(e -> vm.changeMemoFontFamily(memo, TextMemoAnnotation.FONT_GOTHIC));
        MenuItem mincho = new MenuItem("明朝");
        mincho.setOnAction(e -> vm.changeMemoFontFamily(memo, TextMemoAnnotation.FONT_MINCHO));
        fontMenu.getItems().addAll(gothic, mincho);
        Menu sizeMenu = new Menu("フォントサイズ");
        for (float size : new float[]{8, 10, 12, 14, 18, 24}) {
            MenuItem item = new MenuItem(size + "pt");
            item.setOnAction(e -> vm.changeMemoFontSize(memo, size));
            sizeMenu.getItems().add(item);
        }
        Menu colorMenu = colorMenu("色",
                color -> vm.changeColor(memo, color));
        // 改修: 塗りつぶし色・境界線色（カラーなし含む）と不透明度
        Menu fillMenu = colorMenuWithNone("塗りつぶし色",
                color -> vm.changeMemoFillColor(memo, color));
        Menu borderMenu = colorMenuWithNone("境界線色",
                color -> vm.changeMemoBorderColor(memo, color));
        // 改修: 境界線スタイル（境界線なし・実線・破線・一点鎖線・二点鎖線）
        Menu borderStyleMenu = new Menu("境界線スタイル");
        for (TextMemoAnnotation.BorderStyle style : TextMemoAnnotation.BorderStyle.values()) {
            MenuItem item = new MenuItem(style.getLabel());
            item.setOnAction(e -> vm.changeMemoBorderStyle(memo, style));
            borderStyleMenu.getItems().add(item);
        }
        Menu opacityMenu = new Menu("不透明度");
        for (double opacity : new double[]{1.0, 0.8, 0.5, 0.3}) {
            MenuItem item = new MenuItem((int) (opacity * 100) + "%");
            item.setOnAction(e -> vm.changeMemoOpacity(memo, opacity));
            opacityMenu.getItems().add(item);
        }
        MenuItem rotate = new MenuItem("90°回転");
        rotate.setOnAction(e -> vm.rotateMemo(memo));
        MenuItem duplicate = duplicateItem(memo, vm);
        MenuItem delete = deleteItem(memo, vm);
        menu.getItems().addAll(fontMenu, sizeMenu, colorMenu, fillMenu, borderMenu,
                borderStyleMenu, opacityMenu, rotate, duplicate, delete);
    }

    private static void buildHighlight(ContextMenu menu, HighlightAnnotation highlight,
            AnnotationViewModel vm) {
        Menu colorMenu = new Menu("色");
        MenuItem yellow = new MenuItem("黄");
        yellow.setOnAction(e -> vm.changeHighlightColor(highlight, HighlightAnnotation.YELLOW));
        MenuItem green = new MenuItem("緑");
        green.setOnAction(e -> vm.changeHighlightColor(highlight, HighlightAnnotation.GREEN));
        MenuItem blue = new MenuItem("青");
        blue.setOnAction(e -> vm.changeHighlightColor(highlight, HighlightAnnotation.BLUE));
        MenuItem pink = new MenuItem("ピンク");
        pink.setOnAction(e -> vm.changeHighlightColor(highlight, HighlightAnnotation.PINK));
        colorMenu.getItems().addAll(yellow, green, blue, pink);
        MenuItem duplicate = duplicateItem(highlight, vm);
        MenuItem delete = deleteItem(highlight, vm);
        menu.getItems().addAll(colorMenu, duplicate, delete);
    }

    private static void buildShape(ContextMenu menu, PdfAnnotationObject shape,
            AnnotationViewModel vm, boolean withRotate) {
        Menu colorMenu = colorMenu("色", color -> vm.changeColor(shape, color));
        Menu widthMenu = widthMenu(vm, shape);
        MenuItem duplicate = duplicateItem(shape, vm);
        if (withRotate && shape instanceof LineAnnotation line) {
            MenuItem rotate = new MenuItem("15°回転");
            rotate.setOnAction(e -> vm.rotateLine(line));
            // 改修: 片矢印化（終点に矢じり ▲ を付ける）・両矢印化
            MenuItem addArrow = new MenuItem("片矢印");
            addArrow.setOnAction(e -> vm.changeArrowStyle(line, ArrowStyle.END_ARROW));
            MenuItem bothArrow = new MenuItem("両矢印");
            bothArrow.setOnAction(e -> vm.changeArrowStyle(line, ArrowStyle.BOTH_ARROW));
            menu.getItems().addAll(colorMenu, widthMenu, rotate, addArrow, bothArrow,
                    duplicate, deleteItem(shape, vm));
        } else {
            menu.getItems().addAll(colorMenu, widthMenu, duplicate, deleteItem(shape, vm));
        }
    }

    private static void buildInk(ContextMenu menu, InkAnnotation ink, AnnotationViewModel vm) {
        Menu colorMenu = colorMenu("色", color -> vm.changeColor(ink, color));
        Menu widthMenu = widthMenu(vm, ink);
        Menu opacityMenu = new Menu("不透明度");
        for (double opacity : new double[]{1.0, 0.8, 0.5, 0.3}) {
            MenuItem item = new MenuItem((int) (opacity * 100) + "%");
            item.setOnAction(e -> vm.changeInkOpacity(ink, opacity));
            opacityMenu.getItems().add(item);
        }
        menu.getItems().addAll(colorMenu, widthMenu, opacityMenu,
                duplicateItem(ink, vm), deleteItem(ink, vm));
    }

    /** 画像注釈のメニュー（仕様22: 移動/回転/拡大縮小/削除。移動はドラッグで行う）。 */
    private static void buildImage(ContextMenu menu, com.ppap2.model.ImageAnnotation image,
            AnnotationViewModel vm) {
        MenuItem scaleUp = new MenuItem("拡大");
        scaleUp.setOnAction(e -> vm.scaleImage(image, 1.25));
        MenuItem scaleDown = new MenuItem("縮小");
        scaleDown.setOnAction(e -> vm.scaleImage(image, 0.8));
        MenuItem rotate = new MenuItem("90°回転");
        rotate.setOnAction(e -> vm.rotateImage(image));
        menu.getItems().addAll(scaleUp, scaleDown, rotate,
                duplicateItem(image, vm), deleteItem(image, vm));
    }

    private static Menu colorMenu(String label, java.util.function.Consumer<Color> action) {
        Menu menu = new Menu(label);
        String[] names = {"赤", "青", "緑", "黒"};
        for (int i = 0; i < names.length; i++) {
            Color color = INK_COLORS[i];
            MenuItem item = new MenuItem(names[i]);
            item.setOnAction(e -> action.accept(color));
            menu.getItems().add(item);
        }
        return menu;
    }

    /** 「カラーなし」を持つ色メニュー（塗りつぶし色・境界線色用・改修）。
     *  null を渡すとカラーなし（塗りつぶし/境界線を描かない）。 */
    private static Menu colorMenuWithNone(String label,
            java.util.function.Consumer<Color> action) {
        Menu menu = new Menu(label);
        MenuItem none = new MenuItem("カラーなし");
        none.setOnAction(e -> action.accept(null));
        menu.getItems().add(none);
        MenuItem white = new MenuItem("白");
        white.setOnAction(e -> action.accept(Color.WHITE));
        menu.getItems().add(white);
        String[] names = {"赤", "青", "緑", "黒"};
        for (int i = 0; i < names.length; i++) {
            Color color = INK_COLORS[i];
            MenuItem item = new MenuItem(names[i]);
            item.setOnAction(e -> action.accept(color));
            menu.getItems().add(item);
        }
        return menu;
    }

    private static Menu widthMenu(AnnotationViewModel vm, PdfAnnotationObject target) {
        Menu menu = new Menu("線幅");
        for (float width : new float[]{1, 2, 3, 5}) {
            MenuItem item = new MenuItem(width + "pt");
            item.setOnAction(e -> vm.changeStrokeWidth(target, width));
            menu.getItems().add(item);
        }
        return menu;
    }

    private static MenuItem deleteItem(PdfAnnotationObject target, AnnotationViewModel vm) {
        MenuItem delete = new MenuItem("削除");
        delete.setOnAction(e -> vm.delete(List.of(target)));
        return delete;
    }

    /** 複製メニュー項目（改修: 元より少し右下へ配置。1回 = 1 Undo）。 */
    private static MenuItem duplicateItem(PdfAnnotationObject target, AnnotationViewModel vm) {
        MenuItem duplicate = new MenuItem("複製");
        duplicate.setOnAction(e -> vm.duplicate(target));
        return duplicate;
    }

    // ------------------------------------------------- text selection (仕様10)

    /**
     * Text Select の選択範囲のコンテキストメニュー（5項目）。
     *
     * @param addLinterWord      リンタワード追加の処理
     * @param afterCorrection 校正指示作成後の処理（ツール切替・グループ選択）
     * @param ownerNode      ダイアログ表示時のオーナーを求めるノード
     *                      （アプリケーションのフレーム内に表示する・改修）
     */
    static ContextMenu buildSelection(PdfSelection selection, PdfPage page,
            AnnotationViewModel annotations, CorrectionViewModel corrections,
            ToolPanelViewModel tools,
            Consumer<String> addLinterWord,
            Consumer<List<PdfAnnotationObject>> afterCorrection, javafx.scene.Node ownerNode) {
        ContextMenu menu = new ContextMenu();

        // 1. リンタワード追加（仕様16）
        MenuItem linter = new MenuItem("リンタワード追加");
        linter.setOnAction(e -> addLinterWord.accept(
                selection.getText().replace("\n", " ").strip()));

        // 2. 校正指示（9種、仕様17）
        Menu correctionMenu = new Menu("校正指示");
        // 改修: ダイアログはアプリケーションのフレーム内に表示する（オーナーはメニュー
        // 表示時点のウィンドウ。メニュー項目のハンドラ実行時には消えている可能性がある）
        javafx.stage.Window dialogOwner = ownerNode != null && ownerNode.getScene() != null
                ? ownerNode.getScene().getWindow() : null;
        for (CorrectionType type : CorrectionType.values()) {
            MenuItem item = new MenuItem(type.getLabel());
            item.setOnAction(e -> {
                String note = null;
                if (type == CorrectionType.INSERT || type == CorrectionType.REPLACE) {
                    TextInputDialog dialog = new TextInputDialog();
                    if (dialogOwner != null) {
                        dialog.initOwner(dialogOwner);
                    }
                    dialog.setTitle("校正指示");
                    dialog.setHeaderText(type.getLabel());
                    dialog.setContentText(type == CorrectionType.INSERT
                            ? "挿入する文字列（未入力なら記号のみ）:" : "修正後の文字列:");
                    String input = dialog.showAndWait().map(String::strip).orElse(null);
                    if (input == null || (input.isEmpty() && type == CorrectionType.REPLACE)) {
                        return; // キャンセル、または修正で文字列未入力 → 中止
                    }
                    note = input.isEmpty() ? null : input;
                }
                createCorrection(corrections, page, selection, type, note, afterCorrection);
            });
            correctionMenu.getItems().add(item);
        }

        // 3. ウェブ検索（仕様15）
        MenuItem webSearch = new MenuItem("ウェブ検索");
        webSearch.setOnAction(e -> WebSearchService.search(selection.getText()));

        // 4. トルツメ（仕様19: Text Select → トルツメ）
        MenuItem toritsume = new MenuItem("トルツメ");
        toritsume.setOnAction(e -> createCorrection(corrections, page, selection,
                CorrectionType.TORITSUME, null, afterCorrection));

        // 5. ハイライト（選択行を QuadPoints 化）
        MenuItem highlight = new MenuItem("ハイライト");
        highlight.setOnAction(e -> {
            List<Rectangle2D> quads = new ArrayList<>();
            for (Rectangle2D lineRect : selection.getLineRects()) {
                quads.add(PageCoordinateMapper.rectToUser(lineRect, page));
            }
            annotations.addHighlight(page,
                    new HighlightAnnotation(quads, tools.getHighlightColor()));
        });

        menu.getItems().addAll(linter, correctionMenu, webSearch, toritsume, highlight);
        return menu;
    }

    private static void createCorrection(CorrectionViewModel corrections, PdfPage page,
            PdfSelection selection, CorrectionType type, String note,
            Consumer<List<PdfAnnotationObject>> afterCorrection) {
        List<PdfAnnotationObject> members = corrections.create(page, selection, type, note);
        if (!members.isEmpty() && afterCorrection != null) {
            afterCorrection.accept(members);
        }
    }
}
