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

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentStatus;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 重なり順の変更（前面へ移動／後面へ移動・改修）の検証。
 */
class ReorderObjectCommandTest {

    @TempDir
    Path tempDir;

    @Test
    void bringToFrontMovesToEndAndUndoRestoresOrder() throws IOException {
        try (PdfDocument doc = load()) {
            PdfPage page = doc.getPage(0);
            CommentAnnotation a = comment("A");
            CommentAnnotation b = comment("B");
            CommentAnnotation c = comment("C");
            page.getAnnotations().addAll(a, b, c);

            ReorderObjectCommand command = new ReorderObjectCommand(page, b, true);
            command.execute();
            assertEquals(List.of(a, c, b), List.copyOf(page.getAnnotations()),
                    "前面へ移動でリスト末尾（最前面）へ");

            command.undo();
            assertEquals(List.of(a, b, c), List.copyOf(page.getAnnotations()),
                    "Undoで元の順序へ");
        }
    }

    @Test
    void sendToBackMovesToStartAndUndoRestoresOrder() throws IOException {
        try (PdfDocument doc = load()) {
            PdfPage page = doc.getPage(0);
            CommentAnnotation a = comment("A");
            CommentAnnotation b = comment("B");
            CommentAnnotation c = comment("C");
            page.getAnnotations().addAll(a, b, c);

            ReorderObjectCommand command = new ReorderObjectCommand(page, b, false);
            command.execute();
            assertEquals(List.of(b, a, c), List.copyOf(page.getAnnotations()),
                    "後面へ移動でリスト先頭（最背面）へ");

            command.undo();
            assertEquals(List.of(a, b, c), List.copyOf(page.getAnnotations()));
        }
    }

    private PdfDocument load() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("order.pdf"), 1);
        return new PdfBoxDocumentAdapter().load(pdf);
    }

    private static CommentAnnotation comment(String text) {
        return new CommentAnnotation(new Rectangle2D(10, 10, 22, 22), text, "編集者",
                LocalDateTime.now(), CommentStatus.OPEN, Color.rgb(220, 40, 40));
    }
}
