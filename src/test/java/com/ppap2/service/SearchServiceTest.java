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
    void noHitsForMissingOrEmptyWord() throws IOException {
        try (PdfDocument doc = loadTextPdf(2)) {
            assertTrue(service.search(doc, "zebra", false, false).isEmpty());
            assertTrue(service.search(doc, "", false, false).isEmpty());
            assertTrue(service.search(doc, null, false, false).isEmpty());
        }
    }
}
