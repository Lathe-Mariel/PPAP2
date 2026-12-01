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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLine;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;

/**
 * 矢印の appearance が Acrobat で欠けないこと（改修）を検証する。
 *
 * <p>横向きの線では矢じりの上下が旧 /Rect（線分±線幅）からはみ出し、
 * Acrobat が AP を BBox でクリップして矢じりが欠けていた。保存時に
 * 矢じりを含む /Rect と AP へ再生成されることを確認する。</p>
 */
class ArrowAppearanceTest {

    @TempDir
    Path tempDir;

    @Test
    void saveExpandsLegacyArrowBoundsToIncludeArrowHead() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("arrow-src.pdf"), 1);
        Path saved = tempDir.resolve("arrow-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PDDocument pd = doc.getPdDocument();
            PDAnnotationLine legacy = new PDAnnotationLine();
            // 旧バージョンの /Rect: 線分 (40,721.204)-(151,721.204)、線幅2 → 高さ4
            legacy.setRectangle(new PDRectangle(38, 719.204f, 115, 4));
            legacy.setLine(new float[]{40, 721.204f, 151, 721.204f});
            legacy.setStartPointEndingStyle(PDAnnotationLine.LE_NONE);
            legacy.setEndPointEndingStyle(PDAnnotationLine.LE_CLOSED_ARROW);
            PDBorderStyleDictionary border = new PDBorderStyleDictionary();
            border.setWidth(2f);
            legacy.getCOSObject().setItem(COSName.BS, border);
            legacy.setAppearance(legacyAppearance(pd));
            pd.getPage(0).getAnnotations().add(legacy);

            new PdfAnnotationReader().read(doc);
            LineAnnotation model = findLine(doc);
            assertTrue(model.isLegacyArrowBounds(rectOf(model)),
                    "旧バージョンが付けた矢印の外接矩形を検出する");
            assertTrue(model.getBounds().getHeight() > 20,
                    "モデルの外接矩形は Acrobat の矢じりを含む高さになる");

            doc.getLock().writeLock().lock();
            try {
                new PdfAnnotationWriter(pd).apply(doc);
            } finally {
                doc.getLock().writeLock().unlock();
            }
            new PdfBoxDocumentAdapter().save(doc, saved);
        }

        try (PDDocument reloaded = Loader.loadPDF(saved.toFile())) {
            PDAnnotationLine line = null;
            for (var annotation : reloaded.getPage(0).getAnnotations()) {
                if (annotation instanceof PDAnnotationLine l) {
                    line = l;
                }
            }
            assertTrue(line != null, "Line annotation が保存されている");
            PDRectangle rect = line.getRectangle();
            assertEquals(115, rect.getWidth(), 0.01);
            assertEquals(22, rect.getHeight(), 0.01,
                    "Acrobat の矢じり（半幅9pt + 線幅パディング）を含む /Rect");
            PDAppearanceStream ap = line.getAppearance()
                    .getNormalAppearance().getAppearanceStream();
            assertEquals(rect.getWidth(), ap.getBBox().getWidth(), 0.01);
            assertEquals(rect.getHeight(), ap.getBBox().getHeight(), 0.01,
                    "AP の BBox も矢じりを含む高さになる");
            // 塗りつぶし色（/IC）は線の色（/C）と同じ
            assertNotNull(line.getInteriorColor(), "矢印の塗りつぶし色 /IC が設定される");
            assertArrayEquals(line.getColor().getComponents(),
                    line.getInteriorColor().getComponents(), 0.01f,
                    "塗りつぶし色は線の色と同じ");
        }
    }

    /** 旧バージョンの AP（BBox 115x4、矢じりが上下にはみ出す）。 */
    private static PDAppearanceDictionary legacyAppearance(PDDocument pd) throws IOException {
        PDAppearanceStream stream = new PDAppearanceStream(pd);
        stream.setBBox(new PDRectangle(115, 4));
        try (PDPageContentStream cs = new PDPageContentStream(pd, stream)) {
            cs.setStrokingColor(0.86f, 0.16f, 0.16f);
            cs.setLineWidth(2);
            cs.moveTo(2, 2);
            cs.lineTo(105, 2);
            cs.stroke();
            cs.setNonStrokingColor(0.86f, 0.16f, 0.16f);
            cs.moveTo(105.94f, -1.76f);
            cs.lineTo(113, 2);
            cs.lineTo(105.94f, 5.76f);
            cs.closePath();
            cs.fill();
        }
        PDAppearanceDictionary appearance = new PDAppearanceDictionary();
        appearance.setNormalAppearance(stream);
        return appearance;
    }

    private static LineAnnotation findLine(PdfDocument doc) {
        for (PdfAnnotationObject model : doc.getPage(0).getAnnotations()) {
            if (model instanceof LineAnnotation line) {
                return line;
            }
        }
        throw new AssertionError("LineAnnotation が見つからない");
    }

    private static Rectangle2D rectOf(LineAnnotation line) {
        PDRectangle rect = line.getOriginal().orElseThrow().getRectangle();
        return new Rectangle2D(rect.getLowerLeftX(), rect.getLowerLeftY(),
                rect.getWidth(), rect.getHeight());
    }
}
