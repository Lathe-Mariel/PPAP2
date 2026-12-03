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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.command.UndoManager;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * Selectツールの Shift+クリックによる複数選択（改修）を検証する。
 */
class AnnotationViewModelShiftSelectionTest {

    private static final Color RED = Color.rgb(220, 40, 40);

    @TempDir
    Path tempDir;

    @Test
    void shiftClickAddsAndRemovesSelection() throws IOException {
        try (PdfDocument doc = load("shift.pdf", 1)) {
            PdfPage page = doc.getPage(0);
            AnnotationViewModel vm = vm(page);
            SquareAnnotation a = square(100, 600);
            SquareAnnotation b = square(200, 600);
            vm.addShape(page, a);
            vm.addShape(page, b);

            vm.select(a, page);
            vm.toggleSelection(b, page);
            assertTrue(vm.isSelected(a), "既存の選択を維持する");
            assertTrue(vm.isSelected(b), "Shift+クリックで追加選択される");

            vm.toggleSelection(a, page);
            assertFalse(vm.isSelected(a), "選択済みをShift+クリックすると解除される");
            assertTrue(vm.isSelected(b), "他の選択は維持される");

            vm.toggleSelection(b, page);
            assertTrue(vm.getSelection().isEmpty());
            assertEquals(null, vm.selectionPageProperty().get(), "全解除でページもクリア");
        }
    }

    @Test
    void shiftClickTogglesGroupAsWhole() throws IOException {
        try (PdfDocument doc = load("group.pdf", 1)) {
            PdfPage page = doc.getPage(0);
            AnnotationViewModel vm = vm(page);
            SquareAnnotation a = square(100, 600);
            SquareAnnotation b = square(200, 600);
            UUID groupId = UUID.randomUUID();
            a.setGroupId(groupId);
            b.setGroupId(groupId);
            vm.addShape(page, a);
            vm.addShape(page, b);

            vm.select(a, page);
            assertTrue(vm.isSelected(a) && vm.isSelected(b), "グループ全体が選択される");

            vm.toggleSelection(b, page);
            assertTrue(vm.getSelection().isEmpty(), "グループ全体が解除される");

            vm.toggleSelection(b, page);
            assertTrue(vm.isSelected(a) && vm.isSelected(b), "グループ全体が追加される");
        }
    }

    @Test
    void shiftClickOnAnotherPageReplacesSelection() throws IOException {
        try (PdfDocument doc = load("pages.pdf", 2)) {
            PdfPage page1 = doc.getPage(0);
            PdfPage page2 = doc.getPage(1);
            AnnotationViewModel vm = new AnnotationViewModel(new UndoManager(),
                    annotation -> page1.getAnnotations().contains(annotation) ? page1 : page2,
                    () -> { });
            SquareAnnotation a = square(100, 600);
            SquareAnnotation b = square(100, 600);
            vm.addShape(page1, a);
            vm.addShape(page2, b);

            vm.select(a, page1);
            vm.toggleSelection(b, page2);

            assertFalse(vm.isSelected(a), "別ページの選択は置き換えられる");
            assertTrue(vm.isSelected(b));
            assertEquals(page2, vm.selectionPageProperty().get());
        }
    }

    private PdfDocument load(String name, int pages) throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve(name), pages);
        return new PdfBoxDocumentAdapter().load(pdf);
    }

    private static AnnotationViewModel vm(PdfPage page) {
        return new AnnotationViewModel(new UndoManager(), annotation -> page, () -> { });
    }

    private static SquareAnnotation square(double x, double y) {
        return new SquareAnnotation(new Rectangle2D(x, y, 60, 40), RED, 2f);
    }
}
