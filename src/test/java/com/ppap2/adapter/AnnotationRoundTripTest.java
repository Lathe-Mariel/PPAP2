package com.ppap2.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationStrikeout;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.model.ArrowStyle;
import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.CommentAnnotation;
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
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.model.UnsupportedAnnotation;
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

            // 他ツール製 StrikeOut を /Annots へ直接埋め込む（温存対象、編集不可）
            PDAnnotationStrikeout strikeOut = new PDAnnotationStrikeout();
            strikeOut.setRectangle(new PDRectangle(100, 600, 200, 14));
            annotsOf(doc.getPdDocument().getPage(0)).add(strikeOut.getCOSObject());

            new PdfAnnotationReader().read(doc);

            page.getAnnotations().add(new CommentAnnotation(
                    new Rectangle2D(72, 700, 22, 22), "校正の件", "編集者",
                    LocalDateTime.of(2026, 1, 15, 10, 30), CommentStatus.RESOLVED,
                    Color.rgb(220, 40, 40)));
            page.getAnnotations().add(new TextMemoAnnotation(null,
                    new Rectangle2D(80, 640, 160, 30), Color.rgb(30, 90, 220),
                    "ここ全角スペース", TextMemoAnnotation.FONT_MINCHO, 14, 90));
            page.getAnnotations().add(new HighlightAnnotation(
                    List.of(new Rectangle2D(72, 500, 200, 12),
                            new Rectangle2D(72, 486, 150, 12)),
                    HighlightAnnotation.YELLOW));
            page.getAnnotations().add(ink());
            page.getAnnotations().add(new LineAnnotation(null,
                    new Point2D(100, 300), new Point2D(300, 350),
                    Color.rgb(220, 40, 40), 2f, ArrowStyle.END_ARROW));
            page.getAnnotations().add(new SquareAnnotation(null,
                    new Rectangle2D(350, 200, 80, 50), Color.rgb(30, 90, 220), 3f, 0.6));
            page.getAnnotations().add(new CircleAnnotation(
                    new Rectangle2D(450, 200, 60, 60), Color.rgb(40, 40, 40), 1f));

            save(doc, saved);
        }

        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            PdfPage page = reloaded.getPage(0);
            List<PdfAnnotationObject> models = page.getAnnotations();

            // 対応7種 + 未対応（StrikeOut）= 8
            assertEquals(8, models.size(), "保存したannotationは全て再読込される");

            CommentAnnotation comment = find(models, CommentAnnotation.class);
            assertEquals("校正の件", comment.getText());
            assertEquals("編集者", comment.getAuthor());
            assertEquals(CommentStatus.RESOLVED, comment.getStatus());
            assertEquals(LocalDateTime.of(2026, 1, 15, 10, 30), comment.getCreatedAt());
            assertEquals(72, comment.getBounds().getMinX(), 0.01);
            assertEquals(700, comment.getBounds().getMinY(), 0.01);
            assertEquals(22, comment.getBounds().getWidth(), 0.01);

            TextMemoAnnotation memo = find(models, TextMemoAnnotation.class);
            assertEquals("ここ全角スペース", memo.getText());
            assertEquals(TextMemoAnnotation.FONT_MINCHO, memo.getFontFamily());
            assertEquals(14, memo.getFontSize(), 0.01);
            assertEquals(90, memo.getRotation());
            assertEquals(80, memo.getBounds().getMinX(), 0.01);
            assertEquals(640, memo.getBounds().getMinY(), 0.01);
            assertEquals(30, memo.getBounds().getHeight(), 0.01);

            HighlightAnnotation highlight = find(models, HighlightAnnotation.class);
            assertEquals(2, highlight.getQuads().size());
            assertEquals(72, highlight.getQuads().get(0).getMinX(), 0.01);
            assertEquals(500, highlight.getQuads().get(0).getMinY(), 0.01);
            assertEquals(200, highlight.getQuads().get(0).getWidth(), 0.01);
            assertEquals(12, highlight.getQuads().get(0).getHeight(), 0.01);
            assertEquals(150, highlight.getQuads().get(1).getWidth(), 0.01);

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
            assertEquals(ArrowStyle.END_ARROW, line.getArrowStyle());

            SquareAnnotation square = find(models, SquareAnnotation.class);
            assertEquals(350, square.getBounds().getMinX(), 0.01);
            assertEquals(80, square.getBounds().getWidth(), 0.01);
            assertEquals(3f, square.getStrokeWidth(), 0.01);
            assertEquals(0.6, square.getOpacity(), 0.01, "図形の不透明度も /CA で保存される");

            CircleAnnotation circle = find(models, CircleAnnotation.class);
            assertEquals(450, circle.getBounds().getMinX(), 0.01);
            assertEquals(60, circle.getBounds().getHeight(), 0.01);
            assertEquals(1f, circle.getStrokeWidth(), 0.01);
            assertEquals(1.0, circle.getOpacity(), 0.01, "不透明度1の図形に /CA は書かれない");

            // 他ツール製 annotation は属性を変えず温存される
            UnsupportedAnnotation preserved = find(models, UnsupportedAnnotation.class);
            assertEquals("StrikeOut", preserved.getSubtype());
            assertEquals(100, preserved.getBounds().getMinX(), 0.01);
            assertEquals(200, preserved.getBounds().getWidth(), 0.01);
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
