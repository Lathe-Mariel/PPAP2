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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.adapter.TextRectangleExtractor;
import com.ppap2.model.DictionaryEntry;
import com.ppap2.model.DictionaryHit;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.SearchHit;
import com.ppap2.testutil.TestPdfGenerator;

/**
 * NGワード辞書（改修: NGワード辞書対応）の検証。
 * 辞書ファイルの読み込み（複数ファイル・形式の寛容さ）とNG単語の検出を確認する。
 */
class DictionaryServiceTest {

    @TempDir
    Path tempDir;

    private final DictionaryService service =
            new DictionaryService(new TextRectangleExtractor());

    private Path write(String name, String content) throws IOException {
        Path file = tempDir.resolve(name);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    void loadsMultipleFilesReplacementFirst() throws IOException {
        write("a.txt", "高速\tquick\n人工知能\tAI\n");
        write("b.txt", "大規模言語モデル\tOpenAI\n");
        // .txt 以外は辞書として読まない
        write("ignore.md", "無視\tquick\n");

        DictionaryService.LoadResult result = service.load(tempDir);

        assertTrue(result.found());
        assertEquals(2, result.files().size(), "テキストファイルを全て読む");
        assertEquals(List.of(
                new DictionaryEntry("高速", "quick"),
                new DictionaryEntry("人工知能", "AI"),
                new DictionaryEntry("大規模言語モデル", "OpenAI")),
                result.entries(), "行頭が置き換え単語、タブの後ろがNG単語");
    }

    @Test
    void toleratesBomExtraTabsIdeographicSpaceAndDuplicates() throws IOException {
        write("dic.txt", "﻿置換1\t\tNG1\r\n置換2　NG2\r\n\r\n区切りなし\r\n"
                + "置換3\tNG1\r\n");

        DictionaryService.LoadResult result = service.load(tempDir);

        assertEquals(List.of(
                new DictionaryEntry("置換1", "NG1"),
                new DictionaryEntry("置換2", "NG2")),
                result.entries(),
                "BOM・余分なタブ・全角空白区切りを許容し、同じNG単語は1件にする");
    }

    @Test
    void readsShiftJisDictionary() throws IOException {
        Files.write(tempDir.resolve("sjis.txt"),
                "高速\tquick\r\n".getBytes(Charset.forName("MS932")));

        DictionaryService.LoadResult result = service.load(tempDir);

        assertEquals(List.of(new DictionaryEntry("高速", "quick")),
                result.entries(), "UTF-8でない辞書もMS932として読む");
    }

    @Test
    void missingDirectoryIsReported() {
        DictionaryService.LoadResult result =
                service.load(tempDir.resolve("no-such-directory"));

        assertFalse(result.found());
        assertNull(result.directory());
        assertTrue(result.entries().isEmpty());
        assertTrue(result.files().isEmpty());
    }

    @Test
    void systemPropertyOverridesDirectory() throws IOException {
        Path dictionary = tempDir.resolve("custom-dict");
        Files.createDirectories(dictionary);
        write("custom-dict/dic.txt", "高速\tquick\n");
        String previous = System.getProperty(DictionaryService.DIRECTORY_PROPERTY);
        System.setProperty(DictionaryService.DIRECTORY_PROPERTY, dictionary.toString());
        try {
            assertEquals(dictionary.toAbsolutePath().normalize(),
                    service.resolveDirectory(),
                    "システムプロパティで辞書ディレクトリを指定できる");
            assertEquals(1, service.load().entries().size());
        } finally {
            if (previous == null) {
                System.clearProperty(DictionaryService.DIRECTORY_PROPERTY);
            } else {
                System.setProperty(DictionaryService.DIRECTORY_PROPERTY, previous);
            }
        }
    }

    @Test
    void detectsNgWordsWithCountsInFirstAppearanceOrder() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(
                tempDir.resolve("dictionary.pdf"), 2);
        List<DictionaryEntry> entries = List.of(
                new DictionaryEntry("高速", "quick"),
                new DictionaryEntry("大規模言語モデル", "OpenAI"),
                new DictionaryEntry("人工知能", "AI"));
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            List<DictionaryHit> hits = service.find(doc, entries);

            assertEquals(3, hits.size(), "NG単語ごとに1件へまとめる");
            assertEquals("quick", hits.get(0).ngWord(), "初出順に並べる");
            assertEquals("高速", hits.get(0).replacement());
            assertEquals(2, hits.get(0).count(), "2ページ分の出現回数");
            assertEquals(0, hits.get(0).firstPageIndex());
            // ハイライト用に一致箇所をページ順・位置順で保持する
            assertEquals(List.of(0, 1), hits.get(0).occurrences().stream()
                    .map(SearchHit::getPageIndex).toList());
            for (SearchHit occurrence : hits.get(0).occurrences()) {
                assertTrue(occurrence.getBounds().getWidth() > 0);
                assertTrue(occurrence.getBounds().getHeight() > 0);
                assertEquals("quick", occurrence.getMatchedText());
            }

            assertEquals("OpenAI", hits.get(1).ngWord());
            assertEquals(4, hits.get(1).count(), "1ページに2回・2ページで4回");

            assertEquals("AI", hits.get(2).ngWord());
            assertEquals(4, hits.get(2).count(),
                    "OpenAI 内の AI は長い NG 単語へ吸収される");
        }
    }

    @Test
    void longestEntryWinsOverShorterEntry() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(
                tempDir.resolve("longest.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            List<DictionaryHit> hits = service.find(doc, List.of(
                    new DictionaryEntry("人工知能", "AI"),
                    new DictionaryEntry("大規模言語モデル", "OpenAI")));

            assertEquals(2, hits.size());
            assertEquals("OpenAI", hits.get(0).ngWord());
            assertEquals(2, hits.get(0).count(), "OpenAI の2箇所");
            assertEquals("AI", hits.get(1).ngWord());
            assertEquals(2, hits.get(1).count(), "単独の AI は2箇所");
        }
    }

    @Test
    void occurrencesKeepPerLineBoundsForWrappedWord() throws IOException {
        Path pdf = TestPdfGenerator.generateSplitWordTwoColumnPdf(
                tempDir.resolve("wrapped-dictionary.pdf"));
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            List<DictionaryHit> hits = service.find(doc,
                    List.of(new DictionaryEntry("人工知能", "OpenAI")));

            assertEquals(1, hits.size());
            SearchHit occurrence = hits.get(0).occurrences().get(0);
            assertEquals(0, occurrence.getPageIndex());
            assertEquals("OpenAI", occurrence.getMatchedText());
            assertEquals(2, occurrence.getSegments().size(),
                    "行をまたぐ一致は行ごとの矩形で保持する");
            assertTrue(occurrence.getBounds().getMaxX() < 300,
                    "ヒット矩形が右段へ広がらないこと");
        }
    }

    @Test
    void distinguishesCaseAndWidth() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(
                tempDir.resolve("case-width.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            // 大文字・全角表記のNG単語は、小文字・半角の本文に一致しない
            assertTrue(service.find(doc, List.of(
                    new DictionaryEntry("大規模言語モデル", "ＯＰＥＮＡＩ"),
                    new DictionaryEntry("高速", "QUICK"))).isEmpty(),
                    "大文字小文字・全角半角を区別する");

            // 辞書と同じ表記のNG単語だけが一致する（大小の異なる2件は別物）
            List<DictionaryHit> hits = service.find(doc, List.of(
                    new DictionaryEntry("高速", "quick"),
                    new DictionaryEntry("高速2", "QUICK"),
                    new DictionaryEntry("大規模言語モデル", "OpenAI")));

            assertEquals(2, hits.size());
            assertEquals("quick", hits.get(0).ngWord(), "初出順");
            assertEquals(1, hits.get(0).count());
            assertEquals("OpenAI", hits.get(1).ngWord());
            assertEquals(2, hits.get(1).count());
        }
    }

    @Test
    void keepsCaseAndWidthVariantsAsSeparateEntries() throws IOException {
        write("variants.txt", "置換1\tAI\n置換2\tai\n置換3\tＡＩ\n");

        DictionaryService.LoadResult result = service.load(tempDir);

        assertEquals(3, result.entries().size(),
                "大小・全半角の違いは別のNG単語として扱う");
    }

    @Test
    void emptyInputsReturnNoHits() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(
                tempDir.resolve("empty.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            assertTrue(service.find(doc, List.of()).isEmpty());
            assertTrue(service.find(null, List.of(
                    new DictionaryEntry("高速", "quick"))).isEmpty());
        }
    }
}
