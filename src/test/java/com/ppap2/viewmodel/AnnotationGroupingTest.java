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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import com.ppap2.command.UndoManager;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** 複数選択したオブジェクトのグループ化・解除（改修）を検証する。 */
class AnnotationGroupingTest {

    private static final Color RED = Color.rgb(220, 40, 40);

    @Test
    void groupAndUngroupAreUndoable() {
        PdfPage page = new PdfPage(new PDPage(new PDRectangle(600, 800)));
        UndoManager undoManager = new UndoManager();
        AtomicInteger modified = new AtomicInteger();
        AnnotationViewModel vm = new AnnotationViewModel(
                undoManager, annotation -> page, modified::incrementAndGet);
        SquareAnnotation a = square(10, 10);
        SquareAnnotation b = square(40, 10);
        page.getAnnotations().addAll(List.of(a, b));

        vm.groupSelection(List.of(a, b));
        assertTrue(a.getGroupId().isPresent());
        assertEquals(a.getGroupId(), b.getGroupId(), "同じグループIDになる");
        assertEquals(0, modified.get(), "グループ化は保存PDFに影響しないため未保存マークしない");

        // グループ化後は、1つ選択すると構成メンバー全体が選択される
        vm.select(a, page);
        assertTrue(vm.getSelection().containsAll(List.of(a, b)));

        undoManager.undo();
        assertFalse(a.getGroupId().isPresent());
        assertFalse(b.getGroupId().isPresent());

        undoManager.redo();
        assertTrue(a.getGroupId().isPresent());
        assertEquals(a.getGroupId(), b.getGroupId());

        vm.ungroupSelection(List.of(a));
        assertFalse(a.getGroupId().isPresent());
        assertFalse(b.getGroupId().isPresent(), "グループ全体が解除される");

        undoManager.undo();
        assertTrue(a.getGroupId().isPresent());
        assertEquals(a.getGroupId(), b.getGroupId());
    }

    @Test
    void groupingMergesExistingGroups() {
        PdfPage page = new PdfPage(new PDPage(new PDRectangle(600, 800)));
        AnnotationViewModel vm = new AnnotationViewModel(
                new UndoManager(), annotation -> page, () -> { });
        SquareAnnotation a = square(10, 10);
        SquareAnnotation b = square(40, 10);
        SquareAnnotation c = square(70, 10);
        SquareAnnotation d = square(100, 10);
        page.getAnnotations().addAll(List.of(a, b, c, d));

        vm.groupSelection(List.of(a, b));
        vm.groupSelection(List.of(c, d));
        assertNotEquals(a.getGroupId(), c.getGroupId());

        // 既存グループの一部を選んでグループ化すると、両グループが統合される
        vm.groupSelection(List.of(a, c));
        assertEquals(a.getGroupId(), b.getGroupId());
        assertEquals(a.getGroupId(), c.getGroupId());
        assertEquals(a.getGroupId(), d.getGroupId());
    }

    @Test
    void singleSelectionIsNotGrouped() {
        PdfPage page = new PdfPage(new PDPage(new PDRectangle(600, 800)));
        UndoManager undoManager = new UndoManager();
        AnnotationViewModel vm = new AnnotationViewModel(
                undoManager, annotation -> page, () -> { });
        SquareAnnotation a = square(10, 10);
        page.getAnnotations().add(a);

        vm.groupSelection(List.of(a));
        assertFalse(a.getGroupId().isPresent());
        assertFalse(undoManager.canUndoProperty().get());
    }

    private static SquareAnnotation square(double x, double y) {
        return new SquareAnnotation(new Rectangle2D(x, y, 20, 20), RED, 2f);
    }
}
