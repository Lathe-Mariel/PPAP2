package com.ppap2.adapter;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import org.apache.pdfbox.Loader;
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
 * テキストメモの appearance の検証。
 *
 * <p>Acrobat の埋め込みフォント警告・表示崩れを避けるため、appearance は
 * フォントを埋め込まず、グリフのベクターアウトラインで描画する。
 * appearance にフォントリソースが無く、パス描画命令（m/l/c/f）が含まれることを確認する。</p>
 */
class TextMemoOutlineAppearanceTest {

    @TempDir
    Path tempDir;

    @Test
    void outlineAppearanceHasNoEmbeddedFont() throws IOException {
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
            PDAnnotationFreeText memo = findFreeText(pd);
            assertNotNull(memo, "テキストメモが保存されている");

            assertNull(appearanceFont(memo), "appearance にフォントを埋め込まない");

            String content = appearanceContent(memo);
            assertNotNull(content);
            assertTrue(content.contains(" m\n"), "アウトラインの moveto がある: " + content);
            assertTrue(content.contains(" c\n"), "アウトラインの曲線がある");
            assertTrue(content.contains("f\n"), "アウトラインを塗りつぶしている");
            assertFalse(content.contains("Tj"), "テキスト描画命令を使わない");
            assertFalse(content.contains("BT\n"), "テキストオブジェクトを使わない");

            String da = memo.getDefaultAppearance();
            assertNotNull(da);
            assertTrue(da.contains("/Helv"), "DA は標準フォントを使う: " + da);
            assertTrue(da.contains("rg"), "DA にテキスト色がある");
        }
    }

    @Test
    void emptyTextMemoHasNoOutline() throws IOException {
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
            PDAnnotationFreeText memo = findFreeText(pd);
            assertNotNull(memo);
            assertNull(appearanceFont(memo), "空メモはフォントを持たない");
            String content = appearanceContent(memo);
            assertNotNull(content);
            assertFalse(content.contains("f\n"), "空メモは塗りつぶしパスを持たない");
        }
    }

    @Test
    void oldPpap2MemoIsRepairedToOutlineWithoutEdit() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("old-source.pdf"), 1);
        Path saved = tempDir.resolve("old-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            // 旧バージョンが保存した PPAP2 製テキストメモを模擬する
            // （/PPAP2Font 付き・埋め込みフォントの appearance を持つ）
            PDAnnotationFreeText old = new PDAnnotationFreeText();
            old.setRectangle(new org.apache.pdfbox.pdmodel.common.PDRectangle(80, 640, 200, 30));
            old.setContents("旧テキストメモ");
            old.setDefaultAppearance("/F1 12 Tf 1 0 0 rg");
            old.getCOSObject().setString(PdfAnnotationReader.KEY_FONT,
                    TextMemoAnnotation.FONT_GOTHIC);
            old.getCOSObject().setInt(PdfAnnotationReader.KEY_ROT, 0);
            doc.getPage(0).getPdPage().getAnnotations().add(old);

            new PdfAnnotationReader().read(doc);
            doc.getLock().writeLock().lock();
            try {
                // 編集なしでも PPAP2 製メモは outline へ再生成される
                new PdfAnnotationWriter(doc.getPdDocument()).apply(doc);
            } finally {
                doc.getLock().writeLock().unlock();
            }
            new PdfBoxDocumentAdapter().save(doc, saved);
            PdfAnnotationWriter.markAllClean(doc);
        }

        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            PDAnnotationFreeText memo = findFreeText(pd);
            assertNotNull(memo);
            assertNull(appearanceFont(memo), "旧メモもフォント無しのアウトラインへ修復される");
            String content = appearanceContent(memo);
            assertNotNull(content);
            assertTrue(content.contains("m\n"), "アウトラインが生成される");
            assertTrue(content.contains("f\n"), "アウトラインを塗りつぶしている");
        }
    }

    private static PDAnnotationFreeText findFreeText(PDDocument pd) throws IOException {
        for (PDPage page : pd.getPages()) {
            for (PDAnnotation ann : page.getAnnotations()) {
                if (ann instanceof PDAnnotationFreeText ft) {
                    return ft;
                }
            }
        }
        return null;
    }

    /** annotation の appearance 内のフォント辞書（無い場合は null）。 */
    private static COSDictionary appearanceFont(PDAnnotation annotation) throws IOException {
        COSDictionary resources = appearanceResources(annotation);
        if (resources == null) {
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

    private static String appearanceContent(PDAnnotation annotation) throws IOException {
        COSDictionary resources = appearanceResources(annotation);
        if (resources == null) {
            return null;
        }
        COSBase apBase = annotation.getCOSObject().getDictionaryObject(COSName.AP);
        if (!(apBase instanceof COSDictionary ap)) {
            return null;
        }
        if (!(ap.getDictionaryObject(COSName.N) instanceof COSStream stream)) {
            return null;
        }
        try (InputStream in = stream.createInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    private static COSDictionary appearanceResources(PDAnnotation annotation) throws IOException {
        COSBase apBase = annotation.getCOSObject().getDictionaryObject(COSName.AP);
        if (!(apBase instanceof COSDictionary ap)) {
            return null;
        }
        if (!(ap.getDictionaryObject(COSName.N) instanceof COSStream stream)) {
            return null;
        }
        COSBase resBase = stream.getDictionaryObject(COSName.RESOURCES);
        return resBase instanceof COSDictionary resources ? resources : null;
    }
}
