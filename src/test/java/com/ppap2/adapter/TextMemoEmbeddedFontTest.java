package com.ppap2.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationFreeText;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.model.PdfDocument;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * テキストメモの埋め込みフォントの構造検証。
 *
 * <p>改修: PDFBox標準のサブセット埋め込みはAcrobatで「保存された埋め込み
 * フォントを抽出できない」警告が出るため、PdfFontResolver が自前で
 * cmap付きサブセットを作り /CIDSet を付けて埋め込む。このテストは
 * その構造（cmap・OS/2 v0・CIDSet）を検証する。</p>
 */
class TextMemoEmbeddedFontTest {

    @TempDir
    Path tempDir;

    @Test
    void embeddedSubsetFontHasCmapOs2v0AndCidSet() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("source.pdf"), 1);
        Path saved = tempDir.resolve("saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            doc.getPage(0).getAnnotations().add(new TextMemoAnnotation(
                    new Rectangle2D(80, 640, 200, 30),
                    "これは日本語テキストメモのテストです",
                    Color.rgb(220, 40, 40), TextMemoAnnotation.FONT_GOTHIC, 12f));
            doc.getLock().writeLock().lock();
            try {
                new PdfAnnotationWriter(doc.getPdDocument()).apply(doc);
            } finally {
                doc.getLock().writeLock().unlock();
            }
            new PdfBoxDocumentAdapter().save(doc, saved);
            PdfAnnotationWriter.markAllClean(doc);
        }

        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            PDAnnotationFreeText memo = null;
            for (PDAnnotation ann : pd.getPage(0).getAnnotations()) {
                if (ann instanceof PDAnnotationFreeText ft) {
                    memo = ft;
                }
            }
            assertNotNull(memo, "テキストメモが保存されている");

            COSDictionary font = appearanceFont(memo);
            assertNotNull(font, "appearance にフォントが埋め込まれている");

            COSBase descendantsBase = font.getDictionaryObject(COSName.DESCENDANT_FONTS);
            COSDictionary cidFont = descendantsBase instanceof COSArray descendants
                    ? descendants.getObject(0) instanceof COSDictionary d ? d : null
                    : null;
            COSBase descriptorBase = cidFont == null ? null
                    : cidFont.getDictionaryObject(COSName.FONT_DESC);
            COSDictionary descriptor = descriptorBase instanceof COSDictionary dd ? dd : null;
            assertNotNull(descriptor, "FontDescriptor がある");

            // Acrobat の抽出要件: サブセットCIDフォントには /CIDSet が必須
            assertNotNull(descriptor.getDictionaryObject(COSName.getPDFName("CIDSet")),
                    "FontDescriptor に /CIDSet がある");

            // Acrobat の抽出要件: TrueType フォントには cmap テーブルが必須
            // （PDFBox標準サブセットは cmap を書かない）
            COSStream fontFile = descriptor.getDictionaryObject(COSName.FONT_FILE2)
                    instanceof COSStream ff ? ff : null;
            assertNotNull(fontFile, "FontFile2 が埋め込まれている");
            byte[] ttf = fontFile.createInputStream().readAllBytes();
            List<String> tables = tableTags(ttf);
            assertTrue(tables.contains("cmap"), "サブセットフォントに cmap がある: " + tables);

            // OS/2 は version 0 として完全な78バイトで書かれていること
            // （TTFSubsetter は元フォントの version のまま書きつつ長さを78に固定するため、
            //  そのままだと version 4/5 のフォントで不正なテーブルになる）
            int os2Offset = tableOffset(ttf, "OS/2");
            assertTrue(os2Offset > 0, "サブセットフォントに OS/2 がある: " + tables);
            assertEquals(0, ((ttf[os2Offset] & 0xFF) << 8) | (ttf[os2Offset + 1] & 0xFF),
                    "OS/2 の version は 0 に書き換えられている");

            // テキストの色は /DA に保存されている（境界線色 /C はカラーなしのため）
            String da = memo.getDefaultAppearance();
            assertNotNull(da);
            assertTrue(da.contains("rg"), "DA にテキスト色がある: " + da);
        }
    }

    @Test
    void emptyTextMemoEmbedsNoFont() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("empty-source.pdf"), 1);
        Path saved = tempDir.resolve("empty-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            doc.getPage(0).getAnnotations().add(new TextMemoAnnotation(
                    new Rectangle2D(80, 640, 200, 30), "", Color.rgb(220, 40, 40),
                    TextMemoAnnotation.FONT_GOTHIC, 12f));
            doc.getLock().writeLock().lock();
            try {
                new PdfAnnotationWriter(doc.getPdDocument()).apply(doc);
            } finally {
                doc.getLock().writeLock().unlock();
            }
            new PdfBoxDocumentAdapter().save(doc, saved);
            PdfAnnotationWriter.markAllClean(doc);
        }

        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            for (PDPage page : pd.getPages()) {
                for (PDAnnotation ann : page.getAnnotations()) {
                    if (ann instanceof PDAnnotationFreeText) {
                        assertEquals(null, appearanceFont(ann),
                                "本文が空のメモはフォントを埋め込まない");
                    }
                }
            }
        }
    }

    /** annotation の appearance 内のフォント辞書（無い場合は null）。 */
    private static COSDictionary appearanceFont(PDAnnotation annotation) {
        COSBase apBase = annotation.getCOSObject().getDictionaryObject(COSName.AP);
        if (!(apBase instanceof COSDictionary ap)) {
            return null;
        }
        if (!(ap.getDictionaryObject(COSName.N) instanceof COSStream stream)) {
            return null;
        }
        COSBase resBase = stream.getDictionaryObject(COSName.RESOURCES);
        if (!(resBase instanceof COSDictionary resources)) {
            return null;
        }
        COSBase fontsBase = resources.getDictionaryObject(COSName.FONT);
        if (!(fontsBase instanceof COSDictionary fonts) || fonts.size() == 0) {
            return null;
        }
        for (var entry : fonts.entrySet()) {
            COSBase font = fonts.getDictionaryObject(entry.getKey());
            if (font instanceof COSDictionary dict) {
                return dict;
            }
        }
        return null;
    }

    /** TTFのテーブルディレクトリのタグ一覧。 */
    private static List<String> tableTags(byte[] ttf) {
        int numTables = ((ttf[4] & 0xFF) << 8) | (ttf[5] & 0xFF);
        java.util.List<String> tags = new java.util.ArrayList<>();
        for (int i = 0; i < numTables; i++) {
            tags.add(new String(ttf, 12 + i * 16, 4, java.nio.charset.StandardCharsets.US_ASCII));
        }
        return tags;
    }

    /** TTF内の指定タグのデータオフセット（無い場合は -1）。 */
    private static int tableOffset(byte[] ttf, String tag) {
        int numTables = ((ttf[4] & 0xFF) << 8) | (ttf[5] & 0xFF);
        for (int i = 0; i < numTables; i++) {
            int entry = 12 + i * 16;
            if (tag.equals(new String(ttf, entry, 4, java.nio.charset.StandardCharsets.US_ASCII))) {
                return ((ttf[entry + 8] & 0xFF) << 24) | ((ttf[entry + 9] & 0xFF) << 16)
                        | ((ttf[entry + 10] & 0xFF) << 8) | (ttf[entry + 11] & 0xFF);
            }
        }
        return -1;
    }
}
