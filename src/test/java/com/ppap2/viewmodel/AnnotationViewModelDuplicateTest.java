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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.command.UndoManager;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * コンテキストメニュー「複製」（改修）: 元より少し右下へ配置・1回 = 1 Undo・
 * 属性の引き継ぎ・複製同士の独立性を検証する。
 */
class AnnotationViewModelDuplicateTest {

    @TempDir
    Path tempDir;

    @Test
    void duplicatePlacesCopySlightlyDownRightAndUndoes() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("dup.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            PdfPage page = doc.getPage(0);
            UndoManager undoManager = new UndoManager();
            AnnotationViewModel vm = new AnnotationViewModel(undoManager,
                    ann -> page, () -> { });
            SquareAnnotation original = new SquareAnnotation(
                    new Rectangle2D(100, 600, 80, 50), Color.rgb(30, 90, 220), 3f);
            vm.addShape(page, original);
            assertEquals(1, page.getAnnotations().size());

            vm.duplicate(original);

            assertEquals(2, page.getAnnotations().size(), "複製がページへ追加される");
            PdfAnnotationObject copy = page.getAnnotations().get(1);
            assertNotSame(original, copy);
            // 表示空間で右下 = ユーザー空間で X+12・Y-12
            assertEquals(100 + 12, copy.getBounds().getMinX(), 0.01,
                    "複製は元より少し右へ配置される");
            assertEquals(600 - 12, copy.getBounds().getMinY(), 0.01,
                    "複製は元より少し下へ配置される");
            assertEquals(80, copy.getBounds().getWidth(), 0.01, "幅は元と同一");
            assertEquals(50, copy.getBounds().getHeight(), 0.01, "高さは元と同一");
            assertTrue(vm.getSelection().contains(copy), "複製が選択される");
            assertTrue(copy.isDirty(), "複製は新規（要保存）");
            assertTrue(copy.getOriginal().isEmpty(), "複製は元PDAnnotationを持たない");
            assertTrue(copy.getGroupId().isEmpty(), "複製はグループに参加しない");

            // 1回の複製 = 1 Undo
            undoManager.undo();
            assertEquals(1, page.getAnnotations().size(), "undoで複製が除去される");
            assertTrue(page.getAnnotations().contains(original), "元は残る");
            undoManager.redo();
            assertEquals(2, page.getAnnotations().size(), "redoで複製が復帰する");
        }
    }

    @Test
    void duplicateCopiesAllAttributesOfMemo() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("memo.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            PdfPage page = doc.getPage(0);
            AnnotationViewModel vm = new AnnotationViewModel(new UndoManager(),
                    ann -> page, () -> { });
            TextMemoAnnotation original = new TextMemoAnnotation(
                    new Rectangle2D(80, 640, 160, 30), "本文", Color.rgb(30, 90, 220),
                    TextMemoAnnotation.FONT_MINCHO, 14);
            original.setBorderColor(Color.rgb(0, 128, 255));
            original.setBorderStyle(TextMemoAnnotation.BorderStyle.DASH_DOT_DOT);
            original.setFillColor(Color.rgb(255, 255, 0));
            original.setOpacity(0.5);
            original.setRotation(90);
            vm.addTextMemo(page, original);

            vm.duplicate(original);

            TextMemoAnnotation copy = (TextMemoAnnotation) page.getAnnotations().get(1);
            assertEquals("本文", copy.getText());
            assertEquals(TextMemoAnnotation.FONT_MINCHO, copy.getFontFamily());
            assertEquals(14, copy.getFontSize(), 0.01);
            assertEquals(90, copy.getRotation());
            assertEquals(0.5, copy.getOpacity(), 0.01);
            assertEquals(Color.rgb(0, 128, 255).toString(), copy.getBorderColor().toString());
            assertEquals(TextMemoAnnotation.BorderStyle.DASH_DOT_DOT, copy.getBorderStyle());
            assertEquals(Color.rgb(255, 255, 0).toString(), copy.getFillColor().toString());
            assertTrue(copy.isDirty(), "複製は新規 annotation として保存される");
            assertTrue(copy.getOriginal().isEmpty(), "複製は元PDAnnotationを持たない");
        }
    }

    @Test
    void duplicateInkIsIndependentOfOriginal() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("ink.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            PdfPage page = doc.getPage(0);
            AnnotationViewModel vm = new AnnotationViewModel(new UndoManager(),
                    ann -> page, () -> { });
            InkAnnotation original = new InkAnnotation(Color.rgb(220, 40, 40), 2f, 0.8);
            InkStroke stroke = new InkStroke();
            stroke.addPoint(new InkPoint(100, 500, 1));
            stroke.addPoint(new InkPoint(150, 480, 1));
            original.addStroke(stroke);
            vm.addInk(page, original);

            vm.duplicate(original);

            InkAnnotation copy = (InkAnnotation) page.getAnnotations().get(1);
            assertNotSame(original.getStrokes().get(0), copy.getStrokes().get(0),
                    "ストロークは複製される（共有しない）");
            assertEquals(2, copy.getStrokes().get(0).getPoints().size());
            assertEquals(2f, copy.getStrokeWidth(), 0.01);
            assertEquals(0.8, copy.getOpacity(), 0.01);
            // 元を動かしても複製は動かない
            vm.move(List.of(original), 10, 10);
            assertEquals(100 + 12, copy.getStrokes().get(0).getPoints().get(0).getX(),
                    0.01, "元の移動は複製に影響しない");
        }
    }
}
