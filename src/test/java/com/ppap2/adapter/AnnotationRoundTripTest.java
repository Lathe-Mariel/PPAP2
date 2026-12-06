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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationFreeText;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationHighlight;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationInk;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLine;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationStrikeout;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationText;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationUnderline;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.model.LineEnding;
import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentIcon;
import com.ppap2.model.CommentStatus;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.StrikeoutAnnotation;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.model.UnsupportedAnnotation;
import com.ppap2.service.AnnotationHitTestService;
import com.ppap2.service.PageCoordinateMapper;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * annotation の保存・再読込ラウンドトリップ（Subtype / Rect / QuadPoints / 属性の一致）と
 * 他ツール製 annotation の温存（仕様9）を検証する。
 */
class AnnotationRoundTripTest {

    @TempDir
    Path tempDir;

    @Test
    void saveAndReloadPreservesAllAnnotationProperties() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("source.pdf"), 1);
        Path saved = tempDir.resolve("saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PdfPage page = doc.getPage(0);

            // 他ツール製 Underline を /Annots へ直接埋め込む（未対応・温存対象）
            PDAnnotationUnderline underline = new PDAnnotationUnderline();
            underline.setRectangle(new PDRectangle(100, 600, 200, 14));
            annotsOf(doc.getPdDocument().getPage(0)).add(underline.getCOSObject());

            new PdfAnnotationReader().read(doc);

            page.getAnnotations().add(new CommentAnnotation(
                    new Rectangle2D(72, 700, 22, 22), "校正の件", "編集者",
                    LocalDateTime.of(2026, 1, 15, 10, 30), CommentStatus.RESOLVED,
                    Color.rgb(220, 40, 40)));
            page.getAnnotations().add(new TextMemoAnnotation(null,
                    new Rectangle2D(80, 640, 160, 30), Color.rgb(30, 90, 220),
                    "ここ全角スペース", TextMemoAnnotation.FONT_MINCHO, 14, 90));
            HighlightAnnotation highlightToAdd = new HighlightAnnotation(
                    List.of(new Rectangle2D(72, 500, 200, 12),
                            new Rectangle2D(72, 486, 150, 12)),
                    HighlightAnnotation.YELLOW);
            highlightToAdd.setPopupNote("ハイライト注記");
            highlightToAdd.setAuthor("校正者A");
            page.getAnnotations().add(highlightToAdd);
            page.getAnnotations().add(ink());
            page.getAnnotations().add(new LineAnnotation(null,
                    new Point2D(100, 300), new Point2D(300, 350),
                    Color.rgb(220, 40, 40), 2f,
                    LineEnding.NONE, LineEnding.CLOSED_ARROW));
            SquareAnnotation squareToAdd = new SquareAnnotation(null,
                    new Rectangle2D(350, 200, 80, 50), Color.rgb(30, 90, 220), 3f, 0.6);
            squareToAdd.setPopupNote("四角注記");
            squareToAdd.setAuthor("校正者B");
            page.getAnnotations().add(squareToAdd);
            page.getAnnotations().add(new CircleAnnotation(
                    new Rectangle2D(450, 200, 60, 60), Color.rgb(40, 40, 40), 1f));

            save(doc, saved);
        }

        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            PdfPage page = reloaded.getPage(0);
            List<PdfAnnotationObject> models = page.getAnnotations();

            // このテストで追加した7種 + 未対応（Underline）= 8
            assertEquals(8, models.size(), "保存したannotationは全て再読込される");

            CommentAnnotation comment = find(models, CommentAnnotation.class);
            assertEquals("校正の件", comment.getText());
            assertEquals("編集者", comment.getAuthor());
            assertEquals(CommentStatus.RESOLVED, comment.getStatus());
            assertEquals(LocalDateTime.of(2026, 1, 15, 10, 30), comment.getCreatedAt());
            assertEquals(72, comment.getBounds().getMinX(), 0.01);
            assertEquals(700, comment.getBounds().getMinY(), 0.01);
            assertEquals(22, comment.getBounds().getWidth(), 0.01);
            // 改修: コメントツールで生成したコメントはアイコン（/Name）が Comment になる
            PDAnnotationText savedComment = null;
            for (PDAnnotation annotation : page.getPdPage().getAnnotations()) {
                if (annotation instanceof PDAnnotationText text) {
                    savedComment = text;
                    break;
                }
            }
            assertNotNull(savedComment, "Text annotation が保存されていること");
            assertEquals(PDAnnotationText.NAME_COMMENT, savedComment.getName(),
                    "Acrobat Reader でコメントアイコンが表示されるよう /Name=Comment にする");
            assertNull(savedComment.getCOSObject().getDictionaryObject(COSName.AP),
                    "独自appearanceを持たせず、Acrobat標準のコメントアイコンで表示させる");

            TextMemoAnnotation memo = find(models, TextMemoAnnotation.class);
            assertEquals("ここ全角スペース", memo.getText());
            assertEquals(TextMemoAnnotation.FONT_MINCHO, memo.getFontFamily());
            assertEquals(14, memo.getFontSize(), 0.01);
            assertEquals(90, memo.getRotation());
            assertEquals(80, memo.getBounds().getMinX(), 0.01);
            assertEquals(640, memo.getBounds().getMinY(), 0.01);
            assertEquals(30, memo.getBounds().getHeight(), 0.01);
            // 改修: テキスト色は /DA 経由で保持される（/C は境界線色=カラーなしのため使われない）
            assertEquals(30, memo.getColor().getRed() * 255, 0.5);
            assertEquals(90, memo.getColor().getGreen() * 255, 0.5);
            assertEquals(220, memo.getColor().getBlue() * 255, 0.5);

            HighlightAnnotation highlight = find(models, HighlightAnnotation.class);
            assertEquals(2, highlight.getQuads().size());
            assertEquals(72, highlight.getQuads().get(0).getMinX(), 0.01);
            assertEquals(500, highlight.getQuads().get(0).getMinY(), 0.01);
            assertEquals(200, highlight.getQuads().get(0).getWidth(), 0.01);
            assertEquals(12, highlight.getQuads().get(0).getHeight(), 0.01);
            assertEquals(150, highlight.getQuads().get(1).getWidth(), 0.01);
            assertEquals(HighlightAnnotation.YELLOW.getOpacity(),
                    highlight.getColor().getOpacity(), 0.001,
                    "ハイライトの不透明度も /CA で保存・復元される（改修）");
            assertEquals("ハイライト注記", highlight.getPopupNote(),
                    "ポップアップノートが /Contents で保存・復元される（改修）");
            assertEquals("校正者A", highlight.getAuthor(),
                    "編集者名が /T で保存・復元される（改修）");

            InkAnnotation ink = find(models, InkAnnotation.class);
            assertEquals(2, ink.getStrokes().size());
            assertEquals(3, ink.getStrokes().get(0).getPoints().size());
            assertEquals(100, ink.getStrokes().get(0).getPoints().get(0).getX(), 0.01);
            assertEquals(500, ink.getStrokes().get(0).getPoints().get(0).getY(), 0.01);
            assertEquals(210, ink.getStrokes().get(1).getPoints().get(1).getX(), 0.01);
            assertEquals(2f, ink.getStrokeWidth(), 0.01);
            assertEquals(0.5, ink.getOpacity(), 0.01, "不透明度も保存される（仕様11）");

            LineAnnotation line = find(models, LineAnnotation.class);
            assertEquals(100, line.getStart().getX(), 0.01);
            assertEquals(300, line.getStart().getY(), 0.01);
            assertEquals(300, line.getEnd().getX(), 0.01);
            assertEquals(350, line.getEnd().getY(), 0.01);
            assertEquals(LineEnding.NONE, line.getStartEnding());
            assertEquals(LineEnding.CLOSED_ARROW, line.getEndEnding());

            SquareAnnotation square = find(models, SquareAnnotation.class);
            assertEquals(350, square.getBounds().getMinX(), 0.01);
            assertEquals(80, square.getBounds().getWidth(), 0.01);
            assertEquals("四角注記", square.getPopupNote(),
                    "図形のポップアップノートも /Contents で保存・復元される（改修）");
            assertEquals("校正者B", square.getAuthor(),
                    "図形の編集者名も /T で保存・復元される（改修）");
            assertEquals(3f, square.getStrokeWidth(), 0.01);
            assertEquals(0.6, square.getOpacity(), 0.01, "図形の不透明度も /CA で保存される");

            CircleAnnotation circle = find(models, CircleAnnotation.class);
            assertEquals(450, circle.getBounds().getMinX(), 0.01);
            assertEquals(60, circle.getBounds().getHeight(), 0.01);
            assertEquals(1f, circle.getStrokeWidth(), 0.01);
            assertEquals(1.0, circle.getOpacity(), 0.01, "不透明度1の図形に /CA は書かれない");

            // 未対応 annotation は属性を変えず温存される
            UnsupportedAnnotation preserved = find(models, UnsupportedAnnotation.class);
            assertEquals("Underline", preserved.getSubtype());
            assertEquals(100, preserved.getBounds().getMinX(), 0.01);
            assertEquals(200, preserved.getBounds().getWidth(), 0.01);
        }
    }

    @Test
    void commentIconTypeIsSavedToNameAndReloaded() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("icon-source.pdf"), 1);
        Path saved = tempDir.resolve("icon-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            doc.getPage(0).getAnnotations().add(new CommentAnnotation(
                    new Rectangle2D(72, 700, 22, 22), "アイコン変更", "編集者",
                    LocalDateTime.of(2026, 2, 1, 9, 0), CommentStatus.OPEN,
                    Color.rgb(220, 40, 40), CommentIcon.HELP));
            save(doc, saved);
        }

        // 選択したアイコン種別が PDF 標準の /Name へ保存される
        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            PDAnnotationText text = null;
            for (PDAnnotation annotation : pd.getPage(0).getAnnotations()) {
                if (annotation instanceof PDAnnotationText t) {
                    text = t;
                }
            }
            assertNotNull(text, "Text annotation が保存されていること");
            assertEquals(PDAnnotationText.NAME_HELP, text.getName(),
                    "Acrobat の「アイコン」に合わせ /Name=Help を保存する");
        }

        // 再読込でアイコン種別が復元される
        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            CommentAnnotation comment = find(reloaded.getPage(0).getAnnotations(),
                    CommentAnnotation.class);
            assertEquals(CommentIcon.HELP, comment.getIcon(),
                    "アイコン種別が再読込される");
        }
    }

    @Test
    void acrobatCommentIconIsReadFromName() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("icon-read.pdf"), 1);

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PDAnnotationText acrobat = new PDAnnotationText();
            acrobat.setRectangle(new PDRectangle(72, 700, 22, 22));
            acrobat.setContents("Acrobat のノートアイコン");
            acrobat.setName(PDAnnotationText.NAME_NOTE);
            annotsOf(doc.getPdDocument().getPage(0)).add(acrobat.getCOSObject());

            new PdfAnnotationReader().read(doc);

            CommentAnnotation comment = find(doc.getPage(0).getAnnotations(),
                    CommentAnnotation.class);
            assertEquals(CommentIcon.NOTE, comment.getIcon(),
                    "Acrobat が保存した /Name=Note をアイコン種別として読み込む");
        }
    }

    @Test
    void acrobatHighlightOpacityIsReadFromCa() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("hl-ca.pdf"), 1);

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PDAnnotationHighlight acrobat = new PDAnnotationHighlight();
            acrobat.setRectangle(new PDRectangle(100, 500, 200, 12));
            acrobat.setQuadPoints(new float[]{100, 512, 300, 512, 100, 500, 300, 500});
            setRgb(acrobat, 0.988235f, 0.956863f, 0.521576f);
            // Acrobat製ハイライト: /CA（annotationの不透明度）40%。appearance は Multiply。
            acrobat.getCOSObject().setFloat(COSName.CA, 0.4f);
            annotsOf(doc.getPdDocument().getPage(0)).add(acrobat.getCOSObject());

            new PdfAnnotationReader().read(doc);

            HighlightAnnotation highlight = find(doc.getPage(0).getAnnotations(),
                    HighlightAnnotation.class);
            assertEquals(1, highlight.getQuads().size());
            assertEquals(252, highlight.getColor().getRed() * 255, 0.5);
            assertEquals(244, highlight.getColor().getGreen() * 255, 0.5);
            assertEquals(133, highlight.getColor().getBlue() * 255, 0.5);
            assertEquals(0.4, highlight.getColor().getOpacity(), 0.001,
                    "Acrobatの /CA が表示色の不透明度として読み込まれる（改修）");
        }
    }

    @Test
    void highlightOpacityFallsBackToAppearanceAlphaWithoutCa() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("hl-ap.pdf"), 1);

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PDAnnotationHighlight oldPpap = new PDAnnotationHighlight();
            oldPpap.setRectangle(new PDRectangle(100, 500, 200, 12));
            oldPpap.setQuadPoints(new float[]{100, 512, 300, 512, 100, 500, 300, 500});
            setRgb(oldPpap, 1f, 0.87f, 0f);
            // 旧PPAP2製ハイライト: /CA は書かず、appearance の ExtGState だけで 35% を表す。
            PDAppearanceStream appearance = new PDAppearanceStream(doc.getPdDocument());
            appearance.setBBox(new PDRectangle(0, 0, 200, 12));
            PDResources resources = new PDResources();
            PDExtendedGraphicsState state = new PDExtendedGraphicsState();
            state.setNonStrokingAlphaConstant(0.35f);
            resources.add(state);
            appearance.setResources(resources);
            try (PDPageContentStream cs = new PDPageContentStream(
                    doc.getPdDocument(), appearance)) {
                cs.addRect(0, 0, 200, 12);
                cs.fill();
            }
            PDAppearanceDictionary dictionary = new PDAppearanceDictionary();
            dictionary.setNormalAppearance(appearance);
            oldPpap.setAppearance(dictionary);
            annotsOf(doc.getPdDocument().getPage(0)).add(oldPpap.getCOSObject());

            new PdfAnnotationReader().read(doc);

            HighlightAnnotation highlight = find(doc.getPage(0).getAnnotations(),
                    HighlightAnnotation.class);
            assertEquals(0.35, highlight.getColor().getOpacity(), 0.001,
                    "/CA が無い場合は appearance の alpha を不透明度として読み込む（改修）");
        }
    }

    @Test
    void highlightOpacityIsWrittenToCa() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("hl-write.pdf"), 1);
        Path saved = tempDir.resolve("hl-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            doc.getPage(0).getAnnotations().add(new HighlightAnnotation(
                    List.of(new Rectangle2D(72, 500, 200, 12)),
                    HighlightAnnotation.YELLOW));
            save(doc, saved);
        }

        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            PDAnnotationTextMarkup highlight = null;
            for (PDAnnotation annotation : pd.getPage(0).getAnnotations()) {
                if ("Highlight".equals(annotation.getSubtype())) {
                    highlight = (PDAnnotationTextMarkup) annotation;
                }
            }
            assertNotNull(highlight, "Highlight annotation が保存されている");
            assertEquals(HighlightAnnotation.YELLOW.getOpacity(),
                    highlight.getCOSObject().getFloat(COSName.CA, 1f), 0.001f,
                    "保存時に /CA へ不透明度が書かれる（Acrobat表示と一致させる・改修）");
        }
    }

    @Test
    void acrobatMultiplyInkBlendIsReadAndPreserved() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("ink-multiply.pdf"), 1);
        Path saved = tempDir.resolve("ink-multiply-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PDAnnotationInk acrobat = new PDAnnotationInk();
            acrobat.setRectangle(new PDRectangle(100, 500, 80, 12));
            acrobat.setInkList(new float[][]{{110, 506, 170, 506}});
            setRgb(acrobat, 1f, 1f, 0f);
            org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary bs =
                    new org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary();
            bs.setWidth(12);
            acrobat.getCOSObject().setItem(COSName.BS, bs);
            // Acrobat のハイライト色ペンと同じく、appearance を Multiply で描く
            PDAppearanceStream appearance = new PDAppearanceStream(doc.getPdDocument());
            appearance.setBBox(new PDRectangle(0, 0, 80, 12));
            PDResources resources = new PDResources();
            PDExtendedGraphicsState state = new PDExtendedGraphicsState();
            state.setBlendMode(org.apache.pdfbox.pdmodel.graphics.blend.BlendMode.MULTIPLY);
            resources.add(state);
            appearance.setResources(resources);
            try (PDPageContentStream cs = new PDPageContentStream(
                    doc.getPdDocument(), appearance)) {
                cs.setLineWidth(12);
                cs.moveTo(10, 6);
                cs.lineTo(70, 6);
                cs.stroke();
            }
            PDAppearanceDictionary dictionary = new PDAppearanceDictionary();
            dictionary.setNormalAppearance(appearance);
            acrobat.setAppearance(dictionary);
            annotsOf(doc.getPdDocument().getPage(0)).add(acrobat.getCOSObject());

            new PdfAnnotationReader().read(doc);
            InkAnnotation ink = find(doc.getPage(0).getAnnotations(), InkAnnotation.class);
            assertTrue(ink.isMultiplyBlend(),
                    "Acrobat の Multiply 合成 Ink が読み込まれる（改修）");

            // 編集すると appearance を再生成する。Multiply 合成を失わないこと
            ink.translate(5, -5);
            save(doc, saved);
        }

        try (PDDocument reloaded = Loader.loadPDF(saved.toFile())) {
            PDAnnotation annotation = reloaded.getPage(0).getAnnotations().get(0);
            PDResources resources = annotation.getAppearance().getNormalAppearance()
                    .getAppearanceStream().getResources();
            boolean multiply = false;
            for (COSName name : resources.getExtGStateNames()) {
                PDExtendedGraphicsState state = resources.getExtGState(name);
                if (state != null && state.getBlendMode()
                        == org.apache.pdfbox.pdmodel.graphics.blend.BlendMode.MULTIPLY) {
                    multiply = true;
                }
            }
            assertTrue(multiply,
                    "保存時に appearance の Multiply 合成が引き継がれる（改修）");
        }
    }

    @Test
    void otherToolInkUsesDrawnAppearanceWidthNotBorderWidth() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("ink-width.pdf"), 1);
        Path saved = tempDir.resolve("ink-width-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            // Acrobat ハイライト: /BS /W=12 だが appearance は実幅6の塗りポリゴン
            addInkWithAppearance(doc, 12f, false, new PDRectangle(100, 500, 80, 12));
            // Acrobat ハイライト: appearance が 6w のストローク（実幅6・/Wも6）
            addInkWithAppearance(doc, 6f, true, new PDRectangle(200, 500, 20, 20));

            new PdfAnnotationReader().read(doc);
            List<InkAnnotation> inks = doc.getPage(0).getAnnotations().stream()
                    .filter(InkAnnotation.class::isInstance)
                    .map(InkAnnotation.class::cast)
                    .toList();
            assertEquals(2, inks.size());
            assertEquals(6f, inks.get(0).getStrokeWidth(), 0.01,
                    "塗りポリゴンのハイライトは /W(12) ではなく実幅6で読み込む（改修）");
            assertEquals(6f, inks.get(1).getStrokeWidth(), 0.01,
                    "ストローク appearance の 6w をそのまま使う（改修）");

            // 移動して保存すると appearance を再生成する
            inks.get(0).translate(5, -5);
            save(doc, saved);
        }

        try (PDDocument reloaded = Loader.loadPDF(saved.toFile())) {
            PDAnnotationInk edited = null;
            for (PDAnnotation annotation : reloaded.getPage(0).getAnnotations()) {
                if (annotation instanceof PDAnnotationInk ink
                        && (edited == null || ink.getRectangle().getLowerLeftX()
                                < edited.getRectangle().getLowerLeftX())) {
                    edited = ink;
                }
            }
            assertNotNull(edited, "編集したハイライトが保存されている");
            COSBase bsBase = edited.getCOSObject().getDictionaryObject(COSName.BS);
            assertTrue(bsBase instanceof COSDictionary);
            assertEquals(6f, new org.apache.pdfbox.pdmodel.interactive.annotation
                    .PDBorderStyleDictionary((COSDictionary) bsBase).getWidth(),
                    0.01f, "再生成後も実幅6が /BS /W に書かれる（改修）");
        }
    }

    /** 他ツール製 Ink（Multiply 合成のハイライト）を外観付きで追加する。 */
    private static void addInkWithAppearance(PdfDocument doc, float borderWidth,
            boolean stroked, PDRectangle rect) throws IOException {
        PDAnnotationInk ink = new PDAnnotationInk();
        ink.setRectangle(rect);
        float midY = rect.getLowerLeftY() + rect.getHeight() / 2;
        ink.setInkList(new float[][]{{
                rect.getLowerLeftX() + 10, midY, rect.getUpperRightX() - 10, midY}});
        setRgb(ink, 1f, 1f, 0f);
        org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary bs =
                new org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary();
        bs.setWidth(borderWidth);
        ink.getCOSObject().setItem(COSName.BS, bs);

        PDAppearanceStream appearance = new PDAppearanceStream(doc.getPdDocument());
        appearance.setBBox(new PDRectangle(0, 0, rect.getWidth(), rect.getHeight()));
        PDResources resources = new PDResources();
        PDExtendedGraphicsState state = new PDExtendedGraphicsState();
        state.setBlendMode(org.apache.pdfbox.pdmodel.graphics.blend.BlendMode.MULTIPLY);
        COSName gsName = resources.add(state);
        appearance.setResources(resources);
        try (PDPageContentStream cs = new PDPageContentStream(
                doc.getPdDocument(), appearance)) {
            cs.appendRawCommands("/" + gsName.getName() + " gs\n");
            if (stroked) {
                cs.setLineWidth(6f);
                cs.moveTo(10, rect.getHeight() / 2);
                cs.lineTo(rect.getWidth() - 10, rect.getHeight() / 2);
                cs.stroke();
            } else {
                cs.addRect(0, 0, rect.getWidth(), rect.getHeight());
                cs.fill();
            }
        }
        PDAppearanceDictionary dictionary = new PDAppearanceDictionary();
        dictionary.setNormalAppearance(appearance);
        ink.setAppearance(dictionary);
        annotsOf(doc.getPdDocument().getPage(0)).add(ink.getCOSObject());
    }

    @Test
    void strikeoutIsReadAsSelectableAndRoundTrips() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("strikeout.pdf"), 1);
        Path saved = tempDir.resolve("strikeout-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            // Acrobat と同じ、行の中央高さに 1pt の線を引く取消し線
            PDAnnotationStrikeout acrobat = new PDAnnotationStrikeout();
            acrobat.setRectangle(new PDRectangle(100, 500, 80, 12));
            acrobat.setQuadPoints(new float[]{100, 512, 180, 512, 100, 500, 180, 500});
            setRgb(acrobat, 0.98f, 0.2f, 0.2f);
            org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary bs =
                    new org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary();
            bs.setWidth(1);
            acrobat.getCOSObject().setItem(COSName.BS, bs);
            acrobat.constructAppearances(doc.getPdDocument());
            annotsOf(doc.getPdDocument().getPage(0)).add(acrobat.getCOSObject());

            new PdfAnnotationReader().read(doc);
            PdfPage page = doc.getPage(0);
            StrikeoutAnnotation strikeout = find(page.getAnnotations(),
                    StrikeoutAnnotation.class);
            assertEquals(1, strikeout.getQuads().size());
            assertEquals(80, strikeout.getQuads().get(0).getWidth(), 0.01);
            assertEquals(1f, strikeout.getStrokeWidth(), 0.01);
            assertFalse(strikeout.isDirty(), "未編集の取消し線は温存対象");

            // 選択可能: 行矩形内の点がヒットする
            Rectangle2D display = PageCoordinateMapper.rectToDisplay(
                    strikeout.getBounds(), page);
            PdfAnnotationObject hit = new AnnotationHitTestService().hitTest(
                    page.getAnnotations(), page,
                    new Point2D(display.getMinX() + 1, display.getMinY() + 1));
            assertSame(strikeout, hit, "取消し線は選択できる（改修）");

            // 色変更は編集として保存され、QuadPoints も維持される
            strikeout.setColor(Color.rgb(30, 90, 220));
            save(doc, saved);
        }

        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            StrikeoutAnnotation strikeout = find(reloaded.getPage(0).getAnnotations(),
                    StrikeoutAnnotation.class);
            assertEquals(30, strikeout.getColor().getRed() * 255, 0.5);
            assertEquals(90, strikeout.getColor().getGreen() * 255, 0.5);
            assertEquals(1, strikeout.getQuads().size());
            assertEquals(500, strikeout.getQuads().get(0).getMinY(), 0.01);
        }
    }

    @Test
    void lineEndingStylesRoundTrip() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("line-end.pdf"), 1);
        Path saved = tempDir.resolve("line-end-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            doc.getPage(0).getAnnotations().add(new LineAnnotation(
                    new Point2D(100, 500), new Point2D(250, 550),
                    Color.rgb(220, 40, 40), 2f,
                    LineEnding.DIAMOND, LineEnding.OPEN_ARROW));
            save(doc, saved);
        }

        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            PDAnnotationLine line = null;
            for (PDAnnotation annotation : pd.getPage(0).getAnnotations()) {
                if (annotation instanceof PDAnnotationLine l) {
                    line = l;
                }
            }
            assertNotNull(line, "Line annotation が保存されている");
            assertEquals("Diamond", line.getStartPointEndingStyle());
            assertEquals("OpenArrow", line.getEndPointEndingStyle());
            assertNotNull(line.getInteriorColor(), "塗りつぶし色 /IC が設定される");
        }

        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            LineAnnotation line = find(reloaded.getPage(0).getAnnotations(),
                    LineAnnotation.class);
            assertEquals(LineEnding.DIAMOND, line.getStartEnding());
            assertEquals(LineEnding.OPEN_ARROW, line.getEndEnding());
        }
    }

    @Test
    void resizedHighlightQuadsAreSavedAndReloaded() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("hl-resize.pdf"), 1);
        Path saved = tempDir.resolve("hl-resize-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            HighlightAnnotation highlight = new HighlightAnnotation(
                    List.of(new Rectangle2D(72, 500, 100, 12)),
                    HighlightAnnotation.YELLOW);
            doc.getPage(0).getAnnotations().add(highlight);
            // 長さ変更（1行目を延ばし、2行目を追加）
            highlight.setQuads(List.of(new Rectangle2D(72, 500, 180, 12),
                    new Rectangle2D(72, 486, 120, 12)));
            save(doc, saved);
        }

        // /Rect は行矩形群の外接矩形、/QuadPoints は2行分
        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            PDAnnotationTextMarkup highlight = null;
            for (PDAnnotation annotation : pd.getPage(0).getAnnotations()) {
                if ("Highlight".equals(annotation.getSubtype())) {
                    highlight = (PDAnnotationTextMarkup) annotation;
                }
            }
            assertNotNull(highlight, "Highlight annotation が保存されている");
            assertEquals(180, highlight.getRectangle().getWidth(), 0.01,
                    "長さ変更後の /Rect 幅が保存される");
            assertEquals(16, highlight.getQuadPoints().length);
        }

        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            HighlightAnnotation highlight = find(reloaded.getPage(0).getAnnotations(),
                    HighlightAnnotation.class);
            assertEquals(2, highlight.getQuads().size());
            assertEquals(180, highlight.getQuads().get(0).getWidth(), 0.01);
            assertEquals(120, highlight.getQuads().get(1).getWidth(), 0.01);
        }
    }

    private static void setRgb(PDAnnotation annotation, float r, float g, float b) {
        COSArray color = new COSArray();
        color.add(new org.apache.pdfbox.cos.COSFloat(r));
        color.add(new org.apache.pdfbox.cos.COSFloat(g));
        color.add(new org.apache.pdfbox.cos.COSFloat(b));
        annotation.getCOSObject().setItem(COSName.C, color);
    }

    @Test
    void textMemoFillBorderAndOpacityRoundTrip() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("fbo-source.pdf"), 1);
        Path saved = tempDir.resolve("fbo-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            TextMemoAnnotation memo = new TextMemoAnnotation(
                    new Rectangle2D(80, 600, 160, 30), "塗りつぶしと境界線",
                    Color.rgb(220, 40, 40), TextMemoAnnotation.FONT_GOTHIC, 12f);
            memo.setFillColor(Color.rgb(255, 255, 0));
            memo.setBorderColor(Color.rgb(0, 128, 255));
            // 改修: 境界線は色＋スタイルの両方が有効なときに描くため、実線を指定する
            memo.setBorderStyle(TextMemoAnnotation.BorderStyle.SOLID);
            memo.setOpacity(0.5);
            doc.getPage(0).getAnnotations().add(memo);
            save(doc, saved);
        }

        // PDF上のキー（Acrobat の FreeText 互換）:
        // /C=背景(塗りつぶし)色 /IC=背景色（互換） /DAの色=境界線色
        // /DSの色=テキスト色 /CA=不透明度
        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            for (PDAnnotation ann : pd.getPage(0).getAnnotations()) {
                if (!(ann instanceof PDAnnotationFreeText ft)) {
                    continue;
                }
                float[] background = ft.getColor().getComponents();
                assertEquals(1f, background[0], 0.01, "背景色 /C は黄");
                assertEquals(1f, background[1], 0.01);
                assertEquals(0f, background[2], 0.01);
                COSDictionary dict = ft.getCOSObject();
                COSArray ic = dict.getDictionaryObject(COSName.IC) instanceof COSArray arr
                        ? arr : null;
                assertNotNull(ic, "塗りつぶしの色 /IC が保存される");
                assertEquals(1f, dict.getFloat(COSName.getPDFName("ca"), 0f), 0.001f,
                        "塗りつぶし不透明度 /ca は1で保存される（再読込で消えない・改修）");
                float r0 = ic.getObject(0) instanceof org.apache.pdfbox.cos.COSNumber n
                        ? n.floatValue() : -1;
                assertEquals(1f, r0, 0.01, "塗りつぶしの色 /IC は黄");
                assertEquals(0.5f, dict.getFloat(COSName.CA, 1f), 0.001,
                        "不透明度 /CA が保存される");
                String da = ft.getDefaultAppearance();
                assertNotNull(da);
                assertTrue(da.contains("0.5019608"),
                        "境界線色は /DA の最後の非ストローク色（青）: " + da);
                String ds = ft.getDefaultStyleString();
                assertNotNull(ds, "Acrobat 用の既定スタイル /DS が保存される");
                assertTrue(ds.contains("color:#DC2828"),
                        "テキスト色は /DS の color（赤）: " + ds);
            }
        }

        // 再読込: モデルへ復元される
        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            TextMemoAnnotation memo = find(reloaded.getPage(0).getAnnotations(),
                    TextMemoAnnotation.class);
            assertEquals(Color.rgb(255, 255, 0).toString(), memo.getFillColor().toString(),
                    "塗りつぶし色が復元される");
            assertEquals(Color.rgb(0, 128, 255).toString(), memo.getBorderColor().toString(),
                    "境界線色が復元される");
            assertEquals(0.5, memo.getOpacity(), 0.01, "不透明度が復元される");
            assertEquals(220, memo.getColor().getRed() * 255, 0.5,
                    "テキストの色は /DS（color）経由で復元される");
        }
    }

    @Test
    void textMemoBorderStyleRoundTrip() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("bs-source.pdf"), 1);
        Path saved = tempDir.resolve("bs-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            TextMemoAnnotation memo = new TextMemoAnnotation(
                    new Rectangle2D(80, 600, 160, 30), "鎖線枠", Color.rgb(220, 40, 40),
                    TextMemoAnnotation.FONT_GOTHIC, 12f);
            assertEquals(TextMemoAnnotation.BorderStyle.NONE, memo.getBorderStyle(),
                    "新規作成の境界線スタイルは「境界線なし」");
            memo.setBorderColor(Color.rgb(40, 40, 40));
            memo.setBorderStyle(TextMemoAnnotation.BorderStyle.DASH_DOT);
            doc.getPage(0).getAnnotations().add(memo);
            save(doc, saved);
        }

        // PDF上のキー: PPAP2Border = スタイル名（境界線なしは書かれない）
        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            PDAnnotationFreeText freeText = null;
            for (PDAnnotation ann : pd.getPage(0).getAnnotations()) {
                if (ann instanceof PDAnnotationFreeText ft) {
                    freeText = ft;
                }
            }
            assertNotNull(freeText, "FreeText annotation が保存されている");
            assertEquals("DASH_DOT",
                    freeText.getCOSObject().getString(COSName.getPDFName("PPAP2Border")),
                    "境界線スタイルが保存される");
            // 改修: Acrobat の「境界線スタイル」プロパティ用に標準の /BS も書く
            COSDictionary bs = (COSDictionary) freeText.getCOSObject()
                    .getDictionaryObject(COSName.BS);
            assertNotNull(bs, "標準の /BS が保存される");
            PDBorderStyleDictionary borderStyle = new PDBorderStyleDictionary(bs);
            assertEquals(PDBorderStyleDictionary.STYLE_DASHED, borderStyle.getStyle(),
                    "一点鎖線は /S /D（破線）として保存される");
            assertEquals(1f, borderStyle.getWidth(), 0.001, "線幅は PPAP2 の描画と同じ 1");
            COSArray dash = bs.getCOSArray(COSName.D);
            assertNotNull(dash, "ダッシュパターン /D が保存される");
            assertEquals(4, dash.size(), "一点鎖線のパターン（5 2 1 2）");
        }

        // 再読込: スタイルが復元される
        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            TextMemoAnnotation memo = find(reloaded.getPage(0).getAnnotations(),
                    TextMemoAnnotation.class);
            assertEquals(TextMemoAnnotation.BorderStyle.DASH_DOT, memo.getBorderStyle(),
                    "境界線スタイルが復元される");
        }
    }

    @Test
    void textMemoLineSpacingRoundTrip() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("ls-source.pdf"), 1);
        Path saved = tempDir.resolve("ls-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            doc.getPage(0).getAnnotations().add(new TextMemoAnnotation(
                    new Rectangle2D(80, 600, 160, 30), "行間テスト",
                    Color.rgb(30, 90, 220), TextMemoAnnotation.FONT_GOTHIC, 12f, 1.6));
            save(doc, saved);
        }

        // PDF上のカスタムキー PPAP2Line に倍率が保存される
        try (PDDocument pd = Loader.loadPDF(saved.toFile())) {
            PDAnnotationFreeText freeText = null;
            for (PDAnnotation ann : pd.getPage(0).getAnnotations()) {
                if (ann instanceof PDAnnotationFreeText ft) {
                    freeText = ft;
                }
            }
            assertNotNull(freeText, "FreeText annotation が保存されている");
            assertEquals(1.6f,
                    freeText.getCOSObject().getFloat(
                            COSName.getPDFName("PPAP2Line"), 0f),
                    0.001f, "行間（倍率）が保存される");
        }

        // 再読込で行間が復元される
        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            TextMemoAnnotation memo = find(reloaded.getPage(0).getAnnotations(),
                    TextMemoAnnotation.class);
            assertEquals(1.6, memo.getLineSpacing(), 0.001, "行間が復元される");
        }
    }

    @Test
    void oldMemoWithBorderColorLoadsAsSolidBorder() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("old-source.pdf"), 1);

        // 境界線スタイル導入前のファイル: /C だけを持ち PPAP2Border キーが無い
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PDAnnotationFreeText old = new PDAnnotationFreeText();
            old.setRectangle(new PDRectangle(80, 600, 160, 30));
            COSArray c = new COSArray();
            c.add(new org.apache.pdfbox.cos.COSFloat(0f));
            c.add(new org.apache.pdfbox.cos.COSFloat(0f));
            c.add(new org.apache.pdfbox.cos.COSFloat(0f));
            old.getCOSObject().setItem(COSName.C, c);
            old.getCOSObject().setString(PdfAnnotationReader.KEY_FONT,
                    TextMemoAnnotation.FONT_GOTHIC);
            annotsOf(doc.getPdDocument().getPage(0)).add(old.getCOSObject());

            new PdfAnnotationReader().read(doc);
            TextMemoAnnotation memo = find(doc.getPage(0).getAnnotations(),
                    TextMemoAnnotation.class);
            assertEquals(TextMemoAnnotation.BorderStyle.SOLID, memo.getBorderStyle(),
                    "旧ファイル（境界線色あり・スタイルキーなし）は実線として読み込まれる");
            assertEquals(Color.rgb(0, 0, 0).toString(), memo.getBorderColor().toString(),
                    "境界線色 /C はそのまま復元される");
            assertEquals(TextMemoAnnotation.DEFAULT_LINE_SPACING, memo.getLineSpacing(),
                    0.001, "行間キーが無い旧ファイルは既定の行間になる");
        }
    }

    @Test
    void acrobatTextBoxWithZeroBorderWidthLoadsBorderless() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("bw0-source.pdf"), 1);

        // Acrobat製テキストボックス: 「境界線無し」は /BS << /W 0 >>（境界線幅0）で書かれる
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PDAnnotationFreeText noBorder = new PDAnnotationFreeText();
            noBorder.setRectangle(new PDRectangle(80, 600, 160, 30));
            COSArray c = new COSArray();
            c.add(new org.apache.pdfbox.cos.COSFloat(0.98f));
            c.add(new org.apache.pdfbox.cos.COSFloat(0.196f));
            c.add(new org.apache.pdfbox.cos.COSFloat(0.216f));
            noBorder.getCOSObject().setItem(COSName.C, c);
            COSDictionary bs = new COSDictionary();
            bs.setFloat(COSName.getPDFName("W"), 0f);
            noBorder.getCOSObject().setItem(COSName.BS, bs);
            annotsOf(doc.getPdDocument().getPage(0)).add(noBorder.getCOSObject());

            new PdfAnnotationReader().read(doc);
            TextMemoAnnotation memo = find(doc.getPage(0).getAnnotations(),
                    TextMemoAnnotation.class);
            assertNull(memo.getBorderColor(),
                    "/BS /W 0（境界線幅0）の境界線色はカラーなしとして読み込まれる");
            assertEquals(TextMemoAnnotation.BorderStyle.NONE, memo.getBorderStyle(),
                    "境界線スタイルも「境界線なし」になる");
        }
    }

    @Test
    void acrobatTextBoxWithoutVisibleFillLoadsAsNoFill() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("acrobat-source.pdf"), 1);

        // Acrobat製テキストボックス: 「塗りつぶし無し」は /IC（色）+ /ca（塗りつぶし
        // 不透明度）≒0 で書かれる（実ユーザーファイルで確認済み）
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PDAnnotationFreeText noFill = new PDAnnotationFreeText();
            noFill.setRectangle(new PDRectangle(80, 600, 160, 30));
            COSArray ic = new COSArray();
            ic.add(new org.apache.pdfbox.cos.COSFloat(0.98f));
            ic.add(new org.apache.pdfbox.cos.COSFloat(0.196f));
            ic.add(new org.apache.pdfbox.cos.COSFloat(0.216f));
            noFill.getCOSObject().setItem(COSName.IC, ic);
            noFill.getCOSObject().setFloat(COSName.getPDFName("ca"), 0.011765f);
            annotsOf(doc.getPdDocument().getPage(0)).add(noFill.getCOSObject());

            PDAnnotationFreeText filled = new PDAnnotationFreeText();
            filled.setRectangle(new PDRectangle(280, 600, 160, 30));
            COSArray ic2 = new COSArray();
            ic2.add(new org.apache.pdfbox.cos.COSFloat(0.98f));
            ic2.add(new org.apache.pdfbox.cos.COSFloat(0.196f));
            ic2.add(new org.apache.pdfbox.cos.COSFloat(0.216f));
            filled.getCOSObject().setItem(COSName.IC, ic2);
            annotsOf(doc.getPdDocument().getPage(0)).add(filled.getCOSObject());

            new PdfAnnotationReader().read(doc);

            List<TextMemoAnnotation> memos = new ArrayList<>();
            for (PdfAnnotationObject model : doc.getPage(0).getAnnotations()) {
                if (model instanceof TextMemoAnnotation memo) {
                    memos.add(memo);
                }
            }
            assertEquals(2, memos.size(), "FreeText 2件が読み込まれる");
            assertNull(memos.get(0).getFillColor(),
                    "Acrobatの「塗りつぶし無し」（/ca≒0）はカラーなしとして読み込まれる");
            assertNotNull(memos.get(1).getFillColor(),
                    "/ca が無い（=不透明度1）の塗りつぶし色はそのまま読み込まれる");
            assertEquals(Color.rgb(250, 50, 55).toString(),
                    memos.get(1).getFillColor().toString(), "塗りつぶし色は /IC の色");
        }
    }

    @Test
    void textMemoIsSavedWithoutBorderAndFillColor() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("memo-source.pdf"), 1);
        Path saved = tempDir.resolve("memo-saved.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            doc.getPage(0).getAnnotations().add(new TextMemoAnnotation(
                    new Rectangle2D(80, 640, 160, 30), "メモ本文", Color.rgb(30, 90, 220),
                    TextMemoAnnotation.FONT_GOTHIC, 12f));
            save(doc, saved);
        }

        // 改修: 保存されたPDFの FreeText は「境界線の色=カラーなし」「塗りつぶしの色=カラーなし」。
        // テキストの色は /DA だけが持つ。
        try (PDDocument pd = org.apache.pdfbox.Loader.loadPDF(saved.toFile())) {
            PDAnnotationFreeText freeText = null;
            for (PDAnnotation ann : pd.getPage(0).getAnnotations()) {
                if (ann instanceof PDAnnotationFreeText ft) {
                    freeText = ft;
                }
            }
            assertNotNull(freeText, "FreeText annotation が保存されている");
            assertFalse(freeText.getCOSObject().containsKey(COSName.C),
                    "境界線の色 /C は書かれない（カラーなし・改修）");
            assertFalse(freeText.getCOSObject().containsKey(COSName.getPDFName("PPAP2Border")),
                    "境界線スタイルは既定（境界線なし）のためキーを書かない");
            assertFalse(freeText.getCOSObject().containsKey(COSName.getPDFName("IC")),
                    "塗りつぶしの色 /IC は書かれない（カラーなし）");
            String da = freeText.getDefaultAppearance();
            assertTrue(da != null && da.contains("rg"), "テキストの色は /DA が持つ: " + da);
        }
    }

    @Test
    void deletedAnnotationIsRemovedOnSave() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("source2.pdf"), 1);
        Path saved = tempDir.resolve("deleted.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            PdfPage page = doc.getPage(0);

            CommentAnnotation kept = new CommentAnnotation(
                    new Rectangle2D(72, 700, 22, 22), "残す", "編集者",
                    LocalDateTime.now(), CommentStatus.OPEN, Color.rgb(220, 40, 40));
            CommentAnnotation removed = new CommentAnnotation(
                    new Rectangle2D(120, 700, 22, 22), "消す", "編集者",
                    LocalDateTime.now(), CommentStatus.OPEN, Color.rgb(220, 40, 40));
            page.getAnnotations().add(kept);
            page.getAnnotations().add(removed);

            save(doc, saved);
            PdfAnnotationWriter.markAllClean(doc);

            // 保存済みの状態からモデル上で削除して再保存 → PDFからも消える
            page.getAnnotations().remove(removed);
            save(doc, tempDir.resolve("deleted2.pdf"));
        }

        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            PdfPage page = reloaded.getPage(0);
            assertEquals(2, page.getAnnotations().size(), "削除前は2件");
        }
        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(tempDir.resolve("deleted2.pdf"))) {
            new PdfAnnotationReader().read(reloaded);
            PdfPage page = reloaded.getPage(0);
            assertEquals(1, page.getAnnotations().size(), "削除後は1件");
            assertEquals("残す", find(page.getAnnotations(), CommentAnnotation.class).getText());
        }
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

    private static InkAnnotation ink() {
        InkStroke stroke1 = new InkStroke();
        stroke1.addPoint(new InkPoint(100, 500, 0.5));
        stroke1.addPoint(new InkPoint(120, 505, 0.5));
        stroke1.addPoint(new InkPoint(140, 512, 0.5));
        InkStroke stroke2 = new InkStroke();
        stroke2.addPoint(new InkPoint(200, 400, 0.5));
        stroke2.addPoint(new InkPoint(210, 420, 0.5));
        return new InkAnnotation(null, Color.rgb(20, 130, 60), 2f, 0.5,
                List.of(stroke1, stroke2));
    }

    private static COSArray annotsOf(org.apache.pdfbox.pdmodel.PDPage pdPage) {
        COSBase base = pdPage.getCOSObject().getDictionaryObject(COSName.ANNOTS);
        if (base instanceof COSArray annots) {
            return annots;
        }
        COSArray created = new COSArray();
        pdPage.getCOSObject().setItem(COSName.ANNOTS, created);
        return created;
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
