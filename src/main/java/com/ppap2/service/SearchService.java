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

package com.ppap2.service;

import java.util.ArrayList;
import java.util.List;

import com.ppap2.adapter.TextRectangleExtractor;
import com.ppap2.adapter.TextRectangleExtractor.Glyph;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SearchHit;

import javafx.geometry.Rectangle2D;

/**
 * 全文検索（仕様3: 筆者向け検索機能）。
 *
 * <p>各ページの文字矩形（表示空間）を連結した文字列に対して正規化一致を行い、
 * 一致範囲の文字矩形を包含する矩形を {@link SearchHit} として返す。</p>
 */
public final class SearchService {

    private final TextRectangleExtractor extractor;

    public SearchService(TextRectangleExtractor extractor) {
        this.extractor = extractor;
    }

    /**
     * 全ページを対象に検索する。
     *
     * @param word           検索語（空の場合は結果なし）
     * @param caseSensitive  大文字小文字を区別するか
     * @param widthSensitive 全角半角を区別するか
     */
    public List<SearchHit> search(PdfDocument doc, String word,
            boolean caseSensitive, boolean widthSensitive) {
        List<SearchHit> hits = new ArrayList<>();
        if (doc == null || word == null || word.isEmpty()) {
            return hits;
        }
        for (int pageIndex = 0; pageIndex < doc.getPageCount(); pageIndex++) {
            searchPage(doc.getPage(pageIndex), pageIndex, word,
                    caseSensitive, widthSensitive, hits);
        }
        return hits;
    }

    private void searchPage(PdfPage page, int pageIndex, String word,
            boolean caseSensitive, boolean widthSensitive, List<SearchHit> hits) {
        List<Glyph> glyphs = extractor.getGlyphs(page);
        if (glyphs.isEmpty()) {
            return;
        }
        // 段組を考慮した行（前後の文脈取得・改修）を1ページにつき1回だけ求める
        TextContext context = new TextContext(TextLineLayout.lines(glyphs));
        StringBuilder raw = new StringBuilder(glyphs.size());
        for (Glyph g : glyphs) {
            raw.append(g.text());
        }
        String text = raw.toString();
        String normalizedText = TextNormalizer.normalize(text, caseSensitive, widthSensitive);
        String normalizedWord = TextNormalizer.normalize(word, caseSensitive, widthSensitive);
        if (normalizedWord.isEmpty()) {
            return;
        }
        int from = 0;
        while (from <= normalizedText.length() - normalizedWord.length()) {
            int at = normalizedText.indexOf(normalizedWord, from);
            if (at < 0) {
                break;
            }
            int to = at + normalizedWord.length();   // exclusive
            // 検索対象リスト用に前後10文字を添える（段組を考慮・改修）
            TextContext.Context hitContext = context.around(glyphs, at, to);
            hits.add(new SearchHit(pageIndex, text.substring(at, to),
                    unionBounds(glyphs, at, to),
                    hitContext.before(), hitContext.after()));
            from = to;
        }
    }

    /** 一致範囲 [from, to) の文字矩形を包含する矩形。 */
    private static Rectangle2D unionBounds(List<Glyph> glyphs, int from, int to) {
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (int i = from; i < to; i++) {
            Rectangle2D b = glyphs.get(i).bounds();
            minX = Math.min(minX, b.getMinX());
            minY = Math.min(minY, b.getMinY());
            maxX = Math.max(maxX, b.getMaxX());
            maxY = Math.max(maxY, b.getMaxY());
        }
        return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
    }
}
