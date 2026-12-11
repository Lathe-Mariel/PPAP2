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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentStatus;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 別ページへの移動（ドラッグ・改修）の検証。
 */
class MoveObjectToPageCommandTest {

    @Test
    void movesToTargetPageAndUndoRestoresPageAndOrder() {
        PdfPage source = page();
        PdfPage target = page();
        CommentAnnotation a = comment("A");
        CommentAnnotation b = comment("B");
        CommentAnnotation c = comment("C");
        source.getAnnotations().addAll(a, b, c);

        MoveObjectToPageCommand command = command(List.of(b),
                Map.of(b, source), Map.of(b, 1), target, 100, 50);
        // ドラッグ確定時: ライブ移動済みの座標で、ページ所属を付け替える
        b.translate(100, 50);
        command.applyPageChange();

        assertFalse(source.getAnnotations().contains(b), "移動元から除去される");
        assertTrue(target.getAnnotations().contains(b), "移動先へ追加される");
        assertEquals(new Rectangle2D(110, 60, 22, 22), b.getBounds(),
                "移動先ページの座標系へ移動する");

        command.undo();
        assertTrue(source.getAnnotations().contains(b), "Undoで移動元へ戻る");
        assertFalse(target.getAnnotations().contains(b));
        assertEquals(1, source.getAnnotations().indexOf(b), "元の重なり順へ戻す");
        assertEquals(new Rectangle2D(10, 10, 22, 22), b.getBounds(),
                "Undoで元の座標へ戻る");

        command.execute();
        assertFalse(source.getAnnotations().contains(b));
        assertTrue(target.getAnnotations().contains(b));
        assertEquals(new Rectangle2D(110, 60, 22, 22), b.getBounds(),
                "Redoでも移動先ページへ移動する");
    }

    @Test
    void restoresMultipleObjectsInOriginalOrder() {
        PdfPage source = page();
        PdfPage target = page();
        CommentAnnotation a = comment("A");
        CommentAnnotation b = comment("B");
        CommentAnnotation c = comment("C");
        CommentAnnotation d = comment("D");
        source.getAnnotations().addAll(a, b, c, d);

        // 選択順が逆でも、Undo は元の並び順（b, c）へ戻す
        MoveObjectToPageCommand command = command(List.of(c, b),
                Map.of(b, source, c, source),
                Map.of(b, 1, c, 2), target, 10, 20);
        b.translate(10, 20);
        c.translate(10, 20);
        command.applyPageChange();
        assertEquals(List.of(a, d), List.copyOf(source.getAnnotations()));

        command.undo();
        assertEquals(List.of(a, b, c, d), List.copyOf(source.getAnnotations()),
                "複数オブジェクトも元の並び順で戻る");
    }

    @Test
    void leavesObjectAlreadyOnTargetPage() {
        PdfPage source = page();
        PdfPage target = page();
        CommentAnnotation t = comment("T");
        target.getAnnotations().add(t);

        MoveObjectToPageCommand command = command(List.of(t),
                Map.of(t, target), Map.of(t, 0), target, 30, 40);
        t.translate(30, 40);
        command.applyPageChange();

        assertTrue(target.getAnnotations().contains(t), "移動先と同じページなら所属は変わらない");
        command.undo();
        assertTrue(target.getAnnotations().contains(t));
        assertEquals(new Rectangle2D(10, 10, 22, 22), t.getBounds());
        assertEquals(0, target.getAnnotations().indexOf(t));
    }

    private static MoveObjectToPageCommand command(List<PdfAnnotationObject> targets,
            Map<PdfAnnotationObject, PdfPage> sources,
            Map<PdfAnnotationObject, Integer> indexes,
            PdfPage target, double dx, double dy) {
        return new MoveObjectToPageCommand(targets,
                new LinkedHashMap<>(sources), new LinkedHashMap<>(indexes),
                target, dx, dy);
    }

    private static PdfPage page() {
        return new PdfPage(new PDPage(new PDRectangle(600, 800)));
    }

    private static CommentAnnotation comment(String text) {
        return new CommentAnnotation(new Rectangle2D(10, 10, 22, 22), text, "編集者",
                LocalDateTime.now(), CommentStatus.OPEN, Color.rgb(220, 40, 40));
    }
}
