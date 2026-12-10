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
import java.util.List;
import java.util.function.Consumer;

import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.LineEnding;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.ImageAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;
import com.ppap2.model.PdfSelection;
import com.ppap2.model.ShapeAnnotation;
import com.ppap2.model.StrikeoutAnnotation;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.service.PageCoordinateMapper;
import com.ppap2.service.TextNormalizer;
import com.ppap2.service.WebSearchService;
import com.ppap2.viewmodel.AnnotationViewModel;
import com.ppap2.viewmodel.ToolPanelViewModel;

import javafx.geometry.Rectangle2D;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.paint.Color;

/**
 * Selectツールで選択した annotation のコンテキストメニュー、投げ縄の複数選択
 * コンテキストメニュー、Text Select の選択範囲コンテキストメニュー（仕様10: 4項目）
 * を構築する。
 */
final class ContextMenuBuilder {

    /** 色メニューの基本色（塗りつぶし色・境界線色用）。 */
    private static final Color[] INK_COLORS = {
            Color.web("#FF0000"), Color.rgb(30, 90, 220), Color.rgb(20, 130, 60),
            Color.rgb(40, 40, 40)};

    /** 「色」メニューのラベル（改修: 黄を追加）。 */
    private static final String[] COLOR_LABELS = {"赤", "青", "緑", "黄", "黒"};

    /** 「色」メニューの色（改修: 黄を追加）。 */
    private static final Color[] COLOR_VALUES = {
            INK_COLORS[0], INK_COLORS[1], INK_COLORS[2],
            Color.web("#FFFF00"), INK_COLORS[3]};

    private ContextMenuBuilder() {
    }

