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

package com.ppap2.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentStatus;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 作業一覧の「取り消し」コマンド（改修）の検証。
 */
class CancelWorkCommandTest {

    @TempDir
    Path tempDir;

    @Test
    void deleteRemovesCreatedObjectAndUndoRestoresIt() throws IOException {
        try (PdfDocument doc = load()) {
            PdfPage page = doc.getPage(0);
            CommentAnnotation created = comment("作成");
            page.getAnnotations().add(created);

            CancelWorkCommand command = CancelWorkCommand.delete(page, created);
            command.execute();
            assertFalse(page.getAnnotations().contains(created), "生成したオブジェクトを削除する");

            command.undo();
            assertTrue(page.getAnnotations().contains(created), "Undoで元に戻る");
        }
    }

    @Test
    void revertReplacesModelWithSnapshotAndUndoRestoresCurrentModel() throws IOException {
        try (PdfDocument doc = load()) {
            PdfPage page = doc.getPage(0);
            CommentAnnotation current = comment("編集後");
            page.getAnnotations().add(current);
            // 作業前の状態（本文「作業前」）のスナップショット
            CommentAnnotation snapshot = (CommentAnnotation) comment("作業前").copy();

            CancelWorkCommand command = CancelWorkCommand.revert(page, current, snapshot);
            command.execute();

            assertEquals(1, page.getAnnotations().size());
            PdfAnnotationObject restored = page.getAnnotations().get(0);
            assertNotSame(current, restored, "作業前の複製へ差し替える");
            assertEquals("作業前", ((CommentAnnotation) restored).getText());
            assertEquals("編集後", current.getText(), "差し替え前のモデルは変更しない");

            command.undo();
            assertSame(current, page.getAnnotations().get(0), "Undoで差し替え前のモデルへ戻る");
        }
    }

    @Test
    void restoreReaddsDeletedObjectAtOriginalPosition() throws IOException {
        try (PdfDocument doc = load()) {
            PdfPage page = doc.getPage(0);
            CommentAnnotation first = comment("1");
            CommentAnnotation deleted = comment("2");
            CommentAnnotation last = comment("3");
            page.getAnnotations().addAll(first, deleted, last);
            int position = page.getAnnotations().indexOf(deleted);
            page.getAnnotations().remove(deleted);

            CancelWorkCommand command = CancelWorkCommand.restore(page, deleted, position);
            command.execute();
            assertEquals(1, page.getAnnotations().indexOf(deleted), "元の位置へ復元する");
            assertEquals(3, page.getAnnotations().size());

            command.undo();
            assertFalse(page.getAnnotations().contains(deleted));
        }
    }

    private PdfDocument load() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("cancel.pdf"), 1);
        return new PdfBoxDocumentAdapter().load(pdf);
    }

    private static CommentAnnotation comment(String text) {
        return new CommentAnnotation(new Rectangle2D(10, 10, 22, 22), text, "編集者",
                LocalDateTime.now(), CommentStatus.OPEN, Color.rgb(220, 40, 40));
    }
}
