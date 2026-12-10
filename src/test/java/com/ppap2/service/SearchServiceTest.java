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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.adapter.TextRectangleExtractor;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.SearchHit;
import com.ppap2.testutil.TestPdfGenerator;

/**
 * 全文検索（仕様3）の検証。一致件数・ページ・正規化オプションの動作を確認する。
 * 各ページのテキストは TestPdfGenerator により
 * 「Page N The quick brown fox jumps over the lazy dog. OpenAI and AI are here.
 * Line 2: linter words AI OpenAI appear here.」
 */
class SearchServiceTest {

    @TempDir
    Path tempDir;

    private final TextRectangleExtractor extractor = new TextRectangleExtractor();
    private final SearchService service = new SearchService(extractor);

    private PdfDocument loadTextPdf(int pageCount) throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(
                tempDir.resolve("search-" + pageCount + ".pdf"), pageCount);
        return new PdfBoxDocumentAdapter().load(pdf);
    }

    @Test
    void findsWordOnEveryPage() throws IOException {
        try (PdfDocument doc = loadTextPdf(3)) {
            List<SearchHit> hits = service.search(doc, "quick", false, false);
            assertEquals(3, hits.size(), "3ページPDFでは1ページ1ヒット");
            for (int i = 0; i < hits.size(); i++) {
                assertEquals(i, hits.get(i).getPageIndex());
                assertEquals("quick", hits.get(i).getMatchedText());
                assertTrue(hits.get(i).getBounds().getWidth() > 0, "ヒットは矩形を持つ");
                assertTrue(hits.get(i).getBounds().getHeight() > 0);
            }
        }
    }

    @Test
    void carriesTenCharsOfContextAroundHit() throws IOException {
        try (PdfDocument doc = loadTextPdf(1)) {
            SearchHit hit = service.search(doc, "quick", false, false).get(0);
            // タイトル行と本文行の境目には区切り空白が入る（"Page 1" + " The "）。
            assertEquals("Page 1 The ", hit.getContextBefore(),
                    "一致語の前10文字（行をまたぐ箇所は区切り空白付き）が取得できること");
            assertEquals(" brown fox", hit.getContextAfter(),
                    "一致語の後10文字が取得できること");
        }
    }

    @Test
    void contextDoesNotCrossColumns() throws IOException {
        Path pdf = TestPdfGenerator.generateTwoColumnTextPdf(
                tempDir.resolve("two-column-context.pdf"), 8);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            List<SearchHit> hits = service.search(doc, "beta", true, true);
            assertEquals(8, hits.size(), "段ごとに1行1ヒット");
            for (SearchHit hit : hits) {
                String before = hit.getContextBefore();
                String after = hit.getContextAfter();
                assertTrue(before.contains("alpha"),
                        "左段の前の文脈を取得すること: " + before);
                assertFalse(before.contains("right")
                                || before.contains("delta")
                                || before.contains("epsilon")
                                || before.contains("zeta"),
                        "前の文脈に隣の段の文字が混ざらないこと: " + before);
                assertFalse(after.contains("right")
                                || after.contains("delta")
                                || after.contains("epsilon")
                                || after.contains("zeta"),
                        "後の文脈に隣の段の文字が混ざらないこと: " + after);
                assertTrue(after.contains("gamma"),
                        "左段の後の文脈を取得すること: " + after);
            }

            // 右段でも同様に、左段の文字が混ざらないこと
            List<SearchHit> rightHits = service.search(doc, "delta", true, true);
            assertEquals(8, rightHits.size());
            for (SearchHit hit : rightHits) {
                String before = hit.getContextBefore();
                String after = hit.getContextAfter();
                assertTrue(before.contains("line"),
                        "右段の前の文脈を取得すること: " + before);
                assertFalse(before.contains("left")
                                || before.contains("alpha")
                                || before.contains("beta")
                                || before.contains("gamma"),
                        "前の文脈に左段の文字が混ざらないこと: " + before);
                assertFalse(after.contains("left")
                                || after.contains("alpha")
                                || after.contains("beta")
                                || after.contains("gamma"),
                        "後の文脈に左段の文字が混ざらないこと: " + after);
                assertTrue(after.contains("epsilon"),
                        "右段の後の文脈を取得すること: " + after);
            }
        }
    }

    @Test
    void caseInsensitiveOption() throws IOException {
        try (PdfDocument doc = loadTextPdf(1)) {
            assertEquals(1, service.search(doc, "QUICK", false, true).size(),
                    "区別しない場合は大文字小文字の違いを無視して一致");
            assertTrue(service.search(doc, "QUICK", true, true).isEmpty(),
                    "区別する場合は不一致");
        }
    }

    @Test
    void widthInsensitiveOption() throws IOException {
        try (PdfDocument doc = loadTextPdf(1)) {
            assertEquals(1, service.search(doc, "ｑｕｉｃｋ", false, false).size(),
                    "区別しない場合は全角検索語も半角テキストに一致");
            assertTrue(service.search(doc, "ｑｕｉｃｋ", false, true).isEmpty(),
                    "区別する場合は全角半角の違いで不一致");
        }
    }

    @Test
    void findsNonOverlappingOccurrencesOnSamePage() throws IOException {
        try (PdfDocument doc = loadTextPdf(1)) {
            // 1ページ内の "AI" は OpenAI×2 + 単独AI×2 = 4箇所（重なりなし）
            List<SearchHit> hits = service.search(doc, "AI", true, true);
            assertEquals(4, hits.size());
            for (SearchHit hit : hits) {
                assertEquals(0, hit.getPageIndex());
                assertEquals("AI", hit.getMatchedText());
            }
        }
    }

    @Test
    void findsWordSplitAcrossLinesInTwoColumnLayout() throws IOException {
        Path pdf = TestPdfGenerator.generateSplitWordTwoColumnPdf(
                tempDir.resolve("split-word.pdf"));
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            // 左段1行目末尾の "Open" と2行目先頭の "AI" が行・段をまたいで続く。
            // 行ごとの抽出順では右段の文字が間に入るため、段ごとの読み順で連結する。
            List<SearchHit> hits = service.search(doc, "OpenAI", true, true);
            assertEquals(1, hits.size(), "折り返された OpenAI にヒットする");
            SearchHit hit = hits.get(0);
            assertEquals("OpenAI", hit.getMatchedText(),
                    "一致語は行端の空白を含まない");
            assertTrue(hit.getBounds().getMaxX() < 300,
                    "ヒット矩形が右段へ広がらないこと: " + hit.getBounds());
            assertEquals(2, hit.getSegments().size(),
                    "行をまたぐ一致は行ごとの矩形に分割される");
            for (var segment : hit.getSegments()) {
                assertTrue(segment.getMaxX() < 300,
                        "行ごとの矩形も右段へ広がらないこと: " + segment);
                assertTrue(segment.getWidth() < 100,
                        "行ごとの矩形が行全体を覆わないこと: " + segment);
            }
        }
    }

    @Test
    void searchWordContainingNewlineAlsoMatches() throws IOException {
        try (PdfDocument doc = loadTextPdf(1)) {
            List<SearchHit> hits = service.search(doc, "Open\nAI", true, true);
            assertEquals(2, hits.size(), "改行入りワードも通常の OpenAI に一致する");
            for (SearchHit hit : hits) {
                assertEquals("OpenAI", hit.getMatchedText(),
                        "ヒットの表示文字列から改行は取り除かれる");
            }
        }
    }

    @Test
    void noHitsForMissingOrEmptyWord() throws IOException {
        try (PdfDocument doc = loadTextPdf(2)) {
            assertTrue(service.search(doc, "zebra", false, false).isEmpty());
            assertTrue(service.search(doc, "", false, false).isEmpty());
            assertTrue(service.search(doc, null, false, false).isEmpty());
        }
    }
}
