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

import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.viewmodel.PdfViewerViewModel.PageLayout;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

/**
 * 単一・連続・見開きの3表示方式を扱う仮想化ページレイアウト。
 *
 * <p>全ページ分のスロット（プレースホルダ）を保持し、可視範囲±1ページ分のみ
 * {@link PageNode} を実体化する（スクロールに応じて差し替え）。
 * 見開き表示では表紙（1ページ目）は右側に単独配置する。</p>
 */
final class PageLayoutEngine extends Region {

    /** 1ページ分のスロット。実体化中は PageNode を子に持つ。 */
    static final class Slot extends StackPane {

        final int pageIndex;
        PageNode node;
        double x;
        double y;
        double w;
        double h;

        Slot(int pageIndex) {
            this.pageIndex = pageIndex;
            getStyleClass().add("page-slot");
        }

        boolean isRealized() {
            return node != null;
        }
    }

    private static final double GAP = 16;
    private static final double MARGIN = 24;
    /** 可視範囲の前後に実体化する余裕（ビューポート高の倍率）。 */
    private static final double REALIZE_MARGIN = 3.0;

    private final Consumer<Slot> realizeHandler;

    private PdfDocument document;
    private PageLayout mode = PageLayout.SINGLE;
    /** 見開き表示で1ページ目（開始ページ）を左側に配置するか（既定 false = 右側・改修）。 */
    private boolean firstPageOnLeft;
    private double zoom = 1.0;
    private int currentPageIndex = 0;
    private final List<Slot> slots = new ArrayList<>();
    private Rectangle2D visibleRect = new Rectangle2D(0, 0, 0, 0);
    private double contentWidth;
    private double contentHeight;

    PageLayoutEngine(Consumer<Slot> realizeHandler) {
        this.realizeHandler = realizeHandler;
        getStyleClass().add("page-layout-engine");
    }

    // ------------------------------------------------------------- settings

    void setDocument(PdfDocument document) {
        this.document = document;
        rebuild();
    }

    void setMode(PageLayout mode) {
        this.mode = mode;
        rebuild();
    }

    /**
     * 見開き表示で1ページ目（開始ページ）を左側に配置するかを設定する（改修）。
     * 以降のページは左右交互に配置される（左に1ページ目なら 1-2, 3-4, ...）。
     */
    void setFirstPageOnLeft(boolean firstPageOnLeft) {
        if (this.firstPageOnLeft == firstPageOnLeft) {
            return;
        }
        this.firstPageOnLeft = firstPageOnLeft;
        if (mode == PageLayout.FACING) {
            recomputeLayout();
            applyRealization();
            requestLayout();
        }
    }

    void setZoom(double zoom) {
        this.zoom = zoom;
        recomputeLayout();
        // 実体化済みスロットは再実体化されないため、ページ表示サイズと
        // annotation オーバーレイの倍率・ラスタを新しいズームへ更新する
        for (Slot slot : slots) {
            if (slot.isRealized()) {
                slot.node.updateSize(zoom);
                realizeHandler.accept(slot);
            }
        }
        applyRealization();
        requestLayout();
    }

    /** SINGLE表示で表示するページを変更する。 */
    void setCurrentPageIndex(int index) {
        this.currentPageIndex = index;
        if (mode == PageLayout.SINGLE) {
            rebuild();
        }
    }

    // ------------------------------------------------------------- geometry

    /** ビューワから呼ばれる。エンジンlocal座標系での可視矩形。 */
    void updateVisibleRect(Rectangle2D rect) {
        this.visibleRect = rect == null ? new Rectangle2D(0, 0, 0, 0) : rect;
        applyRealization();
    }

    /** 可視範囲の最上位ページ（0始まり）。特定不能時は -1。 */
    int getTopVisiblePage() {
        if (mode == PageLayout.SINGLE) {
            return slots.isEmpty() ? -1 : slots.get(0).pageIndex;
        }
        // プログラムでページ先頭へスクロールした際、直前ページの下端が
        // ビューポート上端とわずかに重なって（丸め誤差）前ページが「最上位」に
        // なることがある。上端から少し内側で判定して誤検出を防ぐ。
        double margin = Math.min(1.0, Math.max(0, visibleRect.getHeight() / 4));
        Rectangle2D probe = new Rectangle2D(
                visibleRect.getMinX(),
                visibleRect.getMinY() + margin,
                visibleRect.getWidth(),
                Math.max(0, visibleRect.getHeight() - margin));
        for (Slot slot : slots) {
            if (probe.intersects(slot.x, slot.y, slot.w, slot.h)) {
                return slot.pageIndex;
            }
        }
        return -1;
    }

    /** 指定ページ（0始まり）のスロットが可視範囲と重なっているか。 */
    boolean isPageVisible(int pageIndex) {
        for (Slot slot : slots) {
            if (slot.pageIndex == pageIndex) {
                return visibleRect.intersects(slot.x, slot.y, slot.w, slot.h);
            }
        }
        return false;
    }

