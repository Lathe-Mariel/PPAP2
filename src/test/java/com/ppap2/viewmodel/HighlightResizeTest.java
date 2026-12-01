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

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import com.ppap2.command.UndoManager;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.PdfPage;

import javafx.geometry.Rectangle2D;

/** ハイライトの長さ変更（ライブ変更 + 確定で1 Undo・改修）を検証する。 */
class HighlightResizeTest {

    @Test
    void resizeHighlightDirectThenCommitUndoesAndRedoesAsOne() {
        PdfPage page = new PdfPage(new PDPage(new PDRectangle(600, 800)));
        UndoManager undoManager = new UndoManager();
        AtomicInteger modified = new AtomicInteger();
        AnnotationViewModel vm = new AnnotationViewModel(
                undoManager, annotation -> page, modified::incrementAndGet);

        HighlightAnnotation highlight = new HighlightAnnotation(
                List.of(new Rectangle2D(100, 500, 100, 12)),
                HighlightAnnotation.YELLOW);
        List<Rectangle2D> originalQuads = highlight.copyQuads();

        // ドラッグ中は履歴に登録せずライブ変更
        vm.resizeHighlightDirect(highlight,
                List.of(new Rectangle2D(100, 500, 200, 12)));
        assertEquals(200, highlight.getQuads().get(0).getWidth(), 0.001);
        assertEquals(200, highlight.getBounds().getWidth(), 0.001);
        assertFalse(undoManager.canUndoProperty().get(), "ドラッグ中は Undo を積まない");

        // 確定で1操作として登録
        vm.commitHighlightResize(highlight, originalQuads);
        assertEquals(1, modified.get(), "確定時に未保存マークが通知される");
        assertEquals("リサイズ", undoManager.undoDescriptionProperty().get());

        undoManager.undo();
        assertEquals(100, highlight.getQuads().get(0).getWidth(), 0.001);
        assertEquals(100, highlight.getBounds().getWidth(), 0.001);

        undoManager.redo();
        assertEquals(200, highlight.getQuads().get(0).getWidth(), 0.001);
        assertEquals(200, highlight.getBounds().getWidth(), 0.001);
    }

    @Test
    void commitWithoutGeometryChangeAddsNoUndo() {
        PdfPage page = new PdfPage(new PDPage(new PDRectangle(600, 800)));
        UndoManager undoManager = new UndoManager();
        AtomicInteger modified = new AtomicInteger();
        AnnotationViewModel vm = new AnnotationViewModel(
                undoManager, annotation -> page, modified::incrementAndGet);

        HighlightAnnotation highlight = new HighlightAnnotation(
                List.of(new Rectangle2D(100, 500, 100, 12)),
                HighlightAnnotation.YELLOW);
        List<Rectangle2D> originalQuads = highlight.copyQuads();

        vm.resizeHighlightDirect(highlight, originalQuads);
        vm.commitHighlightResize(highlight, originalQuads);

        assertFalse(undoManager.canUndoProperty().get());
        assertEquals(0, modified.get(), "位置・長さが変わらなければ未保存マークしない");
    }
}
