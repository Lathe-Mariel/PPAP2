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
        // 段ごとの読み順に並べ、行端の空白・改行を取り除いた検索用テキストを作る
        // （改修: 行をまたぐ語・2段組の折り返し語も一致させる）
        SearchText searchText = SearchText.of(glyphs);
        List<Glyph> ordered = searchText.glyphs();
        String text = searchText.compact();
        // 段組を考慮した行（前後の文脈取得・改修）を1ページにつき1回だけ求める
        TextContext context = new TextContext(TextLineLayout.lines(ordered));
        String normalizedText = TextNormalizer.normalize(text, caseSensitive, widthSensitive);
        // 対象ワード自身に改行が入っている場合も一致させる（改修）
        String normalizedWord = TextMatcher.stripNewlines(
                TextNormalizer.normalize(word, caseSensitive, widthSensitive));
        if (normalizedWord.isEmpty()) {
            return;
        }
        int from = 0;
        while (from < normalizedText.length()) {
            TextMatcher.Span span = TextMatcher.indexOf(normalizedText, normalizedWord, from);
            if (span == null) {
                break;
            }
            int at = span.from();
            int to = span.to();   // exclusive
            int glyphFrom = searchText.glyphIndexAt(at);
            int glyphTo = searchText.glyphIndexAt(to - 1) + 1;
            // 検索対象リスト用に前後10文字を添える（段組を考慮・改修）
            TextContext.Context hitContext = context.around(ordered, glyphFrom, glyphTo);
            // 行をまたぐ一致は行ごとの矩形にしてハイライトの範囲を正しくする（改修）
            hits.add(new SearchHit(pageIndex, text.substring(at, to),
                    searchText.boundsByLine(at, to),
                    hitContext.before(), hitContext.after()));
            from = Math.max(to, at + 1);
        }
    }

}
