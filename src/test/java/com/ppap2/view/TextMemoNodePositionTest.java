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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import com.ppap2.model.PdfPage;
import com.ppap2.model.TextMemoAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Text;

/**
 * テキストメモの本文描画位置（改修）を検証する。
 *
 * <p>回転なしの本文は、編集時のエディタと同じく枠の左上を基準に描く。
 * 確定時の枠の自動調整で本文が下へずれないこと。</p>
 */
class TextMemoNodePositionTest {

    @Test
    void renderedTextIsCenteredInBounds() {
        PdfPage page = new PdfPage(new PDPage(new PDRectangle(600, 800)));
        TextMemoAnnotation memo = memo(new Rectangle2D(100, 500, 160, 40));
        TextMemoNode node = new TextMemoNode(memo, page);

        Text text = findText(node);
        Rectangle2D display = node.displayBounds();
        double blockW = Math.min(display.getWidth(),
                maxLineWidth(memo.getText(), text.getFont()));
        double blockH = text.getLayoutBounds().getHeight();
        assertEquals(display.getMinX() + (display.getWidth() - blockW) / 2,
                left(text), 0.01, "本文ブロックは枠の左右中央に置く");
        assertEquals(display.getMinY() + (display.getHeight() - blockH) / 2,
                top(text), 0.01, "本文ブロックは枠の上下中央に置く");
    }

    @Test
    void autoFitKeepsTextCenterPosition() {
        PdfPage page = new PdfPage(new PDPage(new PDRectangle(600, 800)));
        TextMemoAnnotation memo = memo(new Rectangle2D(100, 500, 160, 40));
        TextMemoNode node = new TextMemoNode(memo, page);
        Rectangle2D before = node.displayBounds();

        // 確定時の自動調整（1行）で高さが最小サイズへ縮んでも中心は固定
        memo.setBounds(TextMemoNode.autoFittedBounds(memo, "短い", 1000));
        node.updateView();

        Rectangle2D after = node.displayBounds();
        assertEquals(before.getMinX() + before.getWidth() / 2,
                after.getMinX() + after.getWidth() / 2, 0.01,
                "自動調整しても枠の中心Xは動かない");
        assertEquals(before.getMinY() + before.getHeight() / 2,
                after.getMinY() + after.getHeight() / 2, 0.01,
                "自動調整しても枠の中心Yは動かない");

        Text text = findText(node);
        double blockW = Math.min(after.getWidth(),
                maxLineWidth(memo.getText(), text.getFont()));
        double blockH = text.getLayoutBounds().getHeight();
        assertEquals(after.getMinX() + (after.getWidth() - blockW) / 2,
                left(text), 0.01, "自動調整後も本文は枠の中心");
        assertEquals(after.getMinY() + (after.getHeight() - blockH) / 2,
                top(text), 0.01);
    }

    /** 描画上の左端（Text の layoutBounds の負の原点を補正する）。 */
    private static double left(Text text) {
        return text.getLayoutX() + text.getLayoutBounds().getMinX();
    }

    /** 描画上の上端（Text の layoutBounds の負の原点を補正する）。 */
    private static double top(Text text) {
        return text.getLayoutY() + text.getLayoutBounds().getMinY();
    }

    /** 改行区切りの明示行のうち最も広い幅（描画状態の中央揃えの検証用）。 */
    private static double maxLineWidth(String text, javafx.scene.text.Font font) {
        double max = 0;
        for (String line : text.split("\n", -1)) {
            Text measure = new Text(line);
            measure.setFont(font);
            max = Math.max(max, measure.getLayoutBounds().getWidth());
        }
        return max;
    }

