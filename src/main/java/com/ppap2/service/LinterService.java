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

    /** 正規化済みのリンタワード（改行は取り除く・改修）。 */
    private record Pattern(LinterWord word, String normalized) {
    }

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
        List<Pattern> patterns = new ArrayList<>();
        for (LinterWord w : words) {
            if (w == null || !w.isValid() || !w.isEnabled()) {
                continue;
            }
            // 対象ワード自身に改行が入っている場合も一致させる（改修）
            String normalized = TextMatcher.stripNewlines(
                    TextNormalizer.normalize(w.getWord(), caseSensitive, widthSensitive));
            if (!normalized.isEmpty()) {
                patterns.add(new Pattern(w, normalized));
            }
        }
        patterns.sort(Comparator.comparingInt(
                (Pattern p) -> p.normalized().length()).reversed());
        if (patterns.isEmpty()) {
            return hits;
        }
        for (int pageIndex = 0; pageIndex < doc.getPageCount(); pageIndex++) {
            lintPage(doc.getPage(pageIndex), pageIndex, patterns,
                    caseSensitive, widthSensitive, hits);
        }
        return hits;
    }

    private void lintPage(PdfPage page, int pageIndex, List<Pattern> patterns,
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
        String normalized = TextNormalizer.normalize(text, caseSensitive, widthSensitive);
        int i = 0;
        while (i < normalized.length()) {
            Pattern matched = null;
            int to = -1;
            // 長いワード順に先頭一致を試す（最長一致優先）
            for (Pattern pattern : patterns) {
                int end = TextMatcher.matchAt(normalized, i, pattern.normalized());
                if (end >= 0) {
                    matched = pattern;
                    to = end;
                    break;
                }
            }
            if (matched != null) {
                // 行をまたぐ一致は行ごとの矩形にしてハイライトの範囲を正しくする（改修）
                hits.add(new SearchHit(pageIndex, text.substring(i, to),
                        searchText.boundsByLine(i, to), matched.word()));
                i = to;
            } else {
                i++;
            }
        }
    }

}
