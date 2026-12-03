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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSFloat;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationFreeText;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.model.PdfDocument;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * テキストメモの既定の境界線スタイル（改修）を検証する。
 *
 * <p>Acrobat の「テキストボックスのプロパティ」の「スタイル」は /BS を参照し、
 * 「境界線なし」は {@code /BS << /W 0 >>} と {@code /Border [0 0 0]} で表す。
 * PPAP2 の「テキスト」ツールで生成したオブジェクトも、Acrobat で
 * 「スタイル: 境界線なし」と表示されるようにする。</p>
 */
class TextMemoDefaultStyleTest {

    private static final Color RED = Color.rgb(220, 40, 40);

    @TempDir
    Path tempDir;

    @Test
    void newTextMemoIsSavedAsNoBorderStyle() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("source.pdf"), 1);
        Path saved = tempDir.resolve("saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            doc.getPage(0).getAnnotations().add(new TextMemoAnnotation(
                    new Rectangle2D(80, 640, 160, 30), "本文", RED,
                    TextMemoAnnotation.FONT_GOTHIC, 12f));
            save(doc, saved);
        }

        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            PDAnnotationFreeText memo = findFreeText(pd);
            assertNotNull(memo, "テキストメモが保存されている");

            COSDictionary dict = memo.getCOSObject();
            COSDictionary bs = (COSDictionary) dict.getDictionaryObject(COSName.BS);
            assertNotNull(bs, "Acrobat の「境界線なし」を表す /BS が書かれる");
            assertEquals(0f, new PDBorderStyleDictionary(bs).getWidth(), 0.001,
                    "/BS /W 0（境界線なし）");
            assertNull(dict.getDictionaryObject(COSName.C), "境界線色を書かない");
            assertNull(dict.getDictionaryObject(COSName.IC), "塗りつぶし色を書かない");
            assertNull(dict.getDictionaryObject(PdfAnnotationReader.KEY_BORDER_STYLE),
                    "境界線スタイルのカスタムキーを書かない");

            COSArray border = memo.getBorder();
            assertNotNull(border, "Acrobat と同じ /Border [0 0 0] を書く");
            assertEquals(3, border.size());
            assertEquals(0, border.getInt(0));
            assertEquals(0, border.getInt(1));
            assertEquals(0, border.getInt(2));
        }

        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            TextMemoAnnotation memo = findMemo(reloaded);
            assertEquals(TextMemoAnnotation.BorderStyle.NONE, memo.getBorderStyle(),
                    "再読込しても境界線なし");
            assertNull(memo.getBorderColor());
        }
    }

    @Test
    void acrobatNoBorderMemoStaysNoBorderWhenEdited() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("acrobat.pdf"), 1);
        Path saved = tempDir.resolve("acrobat-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            // Acrobat が生成した「境界線なし」のテキストボックス
            doc.getPage(0).getPdPage().getAnnotations().add(acrobatNoBorderMemo());
            new PdfAnnotationReader().read(doc);
            findMemo(doc).setText("編集後");
            save(doc, saved);
        }

        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            PDAnnotationFreeText memo = findFreeText(pd);
            COSDictionary bs = (COSDictionary) memo.getCOSObject()
                    .getDictionaryObject(COSName.BS);
            assertNotNull(bs);
            assertEquals(0f, new PDBorderStyleDictionary(bs).getWidth(), 0.001,
                    "編集後も「境界線なし」を維持する");
        }
    }

    @Test
    void memoWithBorderWritesStandardStyle() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("border.pdf"), 1);
        Path saved = tempDir.resolve("border-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            TextMemoAnnotation memo = new TextMemoAnnotation(
                    new Rectangle2D(80, 640, 160, 30), "枠あり", RED,
                    TextMemoAnnotation.FONT_GOTHIC, 12f);
            memo.setBorderColor(RED);
            memo.setBorderStyle(TextMemoAnnotation.BorderStyle.SOLID);
            doc.getPage(0).getAnnotations().add(memo);
            save(doc, saved);
        }

        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            PDAnnotationFreeText memo = findFreeText(pd);
            COSDictionary bs = (COSDictionary) memo.getCOSObject()
                    .getDictionaryObject(COSName.BS);
            assertNotNull(bs, "境界線ありは /BS を書く");
            assertEquals(1f, new PDBorderStyleDictionary(bs).getWidth(), 0.001,
                    "/BS /W 1（PPAP2 の描画幅）");
            assertEquals(PDBorderStyleDictionary.STYLE_SOLID,
                    new PDBorderStyleDictionary(bs).getStyle(),
                    "/S /S（実線）");
            COSArray border = (COSArray) memo.getCOSObject()
                    .getDictionaryObject(COSName.BORDER);
            assertNotNull(border);
            assertEquals(1, border.getInt(2), "/Border の線幅も 1");
        }
    }

    @Test
    void acrobatDashedBorderStyleIsReadFromStandardBs() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("acrobat-dash.pdf"), 1);

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PDAnnotationFreeText acrobat = new PDAnnotationFreeText();
            acrobat.setRectangle(new PDRectangle(80, 640, 160, 30));
            acrobat.setContents("一点鎖線の枠");
            // Acrobat の FreeText: /C=背景色, /DA の色=境界線色, /DS の色=テキスト色
            COSArray background = new COSArray();
            background.add(new COSFloat(1f));
            background.add(new COSFloat(1f));
            background.add(new COSFloat(0f));
            acrobat.getCOSObject().setItem(COSName.C, background);
            acrobat.setDefaultAppearance("/Helv 8 Tf 0.078431375 0.50980395 0.23529412 rg");
            acrobat.setDefaultStyleString(
                    "font-family:Arial; font-size:8pt; text-align:left; color:#FA3237");
            // Acrobat の「スタイル: 破線」＋一点鎖線相当のダッシュパターン（カスタムキー無し）
            PDBorderStyleDictionary bs = new PDBorderStyleDictionary();
            bs.setWidth(1f);
            bs.setStyle(PDBorderStyleDictionary.STYLE_DASHED);
            COSArray dash = new COSArray();
            for (float length : new float[]{5, 2, 1, 2}) {
                dash.add(new COSFloat(length));
            }
            bs.setDashStyle(dash);
            acrobat.getCOSObject().setItem(COSName.BS, bs);
            doc.getPage(0).getPdPage().getAnnotations().add(acrobat);

            new PdfAnnotationReader().read(doc);
            TextMemoAnnotation memo = findMemo(doc);
            assertNotNull(memo.getBorderColor(), "/DA の色（境界線色）が読み込まれる");
            assertEquals(20, memo.getBorderColor().getRed() * 255, 0.5);
            assertEquals(130, memo.getBorderColor().getGreen() * 255, 0.5);
            assertEquals(60, memo.getBorderColor().getBlue() * 255, 0.5);
            assertNotNull(memo.getFillColor(), "/C（背景色）が読み込まれる");
            assertEquals(255, memo.getFillColor().getRed() * 255, 0.5);
            assertEquals(255, memo.getFillColor().getGreen() * 255, 0.5);
            assertEquals(0, memo.getFillColor().getBlue() * 255, 0.5);
            assertEquals(250, memo.getColor().getRed() * 255, 0.5,
                    "/DS の color（テキスト色）が読み込まれる");
            assertEquals(50, memo.getColor().getGreen() * 255, 0.5);
            assertEquals(TextMemoAnnotation.BorderStyle.DASH_DOT, memo.getBorderStyle(),
                    "標準の /BS /S /D と /D の長さから一点鎖線として読み込まれる");
        }
    }

    @Test
    void oldPpapMemoIsMigratedToAcrobatColorMappingOnSave() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("old-map.pdf"), 1);
        Path saved = tempDir.resolve("old-map-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            // 旧 PPAP2: /C=境界線色（青）・/DA=テキスト色（赤）・/DS なし
            PDAnnotationFreeText old = new PDAnnotationFreeText();
            old.setRectangle(new PDRectangle(80, 640, 160, 30));
            old.setContents("旧メモ");
            old.getCOSObject().setString(PdfAnnotationReader.KEY_FONT,
                    TextMemoAnnotation.FONT_GOTHIC);
            old.setDefaultAppearance("/Helv 8.0 Tf 0.8627451 0.15686275 0.15686275 rg");
            COSArray border = new COSArray();
            border.add(new COSFloat(0f));
            border.add(new COSFloat(128f / 255f));
            border.add(new COSFloat(1f));
            old.getCOSObject().setItem(COSName.C, border);
            doc.getPage(0).getPdPage().getAnnotations().add(old);

            new PdfAnnotationReader().read(doc);
            TextMemoAnnotation memo = findMemo(doc);
            assertEquals(128, memo.getBorderColor().getGreen() * 255, 0.5,
                    "旧ファイルの /C は境界線色として読む");
            assertEquals(220, memo.getColor().getRed() * 255, 0.5,
                    "旧ファイルの /DA の色はテキスト色として読む");

            // 未編集でも Acrobat 互換の色の持ち方へ移行される
            save(doc, saved);
        }

        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            PDAnnotationFreeText memo = findFreeText(pd);
            COSDictionary dict = memo.getCOSObject();
            assertNull(dict.getDictionaryObject(COSName.C), "塗りつぶしなしのため /C を書かない");
            assertNotNull(dict.getString(COSName.DS), "Acrobat 用の /DS が追加される");
            assertTrue(memo.getDefaultAppearance().contains("0.5019608"),
                    "境界線色は /DA の最後の色（青）へ移行される: "
                            + memo.getDefaultAppearance());
        }

        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            TextMemoAnnotation memo = findMemo(reloaded);
            assertEquals(128, memo.getBorderColor().getGreen() * 255, 0.5,
                    "移行後も境界線色が復元される");
            assertEquals(220, memo.getColor().getRed() * 255, 0.5,
                    "移行後もテキスト色が復元される");
        }
    }

    /** Acrobat と同じ「境界線なし」テキストボックス（/BS /W 0・/Border [0 0 0]）。 */
    private static PDAnnotationFreeText acrobatNoBorderMemo() {
        PDAnnotationFreeText memo = new PDAnnotationFreeText();
        memo.setRectangle(new PDRectangle(80, 640, 160, 30));
        memo.setContents("既存の本文");
        memo.setDefaultAppearance("/Helv 12 Tf 0 0 0 rg");
        PDBorderStyleDictionary bs = new PDBorderStyleDictionary();
        bs.setWidth(0);
        memo.getCOSObject().setItem(COSName.BS, bs);
        COSArray border = new COSArray();
        border.add(org.apache.pdfbox.cos.COSInteger.ZERO);
        border.add(org.apache.pdfbox.cos.COSInteger.ZERO);
        border.add(org.apache.pdfbox.cos.COSInteger.ZERO);
        memo.setBorder(border);
        return memo;
    }

    private static void save(PdfDocument doc, Path file) throws IOException {
        doc.getLock().writeLock().lock();
        try {
            new PdfAnnotationWriter(doc.getPdDocument()).apply(doc);
        } finally {
            doc.getLock().writeLock().unlock();
        }
        new PdfBoxDocumentAdapter().save(doc, file);
        PdfAnnotationWriter.markAllClean(doc);
    }

    private static TextMemoAnnotation findMemo(PdfDocument doc) {
        for (var a : doc.getPage(0).getAnnotations()) {
            if (a instanceof TextMemoAnnotation memo) {
                return memo;
            }
        }
        return null;
    }

    private static PDAnnotationFreeText findFreeText(PDDocument pd) throws IOException {
        for (PDPage page : pd.getPages()) {
            for (PDAnnotation annotation : page.getAnnotations()) {
                if (annotation instanceof PDAnnotationFreeText memo) {
                    return memo;
                }
            }
        }
        return null;
    }
}
