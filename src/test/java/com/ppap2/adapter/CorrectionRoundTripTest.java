package com.ppap2.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.command.AddCorrectionCommand;
import com.ppap2.model.CorrectionObject;
import com.ppap2.model.CorrectionType;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.service.CorrectionRenderer;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;

/**
 * 校正指示の保存形式（仕様18: FreeText + Shape群）と再読込（仕様20:
 * CorrectionObject は復元せず annotation 単位で扱う）を検証する。
 */
class CorrectionRoundTripTest {

    @TempDir
    Path tempDir;

    @Test
    void correctionSavesAsFreetextAndShapesWithoutGroup() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("src.pdf"), 1);
        Path saved = tempDir.resolve("corrected.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PdfPage page = doc.getPage(0);

            // 削除指示（対象2行 → 取消線2本）
            CorrectionObject delete = new CorrectionObject(CorrectionType.DELETE,
                    List.of(new Rectangle2D(72, 100, 300, 12),
                            new Rectangle2D(72, 120, 280, 12)),
                    "削除", null);
            List<PdfAnnotationObject> members = CorrectionRenderer.render(delete, page);
            new AddCorrectionCommand(page, members, CorrectionType.DELETE).execute();

            // トルツメ（仕様19: FreeText + リーダー線 + 取消線）
            CorrectionObject toritsume = new CorrectionObject(CorrectionType.TORITSUME,
                    List.of(new Rectangle2D(72, 100, 300, 12)), "トルツメ", null);
            List<PdfAnnotationObject> members2 = CorrectionRenderer.render(toritsume, page);
            new AddCorrectionCommand(page, members2, CorrectionType.TORITSUME).execute();

            save(doc, saved);
        }

        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            PdfPage page = reloaded.getPage(0);
            List<PdfAnnotationObject> models = page.getAnnotations();

            // 削除: Line×2、トルツメ: FreeText×1 + Line×2
            assertEquals(5, models.size(), "分解後の annotation のみが保存される");
            assertEquals(4, models.stream().filter(m -> m instanceof LineAnnotation).count());
            assertEquals(1, models.stream().filter(m -> m instanceof TextMemoAnnotation).count());

            TextMemoAnnotation label = models.stream()
                    .filter(m -> m instanceof TextMemoAnnotation)
                    .map(m -> (TextMemoAnnotation) m)
                    .findFirst().orElseThrow();
            assertEquals("トルツメ", label.getText(), "指示語は FreeText として保存される");

            // 取消線は対象行の中央高さ（表示Y106 → ユーザーY736）
            boolean hasStrikeAtLineMiddle = models.stream()
                    .filter(m -> m instanceof LineAnnotation)
                    .map(m -> (LineAnnotation) m)
                    .anyMatch(l -> Math.abs(l.getStart().getY() - 736) < 0.5
                            && Math.abs(l.getEnd().getY() - 736) < 0.5
                            && Math.abs(l.getStart().getX() - 72) < 0.5);
            assertTrue(hasStrikeAtLineMiddle, "取消線の位置・高さがユーザー空間で保存される");

            // 仕様20: CorrectionObject（グループ）は復元されない
            for (PdfAnnotationObject model : models) {
                assertTrue(model.getGroupId().isEmpty(), "再読込後はグループ無し");
            }
        }
    }

    /** MainViewModel と同じ保存手順。 */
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
}
