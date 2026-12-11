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

package com.ppap2.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.command.MoveObjectToPageCommand;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentStatus;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 別ページへ移動した annotation が保存PDFの移動先ページへ書き込まれることの検証（改修）。
 */
class AnnotationPageMoveRoundTripTest {

    @TempDir
    Path tempDir;

    @Test
    void movedAnnotationIsSavedOnTargetPage() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(
                tempDir.resolve("page-move-source.pdf"), 2);
        Path initial = tempDir.resolve("page-move-initial.pdf");
        Path moved = tempDir.resolve("page-move-moved.pdf");

        // まずページ1へコメントを追加して保存し、読み込み直して元 PDAnnotation を持つ状態にする
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            doc.getPage(0).getAnnotations().add(comment());
            save(doc, initial);
        }

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(initial)) {
            new PdfAnnotationReader().read(doc);
            PdfPage page0 = doc.getPage(0);
            PdfPage page1 = doc.getPage(1);
            CommentAnnotation annotation = page0.getAnnotations().stream()
                    .filter(CommentAnnotation.class::isInstance)
                    .map(CommentAnnotation.class::cast)
                    .findFirst().orElseThrow();

            // ページ1の座標系へライブ移動した状態で、ページ所属を付け替える
            annotation.translate(20, -30);
            Map<PdfAnnotationObject, PdfPage> sources = new LinkedHashMap<>();
            sources.put(annotation, page0);
            Map<PdfAnnotationObject, Integer> indexes = new LinkedHashMap<>();
            indexes.put(annotation, page0.getAnnotations().indexOf(annotation));
            new MoveObjectToPageCommand(List.of(annotation), sources, indexes,
                    page1, 20, -30).applyPageChange();

            save(doc, moved);
        }

        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(moved)) {
            new PdfAnnotationReader().read(reloaded);
            assertTrue(reloaded.getPage(0).getAnnotations().stream()
                    .noneMatch(CommentAnnotation.class::isInstance),
                    "移動元ページから消えている");
            List<CommentAnnotation> onTarget = reloaded.getPage(1).getAnnotations()
                    .stream()
                    .filter(CommentAnnotation.class::isInstance)
                    .map(CommentAnnotation.class::cast)
                    .toList();
            assertEquals(1, onTarget.size(), "移動先ページへ保存されている");
            assertEquals(new Rectangle2D(120, 570, 22, 22), onTarget.get(0).getBounds(),
                    "移動先ページの座標で保存されている");
        }
    }

    private static void save(PdfDocument doc, Path file) throws IOException {
        doc.getLock().lock();
        try {
            new PdfAnnotationWriter(doc.getPdDocument()).apply(doc);
        } finally {
            doc.getLock().unlock();
        }
        new PdfBoxDocumentAdapter().save(doc, file);
        PdfAnnotationWriter.markAllClean(doc);
    }

    private static CommentAnnotation comment() {
        return new CommentAnnotation(new Rectangle2D(100, 600, 22, 22), "移動", "編集者",
                LocalDateTime.now(), CommentStatus.OPEN, Color.rgb(220, 40, 40));
    }
}
