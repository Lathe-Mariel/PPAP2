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

package com.ppap2.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationFreeText;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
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

    /**
     * 長い本文は注釈の幅で折り返され、glyph が appearance の BBox 内に収まる
     * （Acrobat で先頭部分しか表示されない不具合の回帰テスト）。
     */
    @Test
    void longTextIsWrappedInsideAppearanceWidth() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("wrap-source.pdf"), 1);
        Path saved = tempDir.resolve("wrap-saved.pdf");
        String longText = "SPDXは2021年にISO/IEC 5962として国際標準となりました。"
                + "2026年12月に改訂が行われ、SPDX 3.0に対応する ISO/IEC 5962:2026が"
                + "発行される予定です。";

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            doc.getPage(0).getAnnotations().add(new TextMemoAnnotation(
                    new Rectangle2D(80, 600, 80, 200), longText,
                    Color.rgb(220, 40, 40), TextMemoAnnotation.FONT_GOTHIC, 10f));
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
            String content = appearanceContent(memo);
            assertNotNull(content);
            assertTrue(lineTransformCount(content) > 1,
                    "長い本文は複数行に折り返される: " + lineTransformCount(content));
            PDAppearanceStream form = new PDAppearanceStream(normalStream(memo));
            assertEquals(80, form.getBBox().getWidth(), 0.5, "BBox の幅は注釈の幅");
            double bboxWidth = form.getBBox().getWidth();
            double maxX = maxPathX(content);
            assertTrue(maxX <= bboxWidth + 1.5,
                    "glyph が BBox の幅からはみ出さない（maxX=" + maxX
                            + ", width=" + bboxWidth + "）");
        }
    }

    /**
     * 枠が折り返した本文に足りない場合は、保存時に枠を広げて全行を表示する
     * （Acrobat のテキストボックスと同じく内容に合わせて高さが決まる）。
     */
    @Test
    void textIsFittedByGrowingBoxOnSave() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("grow-source.pdf"), 1);
        Path saved = tempDir.resolve("grow-saved.pdf");
        String longText = "このテキストメモは枠より長い本文を持つため、保存時に枠が"
                + "広がらないと Acrobat で末尾の行が切り落とされてしまう。";

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            TextMemoAnnotation memo = new TextMemoAnnotation(
                    new Rectangle2D(80, 600, 80, 30), longText,
                    Color.rgb(220, 40, 40), TextMemoAnnotation.FONT_GOTHIC, 10f);
            doc.getPage(0).getAnnotations().add(memo);
            doc.getLock().writeLock().lock();
            try {
                new PdfAnnotationWriter(doc.getPdDocument()).apply(doc);
            } finally {
                doc.getLock().writeLock().unlock();
            }
            assertTrue(memo.getBounds().getHeight() > 30,
                    "本文が収まるよう枠の高さが広がる: " + memo.getBounds());
            new PdfBoxDocumentAdapter().save(doc, saved);
            PdfAnnotationWriter.markAllClean(doc);
        }

        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            PDAnnotationFreeText memo = findFreeText(pd);
            assertNotNull(memo);
            assertTrue(memo.getRectangle().getHeight() > 30,
                    "保存PDFの /Rect も広がっている");
            String content = appearanceContent(memo);
            assertNotNull(content);
            assertTrue(minPathY(content) >= -1,
                    "末尾の行が BBox の下にはみ出さない（minY=" + minPathY(content) + "）");
        }
    }

    /** CR / CRLF も改行として扱い、行数へ反映する。 */
    @Test
    void carriageReturnStartsNewLine() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("cr-source.pdf"), 1);
        Path saved = tempDir.resolve("cr-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            doc.getPage(0).getAnnotations().add(new TextMemoAnnotation(
                    new Rectangle2D(80, 600, 200, 100), "一行目\r二行目\r\n三行目",
                    Color.rgb(30, 90, 220), TextMemoAnnotation.FONT_GOTHIC, 12f));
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
            String content = appearanceContent(memo);
            assertNotNull(content);
            assertEquals(3, lineTransformCount(content),
                    "CR・CRLF がそれぞれ改行として扱われる");
        }
    }

    /** パス描画命令（m/l/c）の Y 座標の最小値。 */
    private static double minPathY(String content) {
        List<Double> ys = new ArrayList<>();
        for (String line : content.split("\n")) {
            String[] p = line.trim().split("\\s+");
            if (p.length < 2) {
                continue;
            }
            String op = p[p.length - 1];
            try {
                if ("m".equals(op) || "l".equals(op)) {
                    ys.add(Double.parseDouble(p[1]));
                } else if ("c".equals(op) && p.length >= 7) {
                    ys.add(Double.parseDouble(p[1]));
                    ys.add(Double.parseDouble(p[3]));
                    ys.add(Double.parseDouble(p[5]));
                }
            } catch (NumberFormatException ignore) {
                // 数値でない行はパス命令ではない
            }
        }
        return ys.stream().mapToDouble(Double::doubleValue).min().orElse(0);
    }

    /** appearance 内容中のテキスト行列（1行ごとの cm）の数。 */
    private static int lineTransformCount(String content) {
        int count = 0;
        for (String line : content.split("\n")) {
            if (line.endsWith(" cm")) {
                count++;
            }
        }
        return count;
    }

    /** パス描画命令（m/l/c）の X 座標の最大値。 */
    private static double maxPathX(String content) {
        List<Double> xs = new ArrayList<>();
        for (String line : content.split("\n")) {
            String[] p = line.trim().split("\\s+");
            if (p.length < 2) {
                continue;
            }
            String op = p[p.length - 1];
            try {
                if ("m".equals(op) || "l".equals(op)) {
                    xs.add(Double.parseDouble(p[0]));
                } else if ("c".equals(op) && p.length >= 7) {
                    xs.add(Double.parseDouble(p[0]));
                    xs.add(Double.parseDouble(p[2]));
                    xs.add(Double.parseDouble(p[4]));
                }
            } catch (NumberFormatException ignore) {
                // 数値でない行はパス命令ではない
            }
        }
        return xs.stream().mapToDouble(Double::doubleValue).max().orElse(0);
    }

    /** annotation の normal appearance ストリーム。 */
    private static COSStream normalStream(PDAnnotation annotation) {
        COSBase apBase = annotation.getCOSObject().getDictionaryObject(COSName.AP);
        if (apBase instanceof COSDictionary ap
                && ap.getDictionaryObject(COSName.N) instanceof COSStream stream) {
            return stream;
        }
        throw new AssertionError("normal appearance stream が無い");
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
