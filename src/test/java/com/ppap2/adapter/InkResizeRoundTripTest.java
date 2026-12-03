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
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.PdfDocument;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** 手書き（Ink）の拡大縮小が保存・再読込で保持されること（改修）を検証する。 */
class InkResizeRoundTripTest {

    @TempDir
    Path tempDir;

    @Test
    void scaledInkIsSavedAndReloaded() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("ink-src.pdf"), 1);
        Path first = tempDir.resolve("ink-1.pdf");
        Path second = tempDir.resolve("ink-2.pdf");

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            new PdfAnnotationReader().read(doc);
            doc.getPage(0).getAnnotations().add(ink());
            save(doc, first);
        }

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(first)) {
            new PdfAnnotationReader().read(doc);
            InkAnnotation ink = findInk(doc);
            assertNotNull(ink);
            ink.scaleTo(new Rectangle2D(0, 0, 50, 70));
            save(doc, second);
        }

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(second)) {
            new PdfAnnotationReader().read(doc);
            InkAnnotation ink = findInk(doc);
            assertNotNull(ink);
            assertEquals(50, ink.getBounds().getWidth(), 0.01, "拡大後の外接矩形");
            assertEquals(70, ink.getBounds().getHeight(), 0.01);
            List<InkPoint> points = ink.getStrokes().get(0).getPoints();
            assertEquals(2, points.get(0).getX(), 0.01);
            assertEquals(2, points.get(0).getY(), 0.01);
            assertEquals(48, points.get(1).getX(), 0.01);
            assertEquals(68, points.get(1).getY(), 0.01);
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

    private static InkAnnotation findInk(PdfDocument doc) {
        for (var annotation : doc.getPage(0).getAnnotations()) {
            if (annotation instanceof InkAnnotation ink) {
                return ink;
            }
        }
        return null;
    }

    private static InkAnnotation ink() {
        InkStroke stroke = new InkStroke();
        stroke.addPoint(new InkPoint(10, 20, 0.5));
        stroke.addPoint(new InkPoint(30, 50, 0.5));
        return new InkAnnotation(null, Color.rgb(40, 40, 40), 2f, 1.0,
                List.of(stroke));
    }
}