    static ContextMenu build(PdfAnnotationObject model, AnnotationViewModel vm,
            Runnable openCommentPopup, boolean showProperties) {
        ContextMenu menu = new ContextMenu();
        switch (model) {
            case CommentAnnotation comment -> buildComment(menu, comment, vm, openCommentPopup);
            case TextMemoAnnotation memo -> buildMemo(menu, memo, vm);
            case HighlightAnnotation highlight -> buildHighlight(menu, highlight, vm);
            case StrikeoutAnnotation strikeout -> buildStrikeout(menu, strikeout, vm);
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
        // 改修: グループ化されたオブジェクト単体のメニューにも解除を表示する
        // （複数選択メニュー側にも表示される）
        if (model.getGroupId().isPresent()) {
            MenuItem ungroup = new MenuItem("グループ化を解除");
            ungroup.setOnAction(e -> vm.ungroupSelection(List.of(model)));
            menu.getItems().add(ungroup);
        }
        // 改修: 設定で有効なときは、全オブジェクトのメニュー末尾に「プロパティ」を追加する
        if (showProperties) {
            menu.getItems().addAll(new javafx.scene.control.SeparatorMenuItem(),
                    propertiesItem(model, vm));
        }
        return menu;
    }

    /** 「プロパティ」メニュー項目（設定で表示を切り替える・改修）。 */
    private static MenuItem propertiesItem(PdfAnnotationObject model,
            AnnotationViewModel vm) {
        MenuItem item = new MenuItem("プロパティ...");
        item.setOnAction(e -> PropertiesDialog.show(model, vm));
        return item;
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
        // 改修: ハイライトは「複製」を表示しない
        MenuItem delete = deleteItem(highlight, vm);
        menu.getItems().addAll(colorMenu, popupNoteItem(highlight, vm), delete);
    }

    /**
     * 取消し線（Subtype=StrikeOut）のメニュー（改修）。テキストマークアップのため
     * 移動・複製は持たず、色変更・ポップアップノート・削除のみを提供する。
     */
    private static void buildStrikeout(ContextMenu menu, StrikeoutAnnotation strikeout,
            AnnotationViewModel vm) {
        Menu colorMenu = colorMenu("色", color -> vm.changeColor(strikeout, color));
        MenuItem delete = deleteItem(strikeout, vm);
        menu.getItems().addAll(colorMenu, popupNoteItem(strikeout, vm), delete);
    }

    private static void buildShape(ContextMenu menu, PdfAnnotationObject shape,
            AnnotationViewModel vm, boolean withRotate) {
        Menu colorMenu = colorMenu("色", color -> vm.changeColor(shape, color));
        Menu widthMenu = widthMenu(vm, shape);
        MenuItem duplicate = duplicateItem(shape, vm);
        // 改修: 円の塗りつぶし色（カラーなし＝塗りつぶさない）
        Menu fillMenu = shape instanceof CircleAnnotation circle
                ? colorMenuWithNone("塗りつぶし色",
                        color -> vm.changeCircleFillColor(circle, color))
                : null;
        if (withRotate && shape instanceof LineAnnotation line) {
            MenuItem rotate = new MenuItem("15°回転");
            rotate.setOnAction(e -> vm.rotateLine(line));
            // 改修: 矢なし・片矢印化（終点に矢じり ▲ を付ける）・両矢印化
            MenuItem noArrow = new MenuItem("矢なし");
            noArrow.setOnAction(e -> vm.changeLineEndings(
                    line, LineEnding.NONE, LineEnding.NONE));
            MenuItem addArrow = new MenuItem("片矢印");
            addArrow.setOnAction(e -> vm.changeLineEndings(
                    line, LineEnding.NONE, LineEnding.CLOSED_ARROW));
            MenuItem bothArrow = new MenuItem("両矢印");
            bothArrow.setOnAction(e -> vm.changeLineEndings(
                    line, LineEnding.CLOSED_ARROW, LineEnding.CLOSED_ARROW));
            menu.getItems().addAll(colorMenu, widthMenu, rotate, noArrow, addArrow,
                    bothArrow, popupNoteItem(shape, vm), duplicate, deleteItem(shape, vm));
        } else {
            menu.getItems().add(colorMenu);
            if (fillMenu != null) {
                menu.getItems().add(fillMenu);
            }
            menu.getItems().addAll(widthMenu, popupNoteItem(shape, vm),
                    duplicate, deleteItem(shape, vm));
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
        // 改修: 重なり順の変更
        MenuItem toFront = new MenuItem("前面へ移動");
        toFront.setOnAction(e -> vm.bringToFront(image));
        MenuItem toBack = new MenuItem("後面へ移動");
        toBack.setOnAction(e -> vm.sendToBack(image));
        menu.getItems().addAll(scaleUp, scaleDown, rotate, toFront, toBack,
                duplicateItem(image, vm), deleteItem(image, vm));
    }

    // ------------------------------------------------- multi selection（投げ縄）

    /**
     * 複数選択（投げ縄）のコンテキストメニュー。
     *
     * <p>選択された全オブジェクトが共通して持つ操作だけを表示し、
     * 各操作は選択全体へ適用する（1操作 = 1 Undo）。</p>
     */
    static ContextMenu buildForSelection(List<PdfAnnotationObject> targets,
            AnnotationViewModel vm, Runnable openCommentPopup, boolean showProperties) {
        if (targets == null || targets.isEmpty()) {
            return null;
        }
        if (targets.size() == 1) {
            return build(targets.get(0), vm, openCommentPopup, showProperties);
        }
        ContextMenu menu = new ContextMenu();

        // テキストメモ共通: フォント・フォントサイズ
        if (all(targets, TextMemoAnnotation.class)) {
            Menu fontMenu = new Menu("フォント");
            MenuItem gothic = new MenuItem("ゴシック");
            gothic.setOnAction(e ->
                    vm.changeMemoFontFamilyAll(targets, TextMemoAnnotation.FONT_GOTHIC));
            MenuItem mincho = new MenuItem("明朝");
            mincho.setOnAction(e ->
                    vm.changeMemoFontFamilyAll(targets, TextMemoAnnotation.FONT_MINCHO));
            fontMenu.getItems().addAll(gothic, mincho);
            Menu sizeMenu = new Menu("フォントサイズ");
            for (float size : new float[]{8, 10, 12, 14, 18, 24}) {
                MenuItem item = new MenuItem(size + "pt");
                item.setOnAction(e -> vm.changeMemoFontSizeAll(targets, size));
                sizeMenu.getItems().add(item);
            }
            menu.getItems().addAll(fontMenu, sizeMenu);
        }

        // 色（テキストメモ・ハイライト・図形・手書きで共通）
        if (all(targets, ContextMenuBuilder::supportsColor)) {
            menu.getItems().add(colorMenuForSelection(targets, vm));
        }

        // 円共通: 塗りつぶし色（改修）
        if (all(targets, CircleAnnotation.class)) {
            menu.getItems().add(colorMenuWithNone("塗りつぶし色",
                    color -> vm.changeCircleFillColorAll(targets, color)));
        }

        // テキストメモ共通: 塗りつぶし・境界線
        if (all(targets, TextMemoAnnotation.class)) {
            menu.getItems().add(colorMenuWithNone("塗りつぶし色",
                    color -> vm.changeMemoFillColorAll(targets, color)));
            menu.getItems().add(colorMenuWithNone("境界線色",
                    color -> vm.changeMemoBorderColorAll(targets, color)));
            Menu borderStyleMenu = new Menu("境界線スタイル");
            for (TextMemoAnnotation.BorderStyle style
                    : TextMemoAnnotation.BorderStyle.values()) {
                MenuItem item = new MenuItem(style.getLabel());
                item.setOnAction(e -> vm.changeMemoBorderStyleAll(targets, style));
                borderStyleMenu.getItems().add(item);
            }
            menu.getItems().add(borderStyleMenu);
        }

        // 線幅（図形・手書き）
        if (all(targets, a -> a instanceof ShapeAnnotation || a instanceof InkAnnotation)) {
            Menu widthMenu = new Menu("線幅");
            for (float width : new float[]{1, 2, 3, 5}) {
                MenuItem item = new MenuItem(width + "pt");
                item.setOnAction(e -> vm.changeStrokeWidthAll(targets, width));
                widthMenu.getItems().add(item);
            }
            menu.getItems().add(widthMenu);
        }

        // 不透明度（テキストメモ・手書き）
        if (all(targets, a -> a instanceof TextMemoAnnotation || a instanceof InkAnnotation)) {
            Menu opacityMenu = new Menu("不透明度");
            for (double opacity : new double[]{1.0, 0.8, 0.5, 0.3}) {
                MenuItem item = new MenuItem((int) (opacity * 100) + "%");
                item.setOnAction(e -> vm.changeOpacityAll(targets, opacity));
                opacityMenu.getItems().add(item);
            }
            menu.getItems().add(opacityMenu);
        }

        // 画像共通: 拡大・縮小
        if (all(targets, ImageAnnotation.class)) {
            MenuItem scaleUp = new MenuItem("拡大");
            scaleUp.setOnAction(e -> vm.scaleImageAll(targets, 1.25));
            MenuItem scaleDown = new MenuItem("縮小");
            scaleDown.setOnAction(e -> vm.scaleImageAll(targets, 0.8));
            menu.getItems().addAll(scaleUp, scaleDown);
        }

        // 直線共通: 回転・矢印
        if (all(targets, LineAnnotation.class)) {
            MenuItem rotate = new MenuItem("15°回転");
            rotate.setOnAction(e -> vm.rotateLinesAll(targets, 15));
            MenuItem noArrow = new MenuItem("矢なし");
            noArrow.setOnAction(e -> vm.changeLineEndingsAll(
                    targets, LineEnding.NONE, LineEnding.NONE));
            MenuItem addArrow = new MenuItem("片矢印");
            addArrow.setOnAction(e -> vm.changeLineEndingsAll(
                    targets, LineEnding.NONE, LineEnding.CLOSED_ARROW));
            MenuItem bothArrow = new MenuItem("両矢印");
            bothArrow.setOnAction(e -> vm.changeLineEndingsAll(
                    targets, LineEnding.CLOSED_ARROW, LineEnding.CLOSED_ARROW));
            menu.getItems().addAll(rotate, noArrow, addArrow, bothArrow);
        }

        // 90度回転（テキストメモ・画像）
        if (all(targets, a -> a instanceof TextMemoAnnotation || a instanceof ImageAnnotation)) {
            MenuItem rotate = new MenuItem("90°回転");
            rotate.setOnAction(e -> vm.rotate90All(targets));
            menu.getItems().add(rotate);
        }

        // 改修: グループ化・グループ化を解除（複数選択時）
        if (canGroup(targets)) {
            MenuItem group = new MenuItem("グループ化");
            group.setOnAction(e -> vm.groupSelection(targets));
            menu.getItems().add(group);
        }
        if (canUngroup(targets)) {
            MenuItem ungroup = new MenuItem("グループ化を解除");
            ungroup.setOnAction(e -> vm.ungroupSelection(targets));
            menu.getItems().add(ungroup);
        }

        // 削除は全type共通
        MenuItem delete = new MenuItem("削除");
        delete.setOnAction(e -> vm.delete(targets));
        // 改修: ハイライト・取消し線は「複製」を持たないため、
        // 選択に含まれる場合は表示しない
        boolean hasDuplicateDisabled = false;
        for (PdfAnnotationObject target : targets) {
            if (target instanceof HighlightAnnotation
                    || target instanceof StrikeoutAnnotation) {
                hasDuplicateDisabled = true;
                break;
            }
        }
        if (!hasDuplicateDisabled) {
            MenuItem duplicate = new MenuItem("複製");
            duplicate.setOnAction(e -> vm.duplicateAll(targets));
            menu.getItems().add(duplicate);
        }
        menu.getItems().add(delete);

        // 改修: 設定で有効なときは複数選択にも「プロパティ」を追加する
        if (showProperties) {
            MenuItem properties = new MenuItem("プロパティ...");
            properties.setOnAction(e -> PropertiesDialog.showAll(targets, vm));
            menu.getItems().addAll(new javafx.scene.control.SeparatorMenuItem(),
                    properties);
        }
        return menu;
    }

    /** 選択全体をグループ化できるか（2件以上かつ全員が同じグループではない・改修）。 */
    static boolean canGroup(List<? extends PdfAnnotationObject> targets) {
        if (targets == null || targets.size() < 2) {
            return false;
        }
        java.util.Optional<java.util.UUID> first = targets.get(0).getGroupId();
        if (first.isEmpty()) {
            return true;
        }
        for (PdfAnnotationObject target : targets) {
            if (!target.getGroupId().equals(first)) {
                return true;
            }
        }
        return false;
    }

    /** 選択にグループ化されたオブジェクトが含まれるか（グループ化を解除できる・改修）。 */
    static boolean canUngroup(List<? extends PdfAnnotationObject> targets) {
        if (targets == null) {
            return false;
        }
        for (PdfAnnotationObject target : targets) {
            if (target.getGroupId().isPresent()) {
                return true;
            }
        }
        return false;
    }

    /** 全対象が指定型か。 */
    private static boolean all(List<PdfAnnotationObject> targets, Class<?> type) {
        for (PdfAnnotationObject target : targets) {
            if (!type.isInstance(target)) {
                return false;
            }
        }
        return true;
    }

    /** 全対象が条件を満たすか。 */
    private static boolean all(List<PdfAnnotationObject> targets,
            java.util.function.Predicate<PdfAnnotationObject> test) {
        for (PdfAnnotationObject target : targets) {
            if (!test.test(target)) {
                return false;
            }
        }
        return true;
    }

    /** 色変更メニューを持てる型（テキストメモ・ハイライト・取消し線・図形・手書き）。 */
    private static boolean supportsColor(PdfAnnotationObject a) {
        return a instanceof TextMemoAnnotation || a instanceof HighlightAnnotation
                || a instanceof StrikeoutAnnotation
                || a instanceof ShapeAnnotation || a instanceof InkAnnotation;
    }

    /** 複数選択用の色サブメニュー（全ハイライトならハイライト色、それ以外は共通色）。 */
    private static Menu colorMenuForSelection(List<PdfAnnotationObject> targets,
            AnnotationViewModel vm) {
        Menu menu = new Menu("色");
        if (all(targets, HighlightAnnotation.class)) {
            addColorItem(menu, "黄", HighlightAnnotation.YELLOW, targets, vm);
            addColorItem(menu, "緑", HighlightAnnotation.GREEN, targets, vm);
            addColorItem(menu, "青", HighlightAnnotation.BLUE, targets, vm);
            addColorItem(menu, "ピンク", HighlightAnnotation.PINK, targets, vm);
        } else {
            for (int i = 0; i < COLOR_LABELS.length; i++) {
                addColorItem(menu, COLOR_LABELS[i], COLOR_VALUES[i], targets, vm);
            }
        }
        return menu;
    }

    private static void addColorItem(Menu menu, String label, Color color,
            List<PdfAnnotationObject> targets, AnnotationViewModel vm) {
        MenuItem item = new MenuItem(label);
        item.setOnAction(e -> vm.changeColorAll(targets, color));
        menu.getItems().add(item);
    }

    private static Menu colorMenu(String label, java.util.function.Consumer<Color> action) {
        Menu menu = new Menu(label);
        for (int i = 0; i < COLOR_LABELS.length; i++) {
            Color color = COLOR_VALUES[i];
            MenuItem item = new MenuItem(COLOR_LABELS[i]);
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

    /** ポップアップノート編集メニュー（ハイライト・図形・改修）。 */
    private static MenuItem popupNoteItem(PdfAnnotationObject target,
            AnnotationViewModel vm) {
        MenuItem item = new MenuItem("ポップアップノート");
        item.setOnAction(e -> PopupNoteDialog.show(target.getPopupNote(),
                note -> vm.changePopupNote(target, note)));
        return item;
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
     * Text Select の選択範囲のコンテキストメニュー（4項目）。
     *
     * @param addLinterWord   リンタワード追加の処理
     * @param afterToritsume トルツメ作成後の処理（ツール切替・グループ選択）
     */
    static ContextMenu buildSelection(PdfSelection selection, PdfPage page,
            AnnotationViewModel annotations, ToolPanelViewModel tools,
            Consumer<String> addLinterWord,
            Consumer<List<PdfAnnotationObject>> afterToritsume) {
        ContextMenu menu = new ContextMenu();
        // 選択文字列に改行が含まれる場合は、各機能へ渡すときに改行を取り除く（改修）
        String selectedText = actionText(selection);

        // 0. コピー（OSクリップボードへ・改修）
        MenuItem copy = new MenuItem("コピー");
        copy.setOnAction(e -> {
            ClipboardContent content = new ClipboardContent();
            content.putString(selectedText);
            Clipboard.getSystemClipboard().setContent(content);
        });

        // 1. リンタワード追加（仕様16）
        MenuItem linter = new MenuItem("リンタワード追加");
        linter.setOnAction(e -> addLinterWord.accept(selectedText.strip()));

        // 2. ウェブ検索（仕様15）
        MenuItem webSearch = new MenuItem("ウェブ検索");
        webSearch.setOnAction(e -> WebSearchService.search(selectedText));

        // 3. トルツメ（仕様19: Text Select → トルツメ）
        MenuItem toritsume = new MenuItem("トルツメ");
        toritsume.setOnAction(e -> {
            List<PdfAnnotationObject> members = annotations.addToritsume(page, selection);
            if (!members.isEmpty() && afterToritsume != null) {
                afterToritsume.accept(members);
            }
        });

        // 4. ハイライト（選択行を QuadPoints 化）
        MenuItem highlight = new MenuItem("ハイライト");
        highlight.setOnAction(e -> {
            List<Rectangle2D> quads = new ArrayList<>();
            for (Rectangle2D lineRect : selection.getLineRects()) {
                quads.add(PageCoordinateMapper.rectToUser(lineRect, page));
            }
            annotations.addHighlight(page,
                    new HighlightAnnotation(quads, tools.getHighlightColor()));
        });

        menu.getItems().addAll(copy, new SeparatorMenuItem(),
                linter, webSearch, toritsume, highlight);
        return menu;
    }

    /**
     * Text Select のコンテキストメニューから機能を実行するときに使う文字列（改修）。
     * 選択範囲の折り返しなどで含まれる改行文字を取り除く。
     */
    static String actionText(PdfSelection selection) {
        return selection == null ? ""
                : TextNormalizer.removeNewlines(selection.getText());
    }
}