    @Test
    void selectionHandlesAreOutsideDottedRect() {
        PdfPage page = new PdfPage(new PDPage(new PDRectangle(600, 800)));
        TextMemoAnnotation memo = memo(new Rectangle2D(100, 500, 160, 60));
        TextMemoNode node = new TextMemoNode(memo, page);
        node.setSelected(true);
        node.updateView();

        Rectangle selection = null;
        List<Rectangle> handles = new ArrayList<>();
        for (Node child : node.getChildrenUnmodifiable()) {
            if (child instanceof Rectangle rect) {
                if (rect.getStyleClass().contains("annotation-selection")) {
                    selection = rect;
                } else if (rect.getStyleClass().contains("resize-handle")) {
                    handles.add(rect);
                }
            }
        }
        assertNotNull(selection, "選択矩形（点線）が存在する");
        assertEquals(4, handles.size(), "4隅にハンドルがある");
        for (Rectangle handle : handles) {
            assertFalse(intersects(handle, selection),
                    "ハンドルが点線矩形に重ならない: handle=" + handle
                            + " selection=" + selection);
        }

        Rectangle2D display = node.displayBounds();
        double margin = 3 + 8 / 2.0; // 従来の点線矩形（ハンドルの半分を含む）
        assertEquals(display.getMinX() - margin, selection.getX(), 0.01,
                "点線矩形は従来どおりの位置・広さ");
        assertEquals(display.getMinY() - margin, selection.getY(), 0.01);
        assertEquals(display.getWidth() + margin * 2, selection.getWidth(), 0.01);
        assertEquals(display.getHeight() + margin * 2, selection.getHeight(), 0.01);

        // ハンドルはオブジェクト矩形の四隅の外側（点線矩形のさらに外側）にある
        double outer = margin + 1; // 点線矩形の外側1ptからハンドル
        assertNotNull(handleAt(handles, true, true, display, outer), "左上");
        assertNotNull(handleAt(handles, false, true, display, outer), "右上");
        assertNotNull(handleAt(handles, true, false, display, outer), "左下");
        assertNotNull(handleAt(handles, false, false, display, outer), "右下");
    }

    /** 指定した角の外側にあるハンドルを返す（見つからなければ null）。 */
    private static Rectangle handleAt(List<Rectangle> handles, boolean left, boolean top,
            Rectangle2D display, double outer) {
        double expectedX = left ? display.getMinX() - outer - 8 : display.getMaxX() + outer;
        double expectedY = top ? display.getMinY() - outer - 8 : display.getMaxY() + outer;
        for (Rectangle handle : handles) {
            if (Math.abs(handle.getX() - expectedX) < 0.01
                    && Math.abs(handle.getY() - expectedY) < 0.01) {
                return handle;
            }
        }
        return null;
    }

    private static boolean intersects(Rectangle a, Rectangle b) {
        return a.getX() < b.getX() + b.getWidth()
                && b.getX() < a.getX() + a.getWidth()
                && a.getY() < b.getY() + b.getHeight()
                && b.getY() < a.getY() + a.getHeight();
    }

    @Test
    void handlesDoNotMoveWhenEditingStartsWithHiddenText() {
        PdfPage page = new PdfPage(new PDPage(new PDRectangle(600, 800)));
        TextMemoAnnotation memo = memo(new Rectangle2D(100, 500, 160, 60));
        TextMemoNode node = new TextMemoNode(memo, page);
        node.setSelected(true);
        node.updateView();
        List<String> before = handlePositions(node);

        // startEdit と同じ表示状態（本文を隠す）にする
        findText(node).setVisible(false);
        node.updateView();

        assertEquals(before, handlePositions(node),
                "編集を開始して本文を隠してもハンドル位置は変わらない");
    }

    private static List<String> handlePositions(TextMemoNode node) {
        List<String> result = new ArrayList<>();
        for (Node child : node.getChildrenUnmodifiable()) {
            if (child instanceof Rectangle rect
                    && rect.getStyleClass().contains("resize-handle")) {
                result.add(String.format("%.2f,%.2f", rect.getX(), rect.getY()));
            }
        }
        return result;
    }

    private static TextMemoAnnotation memo(Rectangle2D bounds) {
        return new TextMemoAnnotation(bounds, "短い", Color.BLACK,
                TextMemoAnnotation.FONT_GOTHIC, 12f,
                TextMemoAnnotation.DEFAULT_LINE_SPACING);
    }

    private static Text findText(TextMemoNode node) {
        Group content = (Group) node.getChildrenUnmodifiable().get(0);
        for (Node child : content.getChildrenUnmodifiable()) {
            if (child instanceof Text text) {
                return text;
            }
        }
        throw new AssertionError("Text が見つからない");
    }
}
