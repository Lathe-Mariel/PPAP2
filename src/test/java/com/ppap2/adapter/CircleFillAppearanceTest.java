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
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSNumber;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.color.PDColor;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationCircle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.PdfDocument;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 円（Circle）の塗りつぶし色と Acrobat Reader 互換の描画（改修）を検証する。
 *
 * <p>参照: {@code user_test/A1.pdf} の Acrobat 製 Circle は /IC（塗りつぶし色）を
 * 持ち、/Rect から 1pt 内側の楕円を塗りつぶしてから枠線を描く（演算子 b）。
 * ここでは /IC の読み書き、appearance の塗り・内側余白・線幅を確認する。</p>
 */
class CircleFillAppearanceTest {

    private static final float RECT_X = 100;
    private static final float RECT_Y = 500;
    private static final float RECT_W = 60;
    private static final float RECT_H = 40;

    private static final Color RED = Color.rgb(250, 50, 55);
    private static final Color GREEN = Color.rgb(20, 130, 60);
    private static final Color BLUE = Color.rgb(30, 90, 220);

    @TempDir
    Path tempDir;

    @Test
    void acrobatCircleFillColorIsReadFromIc() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("source.pdf"), 1);

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            doc.getPage(0).getPdPage().getAnnotations().add(acrobatCircle(GREEN));
            new PdfAnnotationReader().read(doc);

            CircleAnnotation circle = findCircle(doc);
            assertNotNull(circle, "Acrobat 製の円が読み込まれる");
            assertNotNull(circle.getFillColor(), "塗りつぶし色 /IC が読み込まれる");
            assertChannel(GREEN, circle.getFillColor());
            assertEquals(0.2f, circle.getStrokeWidth(), 0.001,
                    "Acrobat の細い線幅 /BS /W 0.2 をそのまま読む");
        }
    }

    @Test
    void fillColorAndAcrobatInsetAreWrittenToAppearance() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("fill-source.pdf"), 1);
        Path saved = tempDir.resolve("fill-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            doc.getPage(0).getPdPage().getAnnotations().add(acrobatCircle(GREEN));
            new PdfAnnotationReader().read(doc);
            // 塗りつぶし色を変更すると appearance が再生成される
            findCircle(doc).setFillColor(BLUE);
            save(doc, saved);
        }

        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            PDAnnotationCircle circle = findPdCircle(pd);
            assertNotNull(circle, "円が保存されている");

            assertEquals(BLUE.getRed(), channel(circle, COSName.IC, 0), 0.01,
                    "/IC に変更後の塗りつぶし色が保存される");
            assertEquals(BLUE.getGreen(), channel(circle, COSName.IC, 1), 0.01);
            assertEquals(BLUE.getBlue(), channel(circle, COSName.IC, 2), 0.01);
            assertEquals(0.2f, borderWidth(circle), 0.001,
                    "Acrobat の線幅 0.2 を 0.3 へ太らせない");

            String content = appearanceContent(circle);
            assertNotNull(content);
            assertEquals(0.2, lastNumberWithOperator(content, "w"), 0.001,
                    "appearance の線幅も /BS /W と同じ 0.2");
            double[] move = firstMove(content);
            assertEquals(1, move[0], 0.01,
                    "楕円の左端は /Rect から 1pt 内側（中心x=30、半径29）");
            assertEquals(RECT_H / 2, move[1], 0.01);
            // 非ストローク色（塗りつぶし色）が設定されている
            assertFillColor(content, BLUE);
            assertTrue(content.trim().endsWith("b"),
                    "Acrobat と同じ「閉じて塗りつぶし＋枠線」（b）で描く: " + content);
        }
    }

    @Test
    void circleWithoutFillColorIsStrokedOnly() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("nofill-source.pdf"), 1);
        Path saved = tempDir.resolve("nofill-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            doc.getPage(0).getAnnotations().add(new CircleAnnotation(
                    new Rectangle2D(RECT_X, RECT_Y, RECT_W, RECT_H), RED, 2f));
            save(doc, saved);
        }

        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            PDAnnotationCircle circle = findPdCircle(pd);
            assertNotNull(circle);
            assertNull(circle.getCOSObject().getDictionaryObject(COSName.IC),
                    "塗りつぶしなしは /IC を書かない");
            String content = appearanceContent(circle);
            assertNotNull(content);
            assertFalse(content.contains(" rg\n"), "塗りつぶし色の指定を書かない: " + content);
            assertTrue(content.trim().endsWith("S"), "枠線のみ描く: " + content);
        }
    }

    /** annotation を PDF へ反映（appearance 再生成）してから保存する。 */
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

    /** 参照 A1.pdf と同じ構成の Acrobat 製 Circle（/IC あり・/BS /W 0.2）。 */
    private static PDAnnotationCircle acrobatCircle(Color fill) {
        PDAnnotationCircle circle = new PDAnnotationCircle();
        circle.setRectangle(new PDRectangle(RECT_X, RECT_Y, RECT_W, RECT_H));
        circle.setColor(pdColor(RED));
        circle.setInteriorColor(pdColor(fill));
        PDBorderStyleDictionary border = new PDBorderStyleDictionary();
        border.setWidth(0.2f);
        circle.getCOSObject().setItem(COSName.BS, border);
        return circle;
    }

    private static PDColor pdColor(Color color) {
        return new PDColor(new float[]{
                (float) color.getRed(), (float) color.getGreen(), (float) color.getBlue()},
                PDDeviceRGB.INSTANCE);
    }

    private static CircleAnnotation findCircle(PdfDocument doc) {
        for (var a : doc.getPage(0).getAnnotations()) {
            if (a instanceof CircleAnnotation circle) {
                return circle;
            }
        }
        return null;
    }

    private static PDAnnotationCircle findPdCircle(PDDocument pd) throws IOException {
        for (PDPage page : pd.getPages()) {
            for (PDAnnotation annotation : page.getAnnotations()) {
                if (annotation instanceof PDAnnotationCircle circle) {
                    return circle;
                }
            }
        }
        return null;
    }

    private static void assertChannel(Color expected, Color actual) {
        assertEquals(expected.getRed() * 255, actual.getRed() * 255, 0.5);
        assertEquals(expected.getGreen() * 255, actual.getGreen() * 255, 0.5);
        assertEquals(expected.getBlue() * 255, actual.getBlue() * 255, 0.5);
    }

    private static double channel(PDAnnotation annotation, COSName key, int index) {
        COSArray array = (COSArray) annotation.getCOSObject().getDictionaryObject(key);
        return ((COSNumber) array.getObject(index)).floatValue();
    }

    private static float borderWidth(PDAnnotation annotation) {
        COSDictionary bs = (COSDictionary) annotation.getCOSObject()
                .getDictionaryObject(COSName.BS);
        return new PDBorderStyleDictionary(bs).getWidth();
    }

    private static String appearanceContent(PDAnnotation annotation) throws IOException {
        COSDictionary ap = (COSDictionary) annotation.getCOSObject()
                .getDictionaryObject(COSName.AP);
        if (ap == null) {
            return null;
        }
        COSStream stream = (COSStream) ap.getDictionaryObject(COSName.N);
        try (InputStream in = stream.createInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    /** 指定演算子の直前の数値（最後に現れるもの）。 */
    private static double lastNumberWithOperator(String content, String operator) {
        for (String line : reversedLines(content)) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length >= 2 && operator.equals(parts[parts.length - 1])) {
                return Double.parseDouble(parts[parts.length - 2]);
            }
        }
        return Double.NaN;
    }

    private static double[] firstMove(String content) {
        for (String line : content.split("\n")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length >= 3 && "m".equals(parts[parts.length - 1])) {
                return new double[]{Double.parseDouble(parts[0]),
                        Double.parseDouble(parts[1])};
            }
        }
        return new double[]{Double.NaN, Double.NaN};
    }

    /** 最後の「r g b rg」行の色が期待値と一致するか（PDFBox の数値表記差を許容）。 */
    private static void assertFillColor(String content, Color expected) {
        List<Double> values = null;
        for (String line : content.split("\n")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length == 4 && "rg".equals(parts[3])) {
                values = new ArrayList<>();
                for (int i = 0; i < 3; i++) {
                    values.add(Double.parseDouble(parts[i]));
                }
            }
        }
        assertNotNull(values, "塗りつぶし色（rg）が書かれている: " + content);
        List<Double> actual = values;
        assertEquals(expected.getRed(), actual.get(0), 0.01);
        assertEquals(expected.getGreen(), actual.get(1), 0.01);
        assertEquals(expected.getBlue(), actual.get(2), 0.01);
    }

    private static List<String> reversedLines(String content) {
        String[] lines = content.split("\n");
        List<String> reversed = new ArrayList<>(lines.length);
        for (int i = lines.length - 1; i >= 0; i--) {
            reversed.add(lines[i]);
        }
        return reversed;
    }
}
