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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.ai.AiReviewItem;
import com.ppap2.ai.AiReviewMark;
import com.ppap2.ai.AiReviewResult;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.service.PageCoordinateMapper;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 参照オーバレイ・AI校正レイヤの取り込みと「反映」（改修）を検証する。
 */
class ReferenceOverlayTest {

    private static final Color RED = Color.rgb(220, 40, 40);

    @TempDir
    Path tempDir;

    @Test
    void importsReferenceAnnotationIntoCurrentPageCoordinates() throws IOException {
        Path referenceFile = TestPdfGenerator.generateTextPdf(
                tempDir.resolve("reference.pdf"), 1);
        Path currentFile = TestPdfGenerator.generateTextPdf(
                tempDir.resolve("current.pdf"), 1);
        PdfBoxDocumentAdapter adapter = new PdfBoxDocumentAdapter();
        PdfDocument reference = adapter.load(referenceFile);
        PdfDocument current = adapter.load(currentFile);
        try {
            // 参照PDFのページだけ90度回転させ、現在のページとの座標変換を確認する
            reference.getPage(0).getPdPage().setRotation(90);
            SquareAnnotation source = new SquareAnnotation(
                    new Rectangle2D(100, 200, 50, 60), RED, 2f);

            PdfAnnotationObject copy = MainViewModel.importReferenceAnnotation(
                    source, reference.getPage(0), current.getPage(0));

            assertNotNull(copy);
            Rectangle2D display = PageCoordinateMapper.rectToDisplay(
                    source.getBounds(), reference.getPage(0));
            Rectangle2D expected = PageCoordinateMapper.rectToUser(
                    display, current.getPage(0));
            assertEquals(expected.getMinX(), copy.getBounds().getMinX(), 1e-9);
            assertEquals(expected.getMinY(), copy.getBounds().getMinY(), 1e-9);
            assertEquals(expected.getWidth(), copy.getBounds().getWidth(), 1e-9);
            assertEquals(expected.getHeight(), copy.getBounds().getHeight(), 1e-9);
        } finally {
            reference.close();
            current.close();
        }
    }

    @Test
    void applyingReferenceEntryAddsAnnotationAndWorkItem() throws IOException {
        Path file = TestPdfGenerator.generateTextPdf(tempDir.resolve("apply.pdf"), 1);
        PdfDocument doc = new PdfBoxDocumentAdapter().load(file);
        MainViewModel vm = new MainViewModel();
        try {
            vm.getViewer().setDocument(doc);
            SquareAnnotation imported = new SquareAnnotation(
                    new Rectangle2D(100, 100, 50, 50), RED, 2f);
            MainViewModel.AnnotationEntry entry =
                    new MainViewModel.AnnotationEntry(0, imported, "四角", "");

            assertTrue(vm.applyReferenceEntry(entry),
                    "参照オブジェクトを現在のPDFへ反映できる");
            assertEquals(1, doc.getPage(0).getAnnotations().size());
            assertTrue(vm.isReferenceApplied(imported));
            assertTrue(vm.isModified(), "反映は未保存変更として扱う");
            assertFalse(vm.getWorkItems().isEmpty(),
                    "反映したオブジェクトは作業一覧へ追加される");
            assertFalse(vm.applyReferenceEntry(entry),
                    "同じ参照オブジェクトを二重に反映しない");
            assertEquals(1, doc.getPage(0).getAnnotations().size());
        } finally {
            vm.close();
        }
    }

    @Test
    void aiReviewResultCreatesAiTabEntriesAndCanBeApplied() throws IOException {
        Path file = TestPdfGenerator.generateTextPdf(tempDir.resolve("ai.pdf"), 1);
        PdfDocument doc = new PdfBoxDocumentAdapter().load(file);
        MainViewModel vm = new MainViewModel();
        try {
            vm.getViewer().setDocument(doc);
            vm.getViewer().setAiReviewResult(new AiReviewResult(List.of(
                    new AiReviewItem(0, new Rectangle2D(100, 100, 80, 20),
                            "誤字を訂正", AiReviewMark.REPLACE))));

            assertEquals(1, vm.getAiItems().size(),
                    "AI校正結果が「AI校正」タブの項目になる");
            MainViewModel.AnnotationEntry entry = vm.getAiItems().get(0);
            assertEquals("AI校正（訂正）", entry.typeLabel());
            assertEquals("誤字を訂正", entry.summary());
            assertNotNull(vm.getAiReviewItem(entry.annotation()));

            assertTrue(vm.applyAiEntry(entry));
            assertEquals(1, doc.getPage(0).getAnnotations().size());
            assertTrue(vm.isAiApplied(entry.annotation()));
            assertFalse(vm.getWorkItems().isEmpty(),
                    "AI校正の反映も作業一覧へ追加される");
            assertFalse(vm.applyAiEntry(entry));
        } finally {
            vm.close();
        }
    }

    @Test
    void referenceOverlayVisibilityCanBeToggled() {
        PdfViewerViewModel viewer = new PdfViewerViewModel();
        assertTrue(viewer.isReferenceOverlayVisible(), "既定では表示する");
        viewer.setReferenceOverlayVisible(false);
        assertFalse(viewer.isReferenceOverlayVisible());
        viewer.setReferenceOverlayVisible(true);
        assertTrue(viewer.isReferenceOverlayVisible());
    }

    @Test
    void deletingOverlayEntryDoesNotTouchDocument() throws IOException {
        Path file = TestPdfGenerator.generateTextPdf(tempDir.resolve("delete.pdf"), 1);
        PdfDocument doc = new PdfBoxDocumentAdapter().load(file);
        MainViewModel vm = new MainViewModel();
        try {
            vm.getViewer().setDocument(doc);
            SquareAnnotation imported = new SquareAnnotation(
                    new Rectangle2D(100, 100, 50, 50), RED, 2f);
            MainViewModel.AnnotationEntry entry =
                    new MainViewModel.AnnotationEntry(0, imported, "四角", "");
            vm.getReferenceItems().add(entry);
            vm.getReferenceSelection().setAll(imported);

            vm.deleteReferenceSelection();

            assertTrue(vm.getReferenceItems().isEmpty());
            assertTrue(vm.getReferenceSelection().isEmpty());
            assertTrue(doc.getPage(0).getAnnotations().isEmpty(),
                    "参照オーバレイの削除はPDFを変更しない");
            assertFalse(vm.isModified(), "参照オーバレイの削除は未保存変更にしない");
        } finally {
            vm.close();
        }
    }
}
