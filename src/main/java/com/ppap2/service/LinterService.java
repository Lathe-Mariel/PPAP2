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
import java.util.Comparator;
import java.util.List;

import com.ppap2.adapter.TextRectangleExtractor;
import com.ppap2.adapter.TextRectangleExtractor.Glyph;
import com.ppap2.model.LinterWord;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SearchHit;

import javafx.geometry.Rectangle2D;

/**
 * リンタ検索（仕様16: 表記統一確認）。
 *
 * <ul>
 *   <li>一致条件は部分一致（単語境界は考慮しない）</li>
 *   <li>複数ワードが同位置で一致する場合は最長一致を採用（"OpenAI" vs "AI"）</li>
 *   <li>ヒットはPDFへ保存せず、ワードごとの色で画面上へ強調表示する</li>
 * </ul>
 */
public final class LinterService {

    private final TextRectangleExtractor extractor;

    public LinterService(TextRectangleExtractor extractor) {
        this.extractor = extractor;
    }

    /**
     * 全ページを対象にリンタワードの一致を検出する。
     *
     * @param words          リンタワード一覧（空欄・OFFのワードは無視・改修）
     * @param caseSensitive  大文字小文字を区別するか
     * @param widthSensitive 全角半角を区別するか
     */
    public List<SearchHit> lint(PdfDocument doc, List<LinterWord> words,
            boolean caseSensitive, boolean widthSensitive) {
        List<SearchHit> hits = new ArrayList<>();
        if (doc == null || words == null || words.isEmpty()) {
            return hits;
        }
        // 最長一致優先: 長いワードから先に試す（OFFのワードは対象外・改修）
        List<LinterWord> sorted = new ArrayList<>();
        for (LinterWord w : words) {
            if (w != null && w.isValid() && w.isEnabled()) {
                sorted.add(w);
            }
        }
        sorted.sort(Comparator.comparingInt((LinterWord w) -> w.getWord().length()).reversed());
        if (sorted.isEmpty()) {
            return hits;
        }
        for (int pageIndex = 0; pageIndex < doc.getPageCount(); pageIndex++) {
            lintPage(doc.getPage(pageIndex), pageIndex, sorted,
                    caseSensitive, widthSensitive, hits);
        }
        return hits;
    }

    private void lintPage(PdfPage page, int pageIndex, List<LinterWord> sorted,
            boolean caseSensitive, boolean widthSensitive, List<SearchHit> hits) {
        List<Glyph> glyphs = extractor.getGlyphs(page);
        if (glyphs.isEmpty()) {
            return;
        }
        StringBuilder raw = new StringBuilder(glyphs.size());
        for (Glyph g : glyphs) {
            raw.append(g.text());
        }
        String text = raw.toString();
        String normalized = TextNormalizer.normalize(text, caseSensitive, widthSensitive);
        int i = 0;
        while (i < normalized.length()) {
            LinterWord matched = null;
            int matchedLength = 0;
            // 長いワード順に先頭一致を試す（最長一致優先）
            for (LinterWord word : sorted) {
                String pattern = TextNormalizer.normalize(word.getWord(),
                        caseSensitive, widthSensitive);
                if (!pattern.isEmpty() && normalized.startsWith(pattern, i)) {
                    matched = word;
                    matchedLength = pattern.length();
                    break;
                }
            }
            if (matched != null) {
                int to = i + matchedLength;
                hits.add(new SearchHit(pageIndex, text.substring(i, to),
                        unionBounds(glyphs, i, to), matched));
                i = to;
            } else {
                i++;
            }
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
