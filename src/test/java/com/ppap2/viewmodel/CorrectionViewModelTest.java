package com.ppap2.viewmodel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.command.UndoManager;
import com.ppap2.model.CorrectionType;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.PdfSelection;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;

/**
 * CorrectionViewModel の生成・一覧・undo/redo 追跡（仕様17: 1指示 = 1グループ = 1 undo）。
 */
class CorrectionViewModelTest {

    @TempDir
    Path tempDir;

    @Test
    void createAddsGroupAsOneUndoAndTracksList() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("correct.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            PdfPage page = doc.getPage(0);
            UndoManager undoManager = new UndoManager();
            CorrectionViewModel vm = new CorrectionViewModel(undoManager, () -> { });

            List<PdfAnnotationObject> members = vm.create(page,
                    new PdfSelection(0, "トルツメ対象",
                            List.of(new Rectangle2D(72, 100, 300, 12))),
                    CorrectionType.TORITSUME, null);

            assertFalse(members.isEmpty(), "指示は構成 annotation を返す");
            UUID groupId = members.get(0).getGroupId().orElseThrow();
            for (PdfAnnotationObject member : members) {
                assertEquals(groupId, member.getGroupId().orElseThrow(), "同一グループ");
                assertTrue(page.getAnnotations().contains(member), "ページへ追加済み");
            }
            assertEquals(1, vm.getCorrections().size(), "作成直後は一覧に1件");

            // undo → ページから消え、一覧からも外れる
            undoManager.undo();
            vm.refresh(doc);
            assertTrue(page.getAnnotations().isEmpty(), "undoで全メンバーが除去される");
            assertTrue(vm.getCorrections().isEmpty(), "一覧からも消える");

            // redo → 元に戻る（一覧にも復活）
            undoManager.redo();
            vm.refresh(doc);
            assertEquals(members.size(), page.getAnnotations().size(), "redoで全メンバー復帰");
            assertEquals(1, vm.getCorrections().size(), "一覧にも復活");
        }
    }

    @Test
    void correctionListFollowsMemberPresence() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("delete.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            PdfPage page = doc.getPage(0);
            UndoManager undoManager = new UndoManager();
            CorrectionViewModel vm = new CorrectionViewModel(undoManager, () -> { });

            List<PdfAnnotationObject> members = vm.create(page,
                    new PdfSelection(0, "対象",
                            List.of(new Rectangle2D(72, 100, 300, 12),
                                    new Rectangle2D(72, 120, 280, 12))),
                    CorrectionType.DELETE, null);
            assertEquals(2, members.size(), "対象2行 = 取消線2本");

            // メンバーが1つ残っている間は一覧にも残る
            page.getAnnotations().remove(members.get(0));
            vm.refresh(doc);
            assertEquals(1, vm.getCorrections().size(), "実在メンバーがあれば一覧に残る");

            // 全メンバーが消えたら一覧から外れる
            page.getAnnotations().remove(members.get(1));
            vm.refresh(doc);
            assertTrue(vm.getCorrections().isEmpty(), "メンバー不在の一覧は空になる");

            // clear は全エントリを破棄する（文書再読込時）
            vm.create(page, new PdfSelection(0, "x",
                    List.of(new Rectangle2D(72, 100, 300, 12))),
                    CorrectionType.CONFIRM, null);
            vm.clear();
            assertTrue(vm.getCorrections().isEmpty());
        }
    }
}
