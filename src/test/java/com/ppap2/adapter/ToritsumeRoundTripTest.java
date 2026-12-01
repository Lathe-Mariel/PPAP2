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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.command.UndoManager;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.PdfSelection;
import com.ppap2.testutil.TestPdfGenerator;
import com.ppap2.viewmodel.AnnotationViewModel;

import javafx.geometry.Rectangle2D;

/**
 * トルツメ（仕様19）の保存形式と再読込を検証する。
 *
 * <p>セッション中は複数行の取消線を1グループとして束ねるが、保存PDFには
 * グループIDを含めず、再読込後は個別の Line annotation として扱う。</p>
 */
class ToritsumeRoundTripTest {

    @TempDir
    Path tempDir;

    @Test
    void toritsumeSavesAsLinesWithoutGroup() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("src.pdf"), 1);
        Path saved = tempDir.resolve("toritsume.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PdfPage page = doc.getPage(0);
            AnnotationViewModel vm = new AnnotationViewModel(
                    new UndoManager(), annotation -> null, () -> { });

            // 対象2行 → 取消線2本（1グループ・1 Undo）
            List<PdfAnnotationObject> members = vm.addToritsume(page,
                    new PdfSelection(0, "トルツメ対象",
                            List.of(new Rectangle2D(72, 100, 300, 12),
                                    new Rectangle2D(72, 120, 280, 12))));

            assertEquals(2, members.size(), "対象2行 = 取消線2本");
            UUID groupId = members.get(0).getGroupId().orElseThrow();
            for (PdfAnnotationObject member : members) {
                assertEquals(groupId, member.getGroupId().orElseThrow(), "同一グループ");
                assertTrue(page.getAnnotations().contains(member), "ページへ追加済み");
            }

            save(doc, saved);
        }

        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            PdfPage page = reloaded.getPage(0);
            List<PdfAnnotationObject> models = page.getAnnotations();

            // 取消線（Line）のみが保存される
            assertEquals(2, models.size(), "トルツメは取消線のみ");
            assertEquals(2, models.stream().filter(m -> m instanceof LineAnnotation).count());

            // 1行目の中央高さ（表示Y106 → ユーザーY≈736）に取消線が保存される
            boolean hasStrikeAtFirstLine = models.stream()
                    .filter(m -> m instanceof LineAnnotation)
                    .map(m -> (LineAnnotation) m)
                    .anyMatch(l -> Math.abs(l.getStart().getY() - 736) < 1.0
                            && Math.abs(l.getEnd().getY() - 736) < 1.0
                            && Math.abs(l.getStart().getX() - 72) < 0.5
                            && Math.abs(l.getEnd().getX() - 372) < 0.5);
            assertTrue(hasStrikeAtFirstLine,
                    "取消線の位置・高さがユーザー空間で保存される");

            // グループIDは保存PDFに含まれない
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
