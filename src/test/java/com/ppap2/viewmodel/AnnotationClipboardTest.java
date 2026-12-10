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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.service.PageCoordinateMapper;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * annotation のコピー／切り取り／貼り付け（改修）を検証する。
 */
class AnnotationClipboardTest {

    private static final Color RED = Color.rgb(220, 40, 40);
    private static final double EPS = 1e-6;

    @TempDir
    Path tempDir;

    private MainViewModel open(Path source) throws IOException {
        MainViewModel vm = new MainViewModel();
        vm.getViewer().setDocument(new PdfBoxDocumentAdapter().load(source));
        return vm;
    }

    @Test
    void copyThenPasteAddsOffsetCopyAndSelectsIt() throws IOException {
        MainViewModel vm = open(TestPdfGenerator.generateTextPdf(
                tempDir.resolve("copy.pdf"), 1));
        try {
            PdfPage page = vm.getViewer().getDocument().getPage(0);
            SquareAnnotation source = new SquareAnnotation(
                    new Rectangle2D(100, 500, 60, 40), RED, 2f);
            page.getAnnotations().add(source);
            vm.getAnnotations().select(source, page);
            assertFalse(vm.getAnnotations().clipboardHasContentProperty().get(),
                    "最初はクリップボードは空");

            vm.copyAnnotations();
            assertTrue(vm.getAnnotations().clipboardHasContentProperty().get(),
                    "コピーで貼り付け可能になる");

            vm.pasteAnnotations();

            assertEquals(2, page.getAnnotations().size(), "複製が1件追加される");
            PdfAnnotationObject pasted = page.getAnnotations().get(1);
            assertNotSame(source, pasted, "貼り付けは元オブジェクトの複製");
            // 同一ページへの貼り付けは表示空間で右下へ12ptずらす
            assertEquals(source.getBounds().getMinX() + 12,
                    pasted.getBounds().getMinX(), EPS);
            assertEquals(source.getBounds().getMinY() - 12,
                    pasted.getBounds().getMinY(), EPS);
            assertEquals(List.of(pasted), vm.getAnnotations().getSelection(),
                    "貼り付けたオブジェクトが選択される");

            vm.getUndoRedo().undo();
            assertEquals(1, page.getAnnotations().size(), "貼り付けは1 Undo");
            assertSame(source, page.getAnnotations().get(0));
            vm.getUndoRedo().redo();
            assertEquals(2, page.getAnnotations().size());
        } finally {
            vm.close();
        }
    }

    @Test
    void cutRemovesAnnotationAndPasteAddsCopy() throws IOException {
        MainViewModel vm = open(TestPdfGenerator.generateTextPdf(
                tempDir.resolve("cut.pdf"), 1));
        try {
            PdfPage page = vm.getViewer().getDocument().getPage(0);
            SquareAnnotation source = new SquareAnnotation(
                    new Rectangle2D(100, 500, 60, 40), RED, 2f);
            page.getAnnotations().add(source);
            vm.getAnnotations().select(source, page);

            vm.cutAnnotations();

            assertTrue(page.getAnnotations().isEmpty(), "切り取りで元オブジェクトが消える");
            assertTrue(vm.getAnnotations().getSelection().isEmpty());
            assertTrue(vm.getAnnotations().clipboardHasContentProperty().get());

            vm.pasteAnnotations();
            assertEquals(1, page.getAnnotations().size());
            PdfAnnotationObject pasted = page.getAnnotations().get(0);
            assertNotSame(source, pasted);
            assertEquals(source.getBounds().getMinX() + 12,
                    pasted.getBounds().getMinX(), EPS);
            assertEquals(source.getBounds().getMinY() - 12,
                    pasted.getBounds().getMinY(), EPS);

            vm.getUndoRedo().undo();
            assertTrue(page.getAnnotations().isEmpty(), "貼り付けの Undo");
            vm.getUndoRedo().undo();
            assertEquals(1, page.getAnnotations().size());
            assertSame(source, page.getAnnotations().get(0),
                    "切り取りの Undo で元オブジェクトが復元される");
        } finally {
            vm.close();
        }
    }

    @Test
    void pasteToAnotherPageKeepsDisplayPosition() throws IOException {
        MainViewModel vm = open(TestPdfGenerator.generateTextPdf(
                tempDir.resolve("another-page.pdf"), 2));
        try {
            PdfDocument doc = vm.getViewer().getDocument();
            PdfPage first = doc.getPage(0);
            PdfPage second = doc.getPage(1);
            Rectangle2D display = new Rectangle2D(100, 200, 50, 40);
            SquareAnnotation source = new SquareAnnotation(
                    PageCoordinateMapper.rectToUser(display, first), RED, 2f);
            first.getAnnotations().add(source);
            vm.getAnnotations().select(source, first);

            vm.copyAnnotations();
            vm.getViewer().goToPage(2);
            vm.pasteAnnotations();

            assertEquals(1, second.getAnnotations().size(),
                    "貼り付け先は現在ページ");
            Rectangle2D pastedDisplay = PageCoordinateMapper.rectToDisplay(
                    second.getAnnotations().get(0).getBounds(), second);
            assertEquals(display.getMinX(), pastedDisplay.getMinX(), EPS);
            assertEquals(display.getMinY(), pastedDisplay.getMinY(), EPS);
            assertEquals(display.getWidth(), pastedDisplay.getWidth(), EPS);
            assertEquals(display.getHeight(), pastedDisplay.getHeight(), EPS);
        } finally {
            vm.close();
        }
    }

    @Test
    void pastedGroupGetsNewGroupId() throws IOException {
        MainViewModel vm = open(TestPdfGenerator.generateTextPdf(
                tempDir.resolve("group.pdf"), 1));
        try {
            PdfPage page = vm.getViewer().getDocument().getPage(0);
            UUID originalGroup = UUID.randomUUID();
            SquareAnnotation a = new SquareAnnotation(
                    new Rectangle2D(100, 500, 40, 40), RED, 2f);
            SquareAnnotation b = new SquareAnnotation(
                    new Rectangle2D(200, 500, 40, 40), RED, 2f);
            a.setGroupId(originalGroup);
            b.setGroupId(originalGroup);
            page.getAnnotations().addAll(List.of(a, b));
            vm.getAnnotations().selectMultiple(List.of(a, b), page);

            vm.copyAnnotations();
            vm.pasteAnnotations();

            assertEquals(4, page.getAnnotations().size());
            PdfAnnotationObject pastedA = page.getAnnotations().get(2);
            PdfAnnotationObject pastedB = page.getAnnotations().get(3);
            UUID newGroup = pastedA.getGroupId()
                    .orElseThrow(() -> new AssertionError("貼り付け先もグループになる"));
            assertEquals(newGroup, pastedB.getGroupId().orElseThrow(),
                    "貼り付けたグループは同じグループIDを共有する");
            assertNotEquals(originalGroup, newGroup,
                    "元グループとは別のグループとして複製される");
            assertEquals(originalGroup, a.getGroupId().orElseThrow(),
                    "元グループは変更されない");
        } finally {
            vm.close();
        }
    }
}