    /** スクロール位置合わせ用：スロット上端のY座標（エンジンlocal、余白GAP分上）。 */
    double slotTopY(int pageIndex) {
        for (Slot slot : slots) {
            if (slot.pageIndex == pageIndex) {
                return Math.max(0, slot.y - GAP);
            }
        }
        return 0;
    }

    /** 指定ページを含むスロットを返す。 */
    Slot findSlot(int pageIndex) {
        for (Slot slot : slots) {
            if (slot.pageIndex == pageIndex) {
                return slot;
            }
        }
        return null;
    }

    /**
     * シーン座標にある実体化済みページのスロットを返す（改修: ページ間ドラッグ）。
     * ページ外・未実体化の場合は null。
     */
    Slot findSlotAt(double sceneX, double sceneY) {
        for (Slot slot : slots) {
            if (!slot.isRealized()) {
                continue;
            }
            Point2D local = slot.node.sceneToLocal(sceneX, sceneY);
            if (local != null && local.getX() >= 0 && local.getY() >= 0
                    && local.getX() <= slot.node.getWidth()
                    && local.getY() <= slot.node.getHeight()) {
                return slot;
            }
        }
        return null;
    }

    /** ドラッグ中のページを最前面で描画する（ページ外へのはみ出し表示用・改修）。 */
    void bringToFront(int pageIndex) {
        Slot slot = findSlot(pageIndex);
        if (slot != null) {
            slot.toFront();
        }
    }

    /** スロットの描画順をページ順へ戻す（改修）。 */
    void resetOrder() {
        getChildren().setAll(slots);
    }

    /**
     * シーン上の点に最も近いスロットを実レイアウト（視覚状態）基準で返す
     * （ズーム補正のアンカー用）。
     *
     * <p>{@code slot.x/y} は {@link #setZoom} で即時更新される一方、ノードの座標変換
     * （{@code sceneToLocal}）は次のレイアウトパルスまで更新されない。両者はホイール
     * 連続入力中に不整合となるため、スロット配置ではなく各スロットの実際の変換・寸法
     * （ユーザーが見ている視覚状態）で判定する。</p>
     */
    Slot nearestSceneSlot(double sceneX, double sceneY) {
        Slot best = null;
        double bestDist = Double.MAX_VALUE;
        for (Slot slot : slots) {
            Point2D local = slot.sceneToLocal(sceneX, sceneY);
            if (local == null) {
                continue;
            }
            double dx = Math.max(Math.max(-local.getX(), local.getX() - slot.getWidth()), 0);
            double dy = Math.max(Math.max(-local.getY(), local.getY() - slot.getHeight()), 0);
            double dist = dx * dx + dy * dy;
            if (dist < bestDist) {
                bestDist = dist;
                best = slot;
            }
        }
        return best;
    }

    PdfPage pageOf(Slot slot) {
        return document == null ? null : document.getPage(slot.pageIndex);
    }

    double getContentHeight() {
        return contentHeight;
    }

    double getContentWidth() {
        return contentWidth;
    }

    // -------------------------------------------------------------- rebuild

    /** モード・文書変更時にスロット構成を作り直す。 */
    private void rebuild() {
        for (Slot slot : slots) {
            if (slot.isRealized()) {
                unrealize(slot);
            }
        }
        slots.clear();
        getChildren().clear();
        if (document == null || document.getPageCount() == 0) {
            contentWidth = 0;
            contentHeight = 0;
            setPrefSize(0, 0);
            return;
        }
        int pageCount = document.getPageCount();
        switch (mode) {
            case SINGLE -> slots.add(new Slot(clampIndex(currentPageIndex)));
            case CONTINUOUS -> {
                for (int i = 0; i < pageCount; i++) {
                    slots.add(new Slot(i));
                }
            }
            case FACING -> {
                for (int i = 0; i < pageCount; i++) {
                    slots.add(new Slot(i));
                }
            }
            default -> throw new AssertionError(mode);
        }
        getChildren().addAll(slots);
        recomputeLayout();
        applyRealization();
        requestLayout();
    }

