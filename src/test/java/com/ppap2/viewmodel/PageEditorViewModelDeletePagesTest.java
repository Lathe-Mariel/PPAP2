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

package com.ppap2.viewmodel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.command.UndoManager;
import com.ppap2.model.PdfDocument;
import com.ppap2.testutil.TestPdfGenerator;

/**
 * サムネイルの複数選択によるページ削除（{@link PageEditorViewModel#deletePages}・改修）のテスト。
 */
class PageEditorViewModelDeletePagesTest {

    @TempDir
    Path tempDir;

    @Test
    void deletesSelectedPagesAsOneUndo() throws IOException {
        PdfDocument doc = new PdfBoxDocumentAdapter().load(
                TestPdfGenerator.generateTextPdf(tempDir.resolve("multi-delete.pdf"), 4));
        try {
            PdfViewerViewModel viewer = new PdfViewerViewModel();
            viewer.setDocument(doc);
            UndoManager undo = new UndoManager();
            PageEditorViewModel editor = new PageEditorViewModel(undo, viewer);

            editor.deletePages(List.of(0, 2));

            assertEquals(2, doc.getPageCount());
            assertEquals("ページ削除（2ページ）",
                    undo.undoDescriptionProperty().get());
            undo.undo();
            assertEquals(4, doc.getPageCount(), "1回の Undo で選択した全ページが戻る");
        } finally {
            doc.close();
        }
    }

    @Test
    void ignoresDuplicatesAndOutOfRangeIndices() throws IOException {
        PdfDocument doc = new PdfBoxDocumentAdapter().load(
                TestPdfGenerator.generateTextPdf(tempDir.resolve("guarded.pdf"), 3));
        try {
            PdfViewerViewModel viewer = new PdfViewerViewModel();
            viewer.setDocument(doc);
            UndoManager undo = new UndoManager();
            PageEditorViewModel editor = new PageEditorViewModel(undo, viewer);

            editor.deletePages(Arrays.asList(1, 1, -1, 3, null));

            assertEquals(2, doc.getPageCount());
            assertTrue(undo.canUndoProperty().get());
        } finally {
            doc.close();
        }
    }
}
