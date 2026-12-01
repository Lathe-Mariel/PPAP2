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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;

import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.UnsupportedAnnotation;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;

/**
 * 未対応annotation の appearance ラスタライズ（仕様9: 表示のみ・温存）の検証。
 * 元の PDAnnotation が描画によって一切変更されないことを含めて確認する。
 */
class UnsupportedAppearanceRendererTest {

    @TempDir
    Path tempDir;

    private final PdfBoxDocumentAdapter adapter = new PdfBoxDocumentAdapter();

    private PdfDocument loadForeignPdf() throws IOException {
        Path file = TestPdfGenerator.generateForeignAnnotationPdf(
                tempDir.resolve("foreign.pdf"));
        PdfDocument doc = new PdfBoxDocumentAdapter().load(file);
        new PdfAnnotationReader().read(doc);
        return doc;
    }

    /** 指定ページの未対応annotationモデルをサブタイプで取り出す。 */
    private UnsupportedAnnotation unsupportedOf(PdfPage page, String subtype) {
        return page.getAnnotations().stream()
                .filter(UnsupportedAnnotation.class::isInstance)
                .map(UnsupportedAnnotation.class::cast)
                .filter(a -> a.getSubtype().equals(subtype))
                .findFirst().orElseThrow();
    }

    @Test
    void rendersAppearanceStreamToImage() throws IOException {
        try (PdfDocument doc = loadForeignPdf()) {
            PDAnnotation original = unsupportedOf(doc.getPage(0), "Underline")
                    .getOriginal().orElseThrow();
            Image image = new UnsupportedAppearanceRenderer().render(original, 0);
            assertNotNull(image, "appearance付きannotationはラスタライズされる");
            assertTrue(image.getWidth() > 0 && image.getHeight() > 0,
                    "画像は寸法を持つ: " + image.getWidth() + "x" + image.getHeight());
            assertTrue(hasVisiblePixel(image), "appearanceの内容が描画されていること");
        }
    }

    @Test
    void returnsNullForAnnotationWithoutAppearance() throws IOException {
        try (PdfDocument doc = loadForeignPdf()) {
            PDAnnotation original = unsupportedOf(doc.getPage(0), "Link")
                    .getOriginal().orElseThrow();
            assertNull(new UnsupportedAppearanceRenderer().render(original, 0),
                    "appearance無しは自動生成させず null（フォールバック表示へ）");
        }
    }

    @Test
    void renderingDoesNotModifyOriginalAnnotation() throws IOException {
        try (PdfDocument doc = loadForeignPdf()) {
            PDAnnotation original = unsupportedOf(doc.getPage(0), "Underline")
                    .getOriginal().orElseThrow();
            // getAppearance() は呼び出し毎に新ラッパーを返すため、
            // 基盤の COS オブジェクト参照で同一性を検証する
            COSDictionary apBefore = (COSDictionary) original.getCOSObject()
                    .getDictionaryObject(COSName.AP);
            assertNotNull(apBefore);
            COSBase normalBefore = apBefore.getDictionaryObject(COSName.N);
            assertNotNull(normalBefore);
            PDRectangle rectBefore = original.getRectangle();

            new UnsupportedAppearanceRenderer().render(original, 0);

            COSDictionary apAfter = (COSDictionary) original.getCOSObject()
                    .getDictionaryObject(COSName.AP);
            assertSame(apBefore, apAfter, "描画で元annotationの /AP が差し替えられないこと");
            assertSame(normalBefore, apAfter.getDictionaryObject(COSName.N),
                    "通常appearance stream が差し替えられないこと");
            assertEquals(rectBefore.getWidth(), original.getRectangle().getWidth(), 0.01,
                    "描画で元annotationの /Rect が変わらないこと");
            assertEquals(rectBefore.getHeight(), original.getRectangle().getHeight(), 0.01);
        }
    }

