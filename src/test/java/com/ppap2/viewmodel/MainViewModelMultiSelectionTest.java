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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.service.PageCoordinateMapper;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 赤入れ一覧の複数選択と PDF 側の複数選択の同期（改修）を検証する。
 */
class MainViewModelMultiSelectionTest {

    private static final Color RED = Color.rgb(220, 40, 40);

    @TempDir
    Path tempDir;

    @Test
    void jumpToMultipleEntriesSelectsAllAnnotationsAndJumpsToAnchor() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("multi.pdf"), 2);
        PdfDocument doc = new PdfBoxDocumentAdapter().load(source);
        SquareAnnotation first = new SquareAnnotation(
                new Rectangle2D(100, 100, 50, 50), RED, 2f);
        SquareAnnotation second = new SquareAnnotation(
                new Rectangle2D(100, 200, 50, 50), RED, 2f);
        doc.getPage(0).getAnnotations().add(first);
        doc.getPage(1).getAnnotations().add(second);

        MainViewModel vm = new MainViewModel();
        try {
            vm.getViewer().setDocument(doc);
            vm.refreshRedlines();
            List<MainViewModel.AnnotationEntry> entries = vm.getRedlines();
            assertEquals(2, entries.size());

            // 2行を選択（フォーカスは2ページ目の行）
            vm.jumpToEntries(entries, entries.get(1));

            assertEquals(2, vm.getAnnotations().getSelection().size(),
                    "一覧の複数選択が PDF 側の複数選択になる");
            assertTrue(vm.getAnnotations().getSelection().containsAll(List.of(first, second)));
            assertSame(doc.getPage(1),
                    vm.getAnnotations().selectionPageProperty().get(),
                    "フォーカス行のページが選択ページになる");
            assertEquals(2, vm.getViewer().getState().getPage(),
                    "フォーカス行のページへ移動する");
        } finally {
            vm.close();
        }
    }

    @Test
    void jumpToEntryRequestsRevealOfAnnotationBounds() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("reveal.pdf"), 1);
        PdfDocument doc = new PdfBoxDocumentAdapter().load(source);
        SquareAnnotation annotation = new SquareAnnotation(
                new Rectangle2D(100, 300, 50, 50), RED, 2f);
        doc.getPage(0).getAnnotations().add(annotation);

        MainViewModel vm = new MainViewModel();
        try {
            vm.getViewer().setDocument(doc);
            vm.refreshRedlines();
            MainViewModel.AnnotationEntry entry = vm.getRedlines().get(0);

            vm.jumpToEntries(List.of(entry), entry);

            PdfViewerViewModel.RevealRequest request =
                    vm.getViewer().revealRequestProperty().get();
            assertNotNull(request, "一覧ジャンプで表示要求が出る");
            assertEquals(0, request.pageIndex());
            Rectangle2D expected = PageCoordinateMapper.rectToDisplay(
                    annotation.getBounds(), doc.getPage(0));
            assertEquals(expected.getMinX(), request.displayBounds().getMinX(), 1e-9);
            assertEquals(expected.getMinY(), request.displayBounds().getMinY(), 1e-9);
            assertEquals(expected.getWidth(), request.displayBounds().getWidth(), 1e-9);
            assertEquals(expected.getHeight(), request.displayBounds().getHeight(), 1e-9);
        } finally {
            vm.close();
        }
    }
}
