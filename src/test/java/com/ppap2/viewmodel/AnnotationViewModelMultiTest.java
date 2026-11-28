package com.ppap2.viewmodel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.command.UndoManager;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 投げ縄の複数選択向け操作（1操作 = 1 Undo）を検証する。
 */
class AnnotationViewModelMultiTest {

    private static final Color RED = Color.rgb(220, 40, 40);
    private static final Color BLUE = Color.rgb(30, 90, 220);

    @TempDir
    Path tempDir;

    @Test
    void changeColorAllAppliesToEveryTargetAsOneUndo() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("color.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            PdfPage page = doc.getPage(0);
            UndoManager undoManager = new UndoManager();
            AnnotationViewModel vm = vm(undoManager, page);

            TextMemoAnnotation memo = memo();
            HighlightAnnotation highlight = new HighlightAnnotation(
                    List.of(new Rectangle2D(72, 650, 100, 12)), HighlightAnnotation.YELLOW);
            vm.addTextMemo(page, memo);
            vm.addHighlight(page, highlight);

            vm.changeColorAll(List.of(memo, highlight), BLUE);
            assertEquals(BLUE, memo.getColor());
            assertEquals(BLUE, highlight.getColor());

            // 1回の Undo で全対象が元へ戻る
            undoManager.undo();
            assertEquals(RED, memo.getColor());
            assertEquals(HighlightAnnotation.YELLOW, highlight.getColor());
        }
    }

    @Test
    void changeStrokeWidthAllAppliesToShapeAndInkAsOneUndo() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("width.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            PdfPage page = doc.getPage(0);
            UndoManager undoManager = new UndoManager();
            AnnotationViewModel vm = vm(undoManager, page);

            SquareAnnotation square = new SquareAnnotation(
                    new Rectangle2D(100, 600, 80, 50), RED, 3f);
            InkAnnotation ink = ink();
            vm.addShape(page, square);
            vm.addInk(page, ink);

            vm.changeStrokeWidthAll(List.of(square, ink), 2f);
            assertEquals(2f, square.getStrokeWidth());
            assertEquals(2f, ink.getStrokeWidth());

            undoManager.undo();
            assertEquals(3f, square.getStrokeWidth());
            assertEquals(5f, ink.getStrokeWidth());
        }
    }

    @Test
    void changeOpacityAllAppliesToMemoAndInkAsOneUndo() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("opacity.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            PdfPage page = doc.getPage(0);
            UndoManager undoManager = new UndoManager();
            AnnotationViewModel vm = vm(undoManager, page);

            TextMemoAnnotation memo = memo();
            InkAnnotation ink = ink();
            vm.addTextMemo(page, memo);
            vm.addInk(page, ink);

            vm.changeOpacityAll(List.of(memo, ink), 0.5);
            assertEquals(0.5, memo.getOpacity(), 0.0001);
            assertEquals(0.5, ink.getOpacity(), 0.0001);

            undoManager.undo();
            assertEquals(1.0, memo.getOpacity(), 0.0001);
            assertEquals(1.0, ink.getOpacity(), 0.0001);
        }
    }

    @Test
    void duplicateAllAddsCopiesAndUndoesAsOne() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("dupall.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            PdfPage page = doc.getPage(0);
            UndoManager undoManager = new UndoManager();
            AnnotationViewModel vm = vm(undoManager, page);

            SquareAnnotation first = new SquareAnnotation(
                    new Rectangle2D(100, 600, 80, 50), RED, 3f);
            SquareAnnotation second = new SquareAnnotation(
                    new Rectangle2D(250, 600, 80, 50), RED, 3f);
            vm.addShape(page, first);
            vm.addShape(page, second);

            List<PdfAnnotationObject> copies = vm.duplicateAll(List.of(first, second));
            assertEquals(2, copies.size());
            assertEquals(4, page.getAnnotations().size(), "複製が全件追加される");
            assertEquals(2, vm.getSelection().size(), "複製がまとめて選択される");
            assertTrue(vm.getSelection().containsAll(copies));
            // 元より少し右下（表示空間で +12pt）へ配置される
            assertEquals(first.getBounds().getMinX() + 12,
                    copies.get(0).getBounds().getMinX(), 0.01);

            // 1回の Undo で複製が全件消える
            undoManager.undo();
            assertEquals(2, page.getAnnotations().size());
            assertTrue(page.getAnnotations().contains(first));
            assertTrue(page.getAnnotations().contains(second));
        }
    }

    private static AnnotationViewModel vm(UndoManager undoManager, PdfPage page) {
        return new AnnotationViewModel(undoManager, annotation -> page, () -> { });
    }

    private static TextMemoAnnotation memo() {
        return new TextMemoAnnotation(new Rectangle2D(72, 700, 100, 30), "メモ",
                RED, TextMemoAnnotation.FONT_GOTHIC, 12);
    }

    private static InkAnnotation ink() {
        InkAnnotation ink = new InkAnnotation(RED, 5f, 1.0);
        InkStroke stroke = new InkStroke();
        stroke.addPoint(new InkPoint(10, 10, 0.5));
        stroke.addPoint(new InkPoint(50, 50, 0.5));
        ink.addStroke(stroke);
        return ink;
    }
}
