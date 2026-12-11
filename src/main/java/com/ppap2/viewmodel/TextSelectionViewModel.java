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

package com.ppap2.viewmodel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import com.ppap2.adapter.TextRectangleExtractor;
import com.ppap2.adapter.TextRectangleExtractor.Glyph;
import com.ppap2.model.PdfPage;
import com.ppap2.model.PdfSelection;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.service.BodyTextFilter;
import com.ppap2.service.MarkerHighlightService;
import com.ppap2.service.PageCoordinateMapper;
import com.ppap2.service.TextLineLayout;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;

/**
 * Text Selectツール（仕様10）の選択状態。1ビューアに1インスタンス。
 *
 * <p>文字矩形（表示空間）へのヒットテストで選択範囲を決める。当たり判定は
 * 文字矩形より広く取る（改修）: ドラッグは最寄りのテキスト行にスナップし、
 * クリック判定は文字矩形を上下40%・左右25%広げた矩形で行う。</p>
 * 操作: ドラッグ選択 / ダブルクリック=単語 / トリプルクリック=行 / Shift選択。</p>
 */
public final class TextSelectionViewModel {

    private final TextRectangleExtractor extractor;

    private final ObjectProperty<PdfSelection> selection = new SimpleObjectProperty<>();
    /** Shift選択の基準点（表示空間）。 */
    private Point2D anchor;
    /** ヘッダー・フッター等を除いた本文文字列のキャッシュ（ページ・抽出結果単位）。 */
    private PdfPage cachedPage;
    private List<Glyph> cachedGlyphs;
    private List<Glyph> cachedBodyGlyphs;
    private Set<Glyph> cachedBodySet = Collections.emptySet();

    public TextSelectionViewModel(TextRectangleExtractor extractor) {
        this.extractor = extractor;
    }

    public ObjectProperty<PdfSelection> selectionProperty() {
        return selection;
    }

    public PdfSelection getSelection() {
        return selection.get();
    }

    public void clear() {
        anchor = null;
        selection.set(null);
    }

    /** ドラッグ選択開始（表示空間）。既存選択を解除する。 */
    public void beginDrag(PdfPage page, Point2D start) {
        anchor = start;
        // ドラッグ中の空選択状態
        selection.set(new PdfSelection(page.getPageIndex(), "", List.of()));
    }

    /** ドラッグ選択の更新（表示空間矩形に中心点が含まれる文字を選ぶ）。 */
    public void dragTo(PdfPage page, Point2D current) {
        if (anchor == null) {
            return;
        }
        applyRange(page, anchor, current);
    }

    /** Shift選択: 前回の基準点から現在位置まで選ぶ。 */
    public void extendTo(PdfPage page, Point2D current) {
        Point2D from = anchor != null ? anchor : current;
        anchor = from;
        applyRange(page, from, current);
    }

    /** ダブルクリック = 単語選択。 */
    public void selectWordAt(PdfPage page, Point2D point) {
        anchor = point;
        List<Glyph> glyphs = extractor.getGlyphs(page);
        int index = glyphAt(glyphs, point);
        if (index < 0) {
            selection.set(new PdfSelection(page.getPageIndex(), "", List.of()));
            return;
        }
        Glyph target = glyphs.get(index);
        List<Glyph> source = selectionSource(page, target);
        // 単語は同じ視覚行（同一段）の中だけで前後に広げる（改修: 2段組対応）。
        // 段をまたいだり、行をまたいでページ全体を1語として扱ったりしない。
        List<Glyph> line = lineGlyphs(source, target);
        if (line == null) {
            selection.set(new PdfSelection(page.getPageIndex(), "", List.of()));
            return;
        }
        int inLine = indexOfSame(line, target);
        if (inLine < 0) {
            selection.set(new PdfSelection(page.getPageIndex(), "", List.of()));
            return;
        }
        // 前後に空白を挟まない範囲を単語とする
        int from = inLine;
        while (from > 0 && !line.get(from - 1).isWhitespace()) {
            from--;
        }
        int to = inLine;
        while (to + 1 < line.size() && !line.get(to + 1).isWhitespace()) {
            to++;
        }
        setSelected(page, line.subList(from, to + 1));
    }

    /** トリプルクリック = 行選択。 */
    public void selectLineAt(PdfPage page, Point2D point) {
        anchor = point;
        List<Glyph> glyphs = extractor.getGlyphs(page);
        int index = glyphAt(glyphs, point);
        if (index < 0) {
            selection.set(new PdfSelection(page.getPageIndex(), "", List.of()));
            return;
        }
        Glyph target = glyphs.get(index);
        List<Glyph> source = selectionSource(page, target);
        // 2段組では段ごとの行になる（改修: ページ幅いっぱいの1行にしない）
        List<Glyph> line = lineGlyphs(source, target);
        if (line == null) {
            selection.set(new PdfSelection(page.getPageIndex(), "", List.of()));
            return;
        }
        setSelected(page, line);
    }

    /**
     * テキストメモ本文を丸ごと選択する（仕様10: 対象 = 元PDFテキスト + テキストメモ本文）。
     * メモの表示空間矩形を選択範囲として扱う。
     */
    public void selectMemo(PdfPage page, TextMemoAnnotation memo) {
        anchor = null;
        Rectangle2D display = PageCoordinateMapper.rectToDisplay(memo.getBounds(), page);
        selection.set(new PdfSelection(page.getPageIndex(), memo.getText(), List.of(display)));
    }

    // ------------------------------------------------------------------ core

