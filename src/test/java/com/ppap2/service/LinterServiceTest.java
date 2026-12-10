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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.adapter.TextRectangleExtractor;
import com.ppap2.model.LinterWord;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.SearchHit;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.scene.paint.Color;

/**
 * リンタ検索（仕様16: 表記統一確認）の検証。
 * 部分一致・最長一致優先（"OpenAI" vs "AI"）・ワード色を確認する。
 */
class LinterServiceTest {

    @TempDir
    Path tempDir;

    private final LinterService service =
            new LinterService(new TextRectangleExtractor());

    private PdfDocument loadTextPdf(int pageCount) throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(
                tempDir.resolve("lint-" + pageCount + ".pdf"), pageCount);
        return new PdfBoxDocumentAdapter().load(pdf);
    }

    @Test
    void longestMatchWinsOverShorterWord() throws IOException {
        try (PdfDocument doc = loadTextPdf(1)) {
            List<SearchHit> hits = service.lint(doc,
                    List.of(new LinterWord("AI", Color.RED),
                            new LinterWord("OpenAI", Color.BLUE)),
                    true, true);
            // 1ページ内の順: OpenAI(dog. の後), AI(単独), AI(Line 2), OpenAI(末尾)
            assertEquals(4, hits.size());
            assertEquals("OpenAI", hits.get(0).getMatchedText());
            assertEquals("OpenAI", hits.get(0).getLinterWord().getWord(),
                    "長いワードが優先して一致すること");
            assertEquals("AI", hits.get(1).getMatchedText());
            assertEquals("AI", hits.get(1).getLinterWord().getWord());
            assertEquals("AI", hits.get(2).getMatchedText());
            assertEquals("OpenAI", hits.get(3).getMatchedText());
            assertEquals("OpenAI", hits.get(3).getLinterWord().getWord());
        }
    }

    @Test
    void partialMatchWithoutWordBoundary() throws IOException {
        try (PdfDocument doc = loadTextPdf(1)) {
            List<SearchHit> hits = service.lint(doc,
                    List.of(new LinterWord("he", null)), true, true);
            // "he" は here / the など単語境界なしで部分一致する
            assertTrue(hits.size() >= 3, "部分一致で複数ヒットすること: " + hits.size());
            for (SearchHit hit : hits) {
                assertEquals("he", hit.getMatchedText());
            }
        }
    }

    @Test
    void carriesPerWordColor() throws IOException {
        try (PdfDocument doc = loadTextPdf(1)) {
            List<SearchHit> hits = service.lint(doc,
                    List.of(new LinterWord("OpenAI", Color.BLUE),
                            new LinterWord("AI", Color.RED)),
                    true, true);
            for (SearchHit hit : hits) {
                if ("OpenAI".equals(hit.getMatchedText())) {
                    assertEquals(Color.BLUE, hit.getLinterWord().getColor(),
                            "ワードごとに設定した色がヒットへ乗ること");
                } else {
                    assertEquals(Color.RED, hit.getLinterWord().getColor());
                }
            }
        }
    }

    @Test
    void defaultColorIsOrange() {
        assertEquals(Color.ORANGE, new LinterWord("AI", null).getColor(),
                "色未指定時は既定色（オレンジ）");
    }

    @Test
    void findsWordSplitAcrossLinesInTwoColumnLayout() throws IOException {
        Path pdf = TestPdfGenerator.generateSplitWordTwoColumnPdf(
                tempDir.resolve("split-word-lint.pdf"));
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            List<SearchHit> hits = service.lint(doc,
                    List.of(new LinterWord("OpenAI", Color.BLUE)), true, true);
            assertEquals(1, hits.size(), "折り返された OpenAI にヒットする");
            assertEquals("OpenAI", hits.get(0).getMatchedText(),
                    "一致語は行端の空白を含まない");
            assertTrue(hits.get(0).getBounds().getMaxX() < 300,
                    "ヒット矩形が右段へ広がらないこと");
            assertEquals(2, hits.get(0).getSegments().size(),
                    "行をまたぐ一致は行ごとの矩形に分割される");
        }
    }

    @Test
    void linterWordContainingNewlineAlsoMatches() throws IOException {
        try (PdfDocument doc = loadTextPdf(1)) {
            List<SearchHit> hits = service.lint(doc,
                    List.of(new LinterWord("Open\nAI", Color.BLUE)), true, true);
            assertEquals(2, hits.size(), "改行入りワードも通常の OpenAI に一致する");
            for (SearchHit hit : hits) {
                assertEquals("OpenAI", hit.getMatchedText(),
                        "ヒットの表示文字列から改行は取り除かれる");
            }
        }
    }

    @Test
    void caseAndWidthOptions() throws IOException {
        try (PdfDocument doc = loadTextPdf(1)) {
            List<SearchHit> insensitive = service.lint(doc,
                    List.of(new LinterWord("ｏｐｅｎａｉ", null)), false, false);
            assertEquals(2, insensitive.size(),
                    "大小・全半角を区別しない場合は全角小文字ワードも OpenAI に一致");

            assertTrue(service.lint(doc,
                    List.of(new LinterWord("ｏｐｅｎａｉ", null)), true, true).isEmpty(),
                    "区別する場合は不一致");

            assertTrue(service.lint(doc,
                    List.of(new LinterWord("openai", null)), true, true).isEmpty(),
                    "大小を区別する場合は小文字ワードは不一致");
        }
    }

    @Test
    void disabledWordsAreExcluded() throws IOException {
        try (PdfDocument doc = loadTextPdf(1)) {
            // OFFの "OpenAI" を除き、ONの "AI" だけが対象になる
            List<SearchHit> hits = service.lint(doc,
                    List.of(new LinterWord("OpenAI", Color.BLUE, false),
                            new LinterWord("AI", Color.RED, true)),
                    true, true);
            assertTrue(hits.stream()
                    .noneMatch(h -> "OpenAI".equals(h.getMatchedText())),
                    "OFFのワードはリンタ対象外");
        }
    }

    @Test
    void setEnabledFalseExcludesWord() throws IOException {
        LinterWord openAi = new LinterWord("OpenAI", Color.BLUE);
        try (PdfDocument doc = loadTextPdf(1)) {
            assertEquals(2, service.lint(doc, List.of(openAi), true, true).size());
            openAi.setEnabled(false);
            assertTrue(service.lint(doc, List.of(openAi), true, true).isEmpty(),
                    "setEnabled(false) でリンタ対象外になる");
        }
    }

    @Test
    void ignoresBlankWordsAndNulls() throws IOException {
        try (PdfDocument doc = loadTextPdf(1)) {
            assertTrue(service.lint(doc,
                    java.util.Arrays.asList(new LinterWord("", null), null),
                    false, false).isEmpty(),
                    "空ワード・null は無視されること");
        }
    }

    @Test
    void normalSearchHitsHaveNoLinterWord() throws IOException {
        SearchHit hit = new SearchHit(0, "x", null);
        assertNull(hit.getLinterWord(), "通常検索のヒットにはリンタワードが無いこと");
    }
}