    /** スロットの位置・サイズを再計算する（ズーム変更含む）。 */
    private void recomputeLayout() {
        if (document == null || slots.isEmpty()) {
            return;
        }
        double maxRowWidth = 0;
        double y = MARGIN;
        switch (mode) {
            case SINGLE -> {
                Slot slot = slots.get(0);
                PdfPage page = document.getPage(slot.pageIndex);
                slot.w = page.getDisplayWidth() * zoom;
                slot.h = page.getDisplayHeight() * zoom;
                slot.x = MARGIN;
                slot.y = MARGIN;
                maxRowWidth = slot.w;
                y = MARGIN + slot.h + MARGIN;
                slot.setPrefSize(slot.w, slot.h);
            }
            case CONTINUOUS -> {
                for (Slot slot : slots) {
                    PdfPage page = document.getPage(slot.pageIndex);
                    slot.w = page.getDisplayWidth() * zoom;
                    slot.h = page.getDisplayHeight() * zoom;
                    slot.x = MARGIN;
                    slot.y = y;
                    maxRowWidth = Math.max(maxRowWidth, slot.w);
                    y += slot.h + GAP;
                    slot.setPrefSize(slot.w, slot.h);
                }
                y += MARGIN - GAP;
            }
            case FACING -> {
                // 1ページ目を右に配置する既定では、1ページ目を右側に単独配置し、
                // 2ページ目以降を (2,3), (4,5), ... の見開きにする。
                // 1ページ目を左に配置する設定では、1ページ目から (1,2), (3,4), ... と
                // 左右交互に並べる（奇数ページが左、偶数ページが右）。
                int i = 0;
                if (!firstPageOnLeft) {
                    double leftColumnWidth = document.getPageCount() > 1
                            ? document.getPage(1).getDisplayWidth() * zoom
                            : document.getPage(0).getDisplayWidth() * zoom;
                    Slot cover = slots.get(0);
                    cover.w = document.getPage(cover.pageIndex).getDisplayWidth() * zoom;
                    cover.h = document.getPage(cover.pageIndex).getDisplayHeight() * zoom;
                    cover.x = MARGIN + leftColumnWidth + GAP;
                    cover.y = y;
                    cover.setPrefSize(cover.w, cover.h);
                    maxRowWidth = Math.max(maxRowWidth, cover.x + cover.w - MARGIN);
                    y += cover.h + GAP;
                    i = 1;
                }
                while (i < slots.size()) {
                    Slot left = slots.get(i);
                    Slot right = (i + 1 < slots.size()) ? slots.get(i + 1) : null;
                    left.w = document.getPage(left.pageIndex).getDisplayWidth() * zoom;
                    left.h = document.getPage(left.pageIndex).getDisplayHeight() * zoom;
                    left.x = MARGIN;
                    left.y = y;
                    left.setPrefSize(left.w, left.h);
                    double rowHeight = left.h;
                    double rowWidth = left.w;
                    if (right != null) {
                        right.w = document.getPage(right.pageIndex).getDisplayWidth() * zoom;
                        right.h = document.getPage(right.pageIndex).getDisplayHeight() * zoom;
                        right.x = MARGIN + left.w + GAP;
                        right.y = y;
                        right.setPrefSize(right.w, right.h);
                        rowHeight = Math.max(rowHeight, right.h);
                        rowWidth += GAP + right.w;
                    }
                    maxRowWidth = Math.max(maxRowWidth, rowWidth);
                    y += rowHeight + GAP;
                    i += right != null ? 2 : 1;
                }
                y += MARGIN - GAP;
            }
            default -> throw new AssertionError(mode);
        }
        contentWidth = maxRowWidth + MARGIN * 2;
        contentHeight = y;
        setPrefSize(contentWidth, contentHeight);
    }

    private int clampIndex(int index) {
        if (document == null || document.getPageCount() == 0) {
            return 0;
        }
        return Math.max(0, Math.min(document.getPageCount() - 1, index));
    }

    // -------------------------------------------------------- virtualization

    private void applyRealization() {
        Rectangle2D expanded = new Rectangle2D(
                visibleRect.getMinX() - visibleRect.getWidth() * (REALIZE_MARGIN - 1) / 2,
                visibleRect.getMinY() - visibleRect.getHeight() * (REALIZE_MARGIN - 1) / 2,
                visibleRect.getWidth() * REALIZE_MARGIN,
                visibleRect.getHeight() * REALIZE_MARGIN);
        for (Slot slot : slots) {
            boolean near = slot.w <= 0
                    ? mode == PageLayout.SINGLE
                    : expanded.intersects(slot.x, slot.y, slot.w, slot.h);
            if (near && !slot.isRealized()) {
                realize(slot);
            } else if (!near && slot.isRealized()) {
                unrealize(slot);
            }
        }
    }

    private void realize(Slot slot) {
        PdfPage page = pageOf(slot);
        if (page == null) {
            return;
        }
        PageNode node = new PageNode(page);
        node.updateSize(zoom);
        slot.node = node;
        slot.getChildren().setAll(node);
        realizeHandler.accept(slot);
    }

    private void unrealize(Slot slot) {
        if (slot.node != null) {
            // annotation オーバーレイのモデル変更リスナ等を解放
            slot.node.disposeOverlay();
        }
        slot.node = null;
        slot.getChildren().clear();
    }

    /** 実体化ノードを再構築する（annotation 変更の反映用）。 */
    void refreshRealized() {
        for (Slot slot : slots) {
            if (slot.isRealized()) {
                unrealize(slot);
                realize(slot);
            }
        }
    }

    @Override
    protected void layoutChildren() {
        for (Slot slot : slots) {
            slot.resizeRelocate(slot.x, slot.y, slot.w, slot.h);
        }
    }
}