    @Test
    void rotatedPageSwapsImageDimensions() throws IOException {
        try (PdfDocument doc = loadForeignPdf()) {
            // ページ2は90度回転。画像の幅高さは /Rect の高さ・幅を2倍したもの
            // （constructAppearances が /Rect をパディング分広げるため実寸から導出する）
            PDAnnotation original = unsupportedOf(doc.getPage(1), "Underline")
                    .getOriginal().orElseThrow();
            PDRectangle rect = original.getRectangle();
            Image image = new UnsupportedAppearanceRenderer().render(original, 90);
            assertNotNull(image);
            assertEquals(Math.max(Math.floor(rect.getHeight() * 2), 1),
                    image.getWidth(), 0.01, "90度回転では幅高さが入れ替わること（高さx2倍）");
            assertEquals(Math.max(Math.floor(rect.getWidth() * 2), 1),
                    image.getHeight(), 0.01, "幅x2倍");
            assertTrue(image.getWidth() < image.getHeight(),
                    "縦長のannotationは回転により横長の画像になること");
        }
    }

    @Test
    void cachesRenderedImage() throws IOException {
        try (PdfDocument doc = loadForeignPdf()) {
            PDAnnotation original = unsupportedOf(doc.getPage(0), "Underline")
                    .getOriginal().orElseThrow();
            UnsupportedAppearanceRenderer renderer = new UnsupportedAppearanceRenderer();
            Image first = renderer.render(original, 0);
            assertNotNull(first);
            assertSame(first, renderer.render(original, 0), "同一annotationは描画結果を再利用");
        }
    }

    @Test
    void invalidatesCacheWhenAppearanceStreamIsReplaced() throws IOException {
        // テキストメモは保存時に appearance を再生成するため、annotation が同じでも
        // appearance stream が変わったら古い画像を返してはいけない（改修）。
        try (PdfDocument doc = loadForeignPdf()) {
            PDAnnotation original = unsupportedOf(doc.getPage(0), "Underline")
                    .getOriginal().orElseThrow();
            UnsupportedAppearanceRenderer renderer = new UnsupportedAppearanceRenderer();
            Image first = renderer.render(original, 0);
            assertNotNull(first);

            PDRectangle rect = original.getRectangle();
            PDAppearanceStream replacement = new PDAppearanceStream(doc.getPdDocument());
            replacement.setBBox(new PDRectangle(rect.getWidth(), rect.getHeight()));
            try (PDPageContentStream cs = new PDPageContentStream(
                    doc.getPdDocument(), replacement)) {
                cs.addRect(0, 0, rect.getWidth(), rect.getHeight());
                cs.fill();
            }
            PDAppearanceDictionary appearance = new PDAppearanceDictionary();
            appearance.setNormalAppearance(replacement);
            original.setAppearance(appearance);

            Image second = renderer.render(original, 0);
            assertNotNull(second);
            assertNotSame(first, second, "appearance変更後は再描画する");
        }
    }

    @Test
    void renderPageRasterLeavesAnnotationsUntouched() throws IOException {
        // ページラスタはannotationを描かない（オーバーレイで描画するため）。
        // PDFBox は appearance 欠損 annotation への appearance 自動生成を
        // 行わなくなることを検証する（仕様9: 未編集annotationは温存）。
        Path file = TestPdfGenerator.generateForeignAnnotationPdf(
                tempDir.resolve("raster.pdf"));
        try (PdfDocument doc = adapter.load(file)) {
            PDAnnotation link = doc.getPdDocument().getPage(0).getAnnotations().stream()
                    .filter(a -> "Link".equals(a.getSubtype()))
                    .findFirst().orElseThrow();
            assertNull(link.getAppearance(), "事前条件: Linkはappearanceを持たない");

            BufferedImage raster = adapter.renderPage(doc, 0, 1f);
            assertNotNull(raster);
            assertFalse(raster.getWidth() == 0);

            assertNull(link.getAppearance(),
                    "ラスタ描画で元annotationへappearanceが自動生成されないこと");
        }
    }

    private static boolean hasVisiblePixel(Image image) {
        PixelReader reader = image.getPixelReader();
        for (int y = 0; y < (int) image.getHeight(); y++) {
            for (int x = 0; x < (int) image.getWidth(); x++) {
                if (reader.getColor(x, y).getOpacity() > 0) {
                    return true;
                }
            }
        }
        return false;
    }
}
