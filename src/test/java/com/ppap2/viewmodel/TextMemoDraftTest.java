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
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.command.UndoManager;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * テキストツールの新規作成ドラフト（改修）を検証する。
 *
 * <p>新規メモは編集確定まで Undo 履歴へ登録しない。未入力のまま ESC で
 * 取り消した場合は、空のテキストボックスも「追加」の Undo 履歴も残さない。</p>
 */
class TextMemoDraftTest {

    private static final Color RED = Color.rgb(220, 40, 40);

    @TempDir
    Path tempDir;

    @Test
    void cancellingEmptyDraftLeavesNoAnnotationOrUndo() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("draft.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            PdfPage page = doc.getPage(0);
            UndoManager undoManager = new UndoManager();
            AtomicBoolean modified = new AtomicBoolean();
            AnnotationViewModel vm = new AnnotationViewModel(undoManager,
                    annotation -> page, () -> modified.set(true));

            TextMemoAnnotation memo = new TextMemoAnnotation(
                    new Rectangle2D(80, 640, 160, 30), "", RED,
                    TextMemoAnnotation.FONT_GOTHIC, 12f);
            vm.beginTextMemo(page, memo);

            assertTrue(page.getAnnotations().contains(memo), "仮配置される");
            assertTrue(vm.getSelection().contains(memo), "作成直後は選択される");
            assertFalse(undoManager.canUndoProperty().get(),
                    "仮配置は Undo 履歴に残らない");
            assertFalse(modified.get(), "仮配置では未保存マークを立てない");

            vm.cancelNewTextMemo(page, memo);

            assertFalse(page.getAnnotations().contains(memo),
                    "未入力で取り消すとオブジェクトごと削除される");
            assertFalse(vm.getSelection().contains(memo));
            assertFalse(undoManager.canUndoProperty().get(),
                    "取り消し後も Undo 履歴は空のまま");
            assertFalse(modified.get(), "取り消しでは未保存にならない");
        }
    }

    @Test
    void committedDraftIsOneUndoAdd() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("commit.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            PdfPage page = doc.getPage(0);
            UndoManager undoManager = new UndoManager();
            AtomicBoolean modified = new AtomicBoolean();
            AnnotationViewModel vm = new AnnotationViewModel(undoManager,
                    annotation -> page, () -> modified.set(true));

            TextMemoAnnotation memo = new TextMemoAnnotation(
                    new Rectangle2D(80, 640, 160, 30), "", RED,
                    TextMemoAnnotation.FONT_GOTHIC, 12f);
            vm.beginTextMemo(page, memo);
            memo.setText("本文");
            vm.commitNewTextMemo(page, memo);

            assertTrue(undoManager.canUndoProperty().get(), "確定で1 Undo登録される");
            assertEquals("テキストメモ追加", undoManager.undoDescriptionProperty().get());
            assertTrue(modified.get(), "確定で未保存マークが立つ");

            undoManager.undo();
            assertFalse(page.getAnnotations().contains(memo), "Undoで追加が取り消される");
            undoManager.redo();
            assertTrue(page.getAnnotations().contains(memo), "Redoで復帰する");
            assertEquals("本文", memo.getText());
        }
    }

    @Test
    void textAndAutoFittedBoundsAreOneUndo() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("autofit.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            PdfPage page = doc.getPage(0);
            UndoManager undoManager = new UndoManager();
            AnnotationViewModel vm = new AnnotationViewModel(undoManager,
                    annotation -> page, () -> { });

            TextMemoAnnotation memo = new TextMemoAnnotation(
                    new Rectangle2D(100, 500, 160, 30), "旧本文", RED,
                    TextMemoAnnotation.FONT_GOTHIC, 12f);
            vm.addTextMemo(page, memo);
            Rectangle2D oldBounds = memo.getBounds();

            // 本文編集と自動調整後の枠を同時に更新する
            Rectangle2D fitted = new Rectangle2D(100, 490, 160, 40);
            vm.changeMemoText(memo, "新しい本文", fitted);
            assertEquals("新しい本文", memo.getText());
            assertEquals(fitted, memo.getBounds());

            // 1 Undo で本文と枠が元に戻る
            undoManager.undo();
            assertEquals("旧本文", memo.getText(), "本文が元に戻る");
            assertEquals(oldBounds, memo.getBounds(), "枠も元に戻る");

            undoManager.redo();
            assertEquals("新しい本文", memo.getText());
            assertEquals(fitted, memo.getBounds());
        }
    }
}
