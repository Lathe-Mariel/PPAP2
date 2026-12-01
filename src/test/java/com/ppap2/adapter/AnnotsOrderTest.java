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

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.command.ReorderObjectCommand;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentStatus;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 「前面へ移動」「後面へ移動」の結果が PDF の /Annots 順に保存されることの検証（改修）。
 */
class AnnotsOrderTest {

    @TempDir
    Path tempDir;

    @Test
    void reorderedExistingAnnotationIsSavedInModelOrder() throws IOException {
        Path base = TestPdfGenerator.generateTextPdf(tempDir.resolve("base.pdf"), 1);
        Path first = tempDir.resolve("first.pdf");
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(base)) {
            new PdfAnnotationReader().read(doc);
            PdfPage page = doc.getPage(0);
            page.getAnnotations().add(comment("A"));
            page.getAnnotations().add(comment("B"));
            page.getAnnotations().add(comment("C"));
            save(doc, first);
        }

        Path second = tempDir.resolve("second.pdf");
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(first)) {
            new PdfAnnotationReader().read(doc);
            PdfPage page = doc.getPage(0);
            PdfAnnotationObject a = find(page, "A");
            // 既存 /Annots の順序（A, B, C）から A を最前面へ → モデルは B, C, A
            new ReorderObjectCommand(page, a, true).execute();
            save(doc, second);
        }

        try (PDDocument saved = Loader.loadPDF(second.toFile())) {
            List<String> contents = new ArrayList<>();
            for (PDAnnotation annotation : saved.getPage(0).getAnnotations()) {
                if (annotation.getContents() != null) {
                    contents.add(annotation.getContents());
                }
            }
            assertEquals(List.of("B", "C", "A"), contents,
                    "/Annots がモデル順（末尾が最前面）で保存されること");
        }
    }

    private static void save(PdfDocument doc, Path file) throws IOException {
        doc.getLock().writeLock().lock();
        try {
            new PdfAnnotationWriter(doc.getPdDocument()).apply(doc);
        } finally {
            doc.getLock().writeLock().unlock();
        }
        new PdfBoxDocumentAdapter().save(doc, file);
        PdfAnnotationWriter.markAllClean(doc);
    }

    private static PdfAnnotationObject find(PdfPage page, String text) {
        for (PdfAnnotationObject a : page.getAnnotations()) {
            if (a instanceof CommentAnnotation comment && comment.getText().equals(text)) {
                return a;
            }
        }
        throw new AssertionError("annotation not found: " + text);
    }

    private static CommentAnnotation comment(String text) {
        return new CommentAnnotation(new Rectangle2D(10, 10, 22, 22), text, "編集者",
                LocalDateTime.now(), CommentStatus.OPEN, Color.rgb(220, 40, 40));
    }
}
