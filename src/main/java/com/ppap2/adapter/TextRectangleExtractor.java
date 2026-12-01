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

package com.ppap2.adapter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;

import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import javafx.geometry.Rectangle2D;

/**
 * PDFテキストの文字矩形抽出器。
 *
 * <p>PDFTextStripper の XDirAdj/YDirAdj は「ページ表示空間」
 * （CropBox左上原点・Y軸は下向き・ページ回転適用済み・単位はPDFポイント）の
 * 座標を返す。本クラスの Glyph もこの表示空間で矩形を保持する。
 * これによりビュー座標への変換はズーム倍率の乗算のみで済む。</p>
 *
 * <p>Text Select（文字選択）、スキャンPDF判定、検索・リンタの位置特定に用いる。
 * ページ単位で結果をキャッシュする。</p>
 */
public final class TextRectangleExtractor {

    /**
     * 1文字分の情報。bounds はページ表示空間
     * （CropBox左上原点・Y下向き・回転適用済み・PDFポイント単位）。
     *
     * <p>{@code fontName} / {@code fontSizePt} / {@code baselineY} は
     * 特殊リンタ（クーリエ・上付き）の判定用メタデータ（改修）。
     * 既存の利用箇所のために、これらを省略するコンストラクタも用意する。</p>
     */
    public record Glyph(String text, Rectangle2D bounds, String fontName,
            float fontSizePt, float baselineY) {

        /** メタデータ無しの文字（テスト・既存コード用）。 */
        public Glyph(String text, Rectangle2D bounds) {
            this(text, bounds, null, 0f, 0f);
        }

        public double getCenterX() {
            return bounds.getMinX() + bounds.getWidth() / 2;
        }

        public double getCenterY() {
            return bounds.getMinY() + bounds.getHeight() / 2;
        }

        public boolean isWhitespace() {
            return text.isBlank();
        }
    }

    private final Map<PdfPage, List<Glyph>> cache =
            Collections.synchronizedMap(new WeakHashMap<>());

    /** ページ内の文字矩形一覧（読み取り専用）。失敗時は空リスト。 */
    public List<Glyph> getGlyphs(PdfPage page) {
        List<Glyph> cached = cache.get(page);
        if (cached != null) {
            return cached;
        }
        List<Glyph> glyphs = compute(page);
        cache.put(page, glyphs);
        return glyphs;
    }

    /** ページにテキストが存在するか（スキャンPDF判定）。 */
    public boolean hasText(PdfPage page) {
        for (Glyph g : getGlyphs(page)) {
            if (!g.isWhitespace()) {
                return true;
            }
        }
        return false;
    }

    /** ページの全文文字列（検索用）。表示空間順＝読み順。 */
    public String getText(PdfPage page) {
        StringBuilder sb = new StringBuilder();
        for (Glyph g : getGlyphs(page)) {
            sb.append(g.text());
        }
        return sb.toString();
    }

    /** 全キャッシュを破棄する（ページ内容変更後等）。 */
    public void invalidate() {
        cache.clear();
    }

    private List<Glyph> compute(PdfPage page) {
        PdfDocument doc = page.getOwner();
        int index = page.getPageIndex();
        if (doc == null || index < 0) {
            return List.of();
        }
        doc.getLock().readLock().lock();
        try {
            Stripper stripper = new Stripper();
            stripper.setSortByPosition(true);
            stripper.setStartPage(index + 1);
            stripper.setEndPage(index + 1);
            stripper.getText(doc.getPdDocument());
            return List.copyOf(stripper.glyphs);
        } catch (IOException e) {
            return List.of();
        } finally {
            doc.getLock().readLock().unlock();
        }
    }

    private static final class Stripper extends PDFTextStripper {

        private final List<Glyph> glyphs = new ArrayList<>();

        Stripper() throws IOException {
            super();
        }

        @Override
        protected void writeString(String text, List<TextPosition> positions) {
            for (TextPosition pos : positions) {
                String unicode = pos.getUnicode();
                if (unicode == null || unicode.isEmpty()) {
                    continue;
                }
                // 表示空間（Y下向き）: ベースラインの上にアセント、下にディセント
                float x = pos.getXDirAdj();
                float baselineY = pos.getYDirAdj();
                float w = pos.getWidthDirAdj();
                float h = pos.getHeightDir();
                if (h <= 0) {
                    h = pos.getFontSizeInPt() * 0.8f;
                }
                Rectangle2D bounds = new Rectangle2D(x, baselineY - h * 0.85, w, h);
                // フォント名・サイズ・ベースラインは特殊リンタ（改修）で使う
                String fontName = pos.getFont() == null ? null : pos.getFont().getName();
                glyphs.add(new Glyph(unicode, bounds, fontName,
                        pos.getFontSizeInPt(), baselineY));
            }
        }
    }
}
