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

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import com.ppap2.command.UndoManager;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.PdfPage;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** 手書き（Ink）のハンドルリサイズ（ライブ変更 + 確定で1 Undo・改修）を検証する。 */
class InkResizeTest {

    private static final Color RED = Color.rgb(220, 40, 40);

    @Test
    void resizeInkDirectThenCommitUndoesAndRedoesAsOne() {
        PdfPage page = new PdfPage(new PDPage(new PDRectangle(600, 800)));
        UndoManager undoManager = new UndoManager();
        AtomicInteger modified = new AtomicInteger();
        AnnotationViewModel vm = new AnnotationViewModel(
                undoManager, annotation -> page, modified::incrementAndGet);

        InkAnnotation ink = ink();
        Rectangle2D originalBounds = ink.getBounds();
        List<InkStroke> originalStrokes = ink.copyStrokes();
        assertEquals(24, originalBounds.getWidth(), 0.001);

        // ドラッグ中は履歴に登録せずライブ変更
        vm.resizeInkDirect(ink, new Rectangle2D(0, 0, 50, 70));
        assertEquals(50, ink.getBounds().getWidth(), 1e-6);
        assertEquals(70, ink.getBounds().getHeight(), 1e-6);
        assertFalse(undoManager.canUndoProperty().get(), "ドラッグ中は Undo を積まない");

        // 確定で1操作として登録
        vm.commitInkResize(ink, originalStrokes, originalBounds);
        assertEquals(1, modified.get(), "確定時に未保存マークが通知される");
        assertEquals("リサイズ", undoManager.undoDescriptionProperty().get());

        undoManager.undo();
        assertEquals(24, ink.getBounds().getWidth(), 1e-6, "Undoで点列と枠が戻る");
        assertEquals(10, ink.getStrokes().get(0).getPoints().get(0).getX(), 1e-6);

        undoManager.redo();
        assertEquals(50, ink.getBounds().getWidth(), 1e-6);
        assertEquals(2, ink.getStrokes().get(0).getPoints().get(0).getX(), 1e-6);
    }

    @Test
    void commitWithoutGeometryChangeAddsNoUndo() {
        PdfPage page = new PdfPage(new PDPage(new PDRectangle(600, 800)));
        UndoManager undoManager = new UndoManager();
        AnnotationViewModel vm = new AnnotationViewModel(
                undoManager, annotation -> page, () -> { });

        InkAnnotation ink = ink();
        Rectangle2D bounds = ink.getBounds();
        List<InkStroke> strokes = ink.copyStrokes();

        vm.resizeInkDirect(ink, bounds);
        vm.commitInkResize(ink, strokes, bounds);

        assertFalse(undoManager.canUndoProperty().get());
        assertTrue(ink.getBounds().equals(bounds));
    }

    private static InkAnnotation ink() {
        InkStroke stroke = new InkStroke();
        stroke.addPoint(new InkPoint(10, 20, 0.5));
        stroke.addPoint(new InkPoint(30, 50, 0.5));
        return new InkAnnotation(null, RED, 2f, 1.0, List.of(stroke));
    }
}
