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

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import com.ppap2.command.UndoManager;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentStatus;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 別ページへのドラッグ移動を Undo できることの検証（改修）。
 */
class AnnotationMoveToPageTest {

    @Test
    void commitToPageIsUndoableAndMarksModified() {
        PdfPage source = page();
        PdfPage target = page();
        CommentAnnotation annotation = comment();
        source.getAnnotations().add(annotation);
        Map<PdfAnnotationObject, PdfPage> pages = Map.of(annotation, source);

        UndoManager undoManager = new UndoManager();
        AtomicInteger modified = new AtomicInteger();
        AnnotationViewModel vm = new AnnotationViewModel(
                undoManager, pages::get, modified::incrementAndGet);

        // ドラッグ中のライブ移動ぶんを適用してから確定する
        annotation.translate(50, 60);
        vm.commitMoveToPage(List.of(annotation), target, 50, 60);

        assertFalse(source.getAnnotations().contains(annotation), "移動元から除去される");
        assertTrue(target.getAnnotations().contains(annotation), "移動先へ追加される");
        assertEquals(1, modified.get(), "未保存変更として扱う");

        undoManager.undo();
        assertTrue(source.getAnnotations().contains(annotation), "Undoで移動元へ戻る");
        assertFalse(target.getAnnotations().contains(annotation));
        assertEquals(new Rectangle2D(10, 10, 22, 22), annotation.getBounds(),
                "Undoで元の座標へ戻る");

        undoManager.redo();
        assertTrue(target.getAnnotations().contains(annotation), "Redoで移動先へ戻る");
        assertEquals(new Rectangle2D(60, 70, 22, 22), annotation.getBounds());
    }

    private static PdfPage page() {
        return new PdfPage(new PDPage(new PDRectangle(600, 800)));
    }

    private static CommentAnnotation comment() {
        return new CommentAnnotation(new Rectangle2D(10, 10, 22, 22), "コメント", "編集者",
                LocalDateTime.now(), CommentStatus.OPEN, Color.rgb(220, 40, 40));
    }
}
