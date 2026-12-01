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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationRubberStamp;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.model.ImageAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.UnsupportedAnnotation;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Rectangle2D;
import javafx.scene.image.Image;

/**
 * 画像注釈（Subtype=Stamp + /NM マーカー、仕様22）の保存・再読込と
 * 他ツール製 Stamp の未対応扱い（仕様9）を検証する。
 */
class ImageAnnotationRoundTripTest {

    @TempDir
    Path tempDir;

    @Test
    void pngImageSurvivesRoundTrip() throws IOException {
        assertRoundTrip("png", BufferedImage.TYPE_INT_ARGB);
    }

    @Test
    void jpegImageSurvivesRoundTrip() throws IOException {
        assertRoundTrip("jpeg", BufferedImage.TYPE_INT_RGB);
    }

    private void assertRoundTrip(String format, int imageType) throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("src.pdf"), 1);
        Path saved = tempDir.resolve("saved-" + format + ".pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            ImageAnnotation image = new ImageAnnotation(
                    fxImage(20, 10, imageType), format,
                    new Rectangle2D(100, 600, 80, 40));
            doc.getPage(0).getAnnotations().add(image);
            save(doc, saved);
        }

        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            PdfPage page = reloaded.getPage(0);
            ImageAnnotation image = find(page.getAnnotations(), ImageAnnotation.class);

            assertEquals("Stamp", image.getSubtype());
            assertEquals(100, image.getBounds().getMinX(), 0.01);
            assertEquals(600, image.getBounds().getMinY(), 0.01);
            assertEquals(80, image.getBounds().getWidth(), 0.01);
            assertEquals(40, image.getBounds().getHeight(), 0.01);
            assertEquals(0, image.getRotation(), 0.01);
            assertNotNull(image.getImage(), "画像データが復元される");
            assertEquals(20, image.getImage().getWidth(), 0.01, "画像の横幅が保持される");
            assertEquals(10, image.getImage().getHeight(), 0.01, "画像の高さが保持される");
            // 自アプリマーカー（/NM）が付与される
            String nm = image.getOriginal().orElseThrow()
                    .getAnnotationName();
            assertNotNull(nm);
            assertTrue(nm.startsWith(ImageAnnotation.NM_PREFIX),
                    "/NM にマーカーがある: " + nm);
        }
    }

    /** 画像の拡大縮小・回転を保存して再読込する（仕様22の編集操作）。 */
    @Test
    void scaledAndRotatedImageSurvivesRoundTrip() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("src2.pdf"), 1);
        Path saved = tempDir.resolve("saved-rotated.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            ImageAnnotation image = new ImageAnnotation(
                    fxImage(30, 12, BufferedImage.TYPE_INT_ARGB), "png",
                    new Rectangle2D(100, 600, 60, 24));
            doc.getPage(0).getAnnotations().add(image);
            save(doc, tempDir.resolve("once.pdf"));
            PdfAnnotationWriter.markAllClean(doc);

            // 拡大1.5倍（中心保存）→ 90°回転（縦横入替）
            image.scale(1.5);
            image.setRotation(90);
            image.swapBounds();
            save(doc, saved);
        }

        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            ImageAnnotation image = find(reloaded.getPage(0).getAnnotations(),
                    ImageAnnotation.class);
            // 拡大は bounds に、回転は角と縦横入替の bounds に反映される
            assertEquals(60 * 1.5, image.getBounds().getHeight(), 0.5,
                    "回転後の縦幅 = 回転前の横幅");
            assertEquals(24 * 1.5, image.getBounds().getWidth(), 0.5,
                    "回転後の横幅 = 回転前の縦幅");
            assertEquals(90, image.getRotation(), 0.01, "回転角も保存される");
            assertNotNull(image.getImage());
        }
    }

    /** /NM マーカーを持たない他ツール製 Stamp は未対応扱いで温存される（仕様9）。 */
    /**
     * 改修: 回転した画像の appearance は BBox 内に収まること。
     * 従来は回転行列の合成順序が逆で、画像が BBox 外の負座標へ写り
     * Acrobat で全く表示されなかった（cm の平行移動成分の符号が反転する）。
     */
    @Test
    void rotatedImageAppearanceStaysInsideBBox() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("rot-ap.pdf"), 1);
        Path saved = tempDir.resolve("rot-ap-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            ImageAnnotation image = new ImageAnnotation(
                    fxImage(30, 12, BufferedImage.TYPE_INT_ARGB), "png",
                    new Rectangle2D(100, 600, 60, 24));
            image.setRotation(90);
            image.swapBounds();
            doc.getPage(0).getAnnotations().add(image);
            save(doc, saved);
        }

        try (PDDocument pd = org.apache.pdfbox.Loader.loadPDF(saved.toFile())) {
            for (PDAnnotation ann : pd.getPage(0).getAnnotations()) {
                if (!(ann instanceof PDAnnotationRubberStamp)) {
                    continue;
                }
                var apBase = ann.getCOSObject().getDictionaryObject(COSName.AP);
                org.apache.pdfbox.cos.COSDictionary ap = null;
                if (apBase instanceof org.apache.pdfbox.cos.COSDictionary d) {
                    ap = d;
                }
                assertNotNull(ap, "appearance がある");
                org.apache.pdfbox.cos.COSStream form =
                        ap.getDictionaryObject(COSName.N) instanceof org.apache.pdfbox.cos.COSStream s
                                ? s : null;
                assertNotNull(form, "normal appearance フォームがある");

                float bw = bboxWidth(form);
                float bh = bboxHeight(form);
                String content;
                try (var in = form.createInputStream()) {
                    content = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.US_ASCII);
                }

                // content: "<回転> cm q <配置> cm /Im1 Do Q"（cm は各行末の演算子）
                List<float[]> cms = parseCmMatrices(content);
                assertTrue(cms.size() >= 2, "回転と配置の2つの cm がある: " + content);
                float[] rotate = cms.get(0);
                float[] place = cms.get(1);

                // 画像の4隅（単位正方形）を配置cm → 回転cm の順に変換し、
                // BBox [0,bw]x[0,bh] 内に全て収まることを検証する
                for (float[] corner : new float[][]{{0, 0}, {1, 0}, {0, 1}, {1, 1}}) {
                    float[] p1 = apply(place, corner);
                    float[] p2 = apply(rotate, p1);
                    assertTrue(p2[0] >= -0.5 && p2[0] <= bw + 0.5,
                            "回転後のxがBBox内: " + p2[0] + " / " + bw);
                    assertTrue(p2[1] >= -0.5 && p2[1] <= bh + 0.5,
                            "回転後のyがBBox内: " + p2[1] + " / " + bh);
                }
            }
        }
    }

    /** PDF行列 [a b c d e f] を点 (x,y) へ適用する。 */
    private static float[] apply(float[] m, float[] p) {
        return new float[]{
                m[0] * p[0] + m[2] * p[1] + m[4],
                m[1] * p[0] + m[3] * p[1] + m[5]};
    }

    /** appearance 内容文字列から cm 演算子の行列 [a b c d e f] を順に取り出す。 */
    private static List<float[]> parseCmMatrices(String content) {
        List<float[]> result = new ArrayList<>();
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("([-\\d.]+) ([-\\d.]+) ([-\\d.]+) ([-\\d.]+) ([-\\d.]+) ([-\\d.]+) cm")
                .matcher(content);
        while (matcher.find()) {
            float[] m = new float[6];
            for (int i = 0; i < 6; i++) {
                m[i] = Float.parseFloat(matcher.group(i + 1));
            }
            result.add(m);
        }
        return result;
    }

    private static float bboxWidth(org.apache.pdfbox.cos.COSStream form) {
        org.apache.pdfbox.cos.COSArray bbox =
                form.getDictionaryObject(COSName.BBOX) instanceof org.apache.pdfbox.cos.COSArray a
                        ? a : null;
        return ((org.apache.pdfbox.cos.COSNumber) bbox.getObject(2)).floatValue();
    }

    private static float bboxHeight(org.apache.pdfbox.cos.COSStream form) {
        org.apache.pdfbox.cos.COSArray bbox =
                form.getDictionaryObject(COSName.BBOX) instanceof org.apache.pdfbox.cos.COSArray a
                        ? a : null;
        return ((org.apache.pdfbox.cos.COSNumber) bbox.getObject(3)).floatValue();
    }

    @Test
    void otherToolStampIsUnsupportedButPreserved() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("src3.pdf"), 1);
        Path saved = tempDir.resolve("saved-other.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PDAnnotationRubberStamp stamp = new PDAnnotationRubberStamp();
            stamp.setRectangle(new PDRectangle(100, 600, 80, 40));
            stamp.setAnnotationName("other-tool-stamp-1");
            doc.getPdDocument().getPage(0).getAnnotations().add(stamp);
            new PdfAnnotationReader().read(doc);
            save(doc, saved);
        }

        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            List<PdfAnnotationObject> models = reloaded.getPage(0).getAnnotations();
            assertEquals(1, models.size());
            UnsupportedAnnotation stamp = find(models, UnsupportedAnnotation.class);
            assertEquals("Stamp", stamp.getSubtype());
            assertEquals(100, stamp.getBounds().getMinX(), 0.01);
        }
    }

    // ---------------------------------------------------------------- helpers

    private static Image fxImage(int w, int h, int type) {
        BufferedImage bimg = new BufferedImage(w, h, type);
        Graphics2D g = bimg.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, w, h);
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, w / 2, h / 2);
        g.dispose();
        return SwingFXUtils.toFXImage(bimg, null);
    }

    /** MainViewModel と同じ保存手順（writeロック → Writer.apply → adapter.save）。 */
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

    private static <T extends PdfAnnotationObject> T find(
            List<PdfAnnotationObject> models, Class<T> type) {
        for (PdfAnnotationObject model : models) {
            if (type.isInstance(model)) {
                return type.cast(model);
            }
        }
        throw new AssertionError("annotation が見つからない: " + type.getSimpleName());
    }
}