    /**
     * 始点〜終点のドラッグ範囲（表示空間）の文字を選ぶ。
     * 当たり判定拡大（改修）: 厳密な矩形包含ではなく、ドラッグに最も近い
     * テキスト行にスナップし、テキストの流れに沿って選ぶ（マーカーハイライトと
     * 同じ判定）。行間や余白近くでも文字を掴める。
     */
    private void applyRange(PdfPage page, Point2D from, Point2D to) {
        List<Glyph> all = extractor.getGlyphs(page);
        List<Glyph> allSelected = MarkerHighlightService.selectGlyphs(all, from, to);
        Set<Glyph> body = bodyGlyphSet(page);
        // 選択範囲に本文が含まれる場合は、本文だけを選択対象にする（改修）。
        // 本文が含まれない（図・キャプションだけをなぞった等）場合は通常どおり選ぶ。
        if (body.isEmpty() || allSelected.stream().noneMatch(body::contains)) {
            setSelected(page, allSelected);
            return;
        }
        List<Glyph> bodySelected = new ArrayList<>(allSelected.size());
        for (Glyph glyph : allSelected) {
            if (body.contains(glyph)) {
                bodySelected.add(glyph);
            }
        }
        setSelected(page, bodySelected);
    }

    /** ダブルクリック・トリプルクリックの対象文字列（本文なら本文だけ）。 */
    private List<Glyph> selectionSource(PdfPage page, Glyph target) {
        return isBodyGlyph(page, target) ? bodyGlyphs(page) : extractor.getGlyphs(page);
    }

    /** 本文と判定された文字だけ（本文以外を含まない）。 */
    private List<Glyph> bodyGlyphs(PdfPage page) {
        List<Glyph> glyphs = extractor.getGlyphs(page);
        if (page == cachedPage && glyphs == cachedGlyphs) {
            return cachedBodyGlyphs;
        }
        cachedPage = page;
        cachedGlyphs = glyphs;
        cachedBodyGlyphs = BodyTextFilter.bodyGlyphs(glyphs);
        Set<Glyph> body = Collections.newSetFromMap(new IdentityHashMap<>());
        body.addAll(cachedBodyGlyphs);
        cachedBodySet = body;
        return cachedBodyGlyphs;
    }

    private Set<Glyph> bodyGlyphSet(PdfPage page) {
        bodyGlyphs(page);
        return cachedBodySet;
    }

    private boolean isBodyGlyph(PdfPage page, Glyph glyph) {
        return bodyGlyphSet(page).contains(glyph);
    }

    private void setSelected(PdfPage page, List<Glyph> selected) {
        if (selected.isEmpty()) {
            selection.set(new PdfSelection(page.getPageIndex(), "", List.of()));
            return;
        }
        StringBuilder text = new StringBuilder();
        List<Rectangle2D> lineRects = new ArrayList<>();
        List<Glyph> line = new ArrayList<>();
        for (Glyph g : selected) {
            if (!line.isEmpty() && !sameLine(line.getLast(), g)) {
                lineRects.add(union(line));
                text.append('\n');
                line.clear();
            }
            text.append(g.text());
            line.add(g);
        }
        if (!line.isEmpty()) {
            lineRects.add(union(line));
        }
        selection.set(new PdfSelection(page.getPageIndex(), text.toString(), lineRects));
    }

    /** 2文字が同じ視覚行に属するか（高さの過半が重なる）。 */
    private static boolean sameLine(Glyph a, Glyph b) {
        double top = Math.max(a.bounds().getMinY(), b.bounds().getMinY());
        double bottom = Math.min(a.bounds().getMaxY(), b.bounds().getMaxY());
        return bottom - top > Math.min(a.bounds().getHeight(), b.bounds().getHeight()) / 2;
    }

    /** 指定文字が属する段内の行の文字一覧。見つからなければ null。 */
    private static List<Glyph> lineGlyphs(List<Glyph> glyphs, Glyph target) {
        TextLineLayout.Line line = TextLineLayout.lineContaining(
                TextLineLayout.lines(glyphs), target);
        return line == null ? null : line.glyphs();
    }

    /** リスト内の同一インスタンスのインデックス（Glyph は値等価のため == で探す）。 */
    private static int indexOfSame(List<Glyph> glyphs, Glyph target) {
        for (int i = 0; i < glyphs.size(); i++) {
            if (glyphs.get(i) == target) {
                return i;
            }
        }
        return -1;
    }

    private static Rectangle2D union(List<Glyph> glyphs) {
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (Glyph g : glyphs) {
            minX = Math.min(minX, g.bounds().getMinX());
            minY = Math.min(minY, g.bounds().getMinY());
            maxX = Math.max(maxX, g.bounds().getMaxX());
            maxY = Math.max(maxY, g.bounds().getMaxY());
        }
        return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
    }

    /** 点を含む最前面の文字（表示空間）。当たり判定拡大（改修）: 文字矩形を上下40%・左右25%（最低1pt）広げて判定する。 */
    private static int glyphAt(List<Glyph> glyphs, Point2D point) {
        for (int i = 0; i < glyphs.size(); i++) {
            if (pad(glyphs.get(i).bounds()).contains(point)) {
                return i;
            }
        }
        return -1;
    }

    /** 当たり判定用に文字矩形を広げたもの。 */
    private static Rectangle2D pad(Rectangle2D b) {
        double px = Math.max(1, b.getWidth() * 0.25);
        double py = Math.max(1, b.getHeight() * 0.4);
        return new Rectangle2D(b.getMinX() - px, b.getMinY() - py,
                b.getWidth() + px * 2, b.getHeight() + py * 2);
    }
}
