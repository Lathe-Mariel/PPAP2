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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.adapter.TextRectangleExtractor;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentStatus;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * ページ編集コマンド（仕様21: 挿入・削除・回転・複製・並べ替え・結合・分割・他PDF挿入）の
 * execute/undo/redo と、undo 後も annotation が失われないこと（ラッパー同一性）を検証する。
 */
class PageEditCommandTest {

    @TempDir
    Path tempDir;

    private final TextRectangleExtractor extractor = new TextRectangleExtractor();

    private PdfDocument loadPdf(String name, int pageCount) throws IOException {
        return new PdfBoxDocumentAdapter().load(
                TestPdfGenerator.generateTextPdf(tempDir.resolve(name), pageCount));
    }

    /** ページ全文（先頭行は "Page N"。並び順の確認に使う）。 */
    private String text(PdfDocument doc, int index) {
        return extractor.getText(doc.getPage(index));
    }

    private static CommentAnnotation comment(String body) {
        return new CommentAnnotation(new Rectangle2D(72, 700, 22, 22),
                body, "編集者", LocalDateTime.of(2026, 1, 15, 10, 30),
                CommentStatus.OPEN, Color.rgb(220, 40, 40));
    }

    @Test
    void insertBlankPageAndUndoRedo() throws IOException {
        try (PdfDocument doc = loadPdf("blank.pdf", 2)) {
            InsertBlankPageCommand cmd = new InsertBlankPageCommand(doc, 1);
            cmd.execute();
            assertEquals(3, doc.getPageCount());
            assertTrue(text(doc, 0).startsWith("Page 1"));
            assertEquals("", text(doc, 1), "挿入されたのは空白ページ");
            assertTrue(text(doc, 2).startsWith("Page 2"));

            cmd.undo();
            assertEquals(2, doc.getPageCount());
            assertTrue(text(doc, 0).startsWith("Page 1"));
            assertTrue(text(doc, 1).startsWith("Page 2"));

            cmd.execute();
            assertEquals(3, doc.getPageCount());
            assertEquals("", text(doc, 1), "redo でも空白ページが復元される");
        }
    }

    @Test
    void insertBlankPageAtEndMatchesLastPageSize() throws IOException {
        // 最終ページが非A4（レターサイズ）の文書: 末尾挿入でもサイズが合うことを検証する
        Path file = tempDir.resolve("letter.pdf");
        try (PDDocument pd = new PDDocument()) {
            pd.addPage(new PDPage(PDRectangle.LETTER));
            pd.save(file.toFile());
        }
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(file)) {
            InsertBlankPageCommand cmd = new InsertBlankPageCommand(doc, doc.getPageCount());
            cmd.execute();
            PdfPage last = doc.getPage(doc.getPageCount() - 2);
            PdfPage inserted = doc.getPage(doc.getPageCount() - 1);
            assertEquals(PDRectangle.LETTER.getWidth(), inserted.getWidth(), 0.01,
                    "挿入ページの幅は最終ページ（レター）に合わせる");
            assertEquals(PDRectangle.LETTER.getHeight(), inserted.getHeight(), 0.01,
                    "挿入ページの高さは最終ページ（レター）に合わせる");
            assertEquals(last.getWidth(), inserted.getWidth(), 0.01);
            assertEquals(last.getHeight(), inserted.getHeight(), 0.01);
        }
    }

    @Test
    void deletePagesAndUndoRestoresAnnotations() throws IOException {
        try (PdfDocument doc = loadPdf("delete.pdf", 3)) {
            PdfPage first = doc.getPage(0);
            PdfPage last = doc.getPage(2);
            first.getAnnotations().add(comment("先頭"));
            last.getAnnotations().add(comment("末尾"));

            DeletePagesCommand cmd = new DeletePagesCommand(doc, List.of(2, 0));
            cmd.execute();
            assertEquals(1, doc.getPageCount());
            assertTrue(text(doc, 0).startsWith("Page 2"));

            cmd.undo();
            assertEquals(3, doc.getPageCount());
            assertEquals(first, doc.getPage(0), "undo 後もラッパー同一性が保たれる");
            assertEquals(last, doc.getPage(2));
            assertEquals(1, doc.getPage(0).getAnnotations().size(), "先頭ページのコメントも復元");
            assertEquals("先頭", ((CommentAnnotation) doc.getPage(0)
                    .getAnnotations().get(0)).getText());
            assertEquals(1, doc.getPage(2).getAnnotations().size(), "末尾ページのコメントも復元");
            for (int i = 0; i < 3; i++) {
                assertTrue(text(doc, i).startsWith("Page " + (i + 1)));
            }

            cmd.execute();
            assertEquals(1, doc.getPageCount());
        }
    }

    @Test
    void rotatePageAndUndoRedo() throws IOException {
        try (PdfDocument doc = loadPdf("rotate.pdf", 2)) {
            int original = doc.getPage(0).getRotation();
            RotatePagesCommand cmd = new RotatePagesCommand(doc, List.of(0), 90);
            cmd.execute();
            assertEquals(Math.floorMod(original + 90, 360), doc.getPage(0).getRotation());
            assertEquals(original, doc.getPage(1).getRotation(), "対象外ページは変わらない");

            cmd.undo();
            assertEquals(original, doc.getPage(0).getRotation());

            cmd.execute();
            assertEquals(Math.floorMod(original + 90, 360), doc.getPage(0).getRotation());

            new RotatePagesCommand(doc, List.of(0), -90).execute();
            assertEquals(original, doc.getPage(0).getRotation(), "逆回転で元の角度へ戻る");
        }
    }

    @Test
    void duplicatePageInsertsCopyWithoutAnnotations() throws IOException {
        try (PdfDocument doc = loadPdf("dup.pdf", 2)) {
            PdfPage original = doc.getPage(0);
            original.getAnnotations().add(comment("複製元"));

            DuplicatePagesCommand cmd = new DuplicatePagesCommand(doc, List.of(0));
            cmd.execute();
            assertEquals(3, doc.getPageCount());
            assertEquals(original, doc.getPage(0));
            assertTrue(text(doc, 0).startsWith("Page 1"));
            assertTrue(text(doc, 1).startsWith("Page 1"), "対象ページの直後に複製が入る");
            assertTrue(doc.getPage(1).getAnnotations().isEmpty(),
                    "複製ページは annotation を持たない");
            assertEquals(1, doc.getPage(0).getAnnotations().size(), "元ページは annotation を保持");
            assertTrue(text(doc, 2).startsWith("Page 2"));

            cmd.undo();
            assertEquals(2, doc.getPageCount());
            assertEquals(original, doc.getPage(0));
            assertEquals(1, doc.getPage(0).getAnnotations().size());

            cmd.execute();
            assertEquals(3, doc.getPageCount());
            assertTrue(doc.getPage(1).getAnnotations().isEmpty(),
                    "redo でも複製は annotation なし");
        }
    }

    @Test
    void movePageAndUndoRedo() throws IOException {
        try (PdfDocument doc = loadPdf("move.pdf", 3)) {
            PdfPage first = doc.getPage(0);
            first.getAnnotations().add(comment("移動する"));

            MovePageCommand cmd = new MovePageCommand(doc, 0, 2);
            cmd.execute();
            assertEquals(3, doc.getPageCount());
            assertTrue(text(doc, 0).startsWith("Page 2"));
            assertTrue(text(doc, 1).startsWith("Page 3"));
            assertTrue(text(doc, 2).startsWith("Page 1"), "先頭ページが末尾へ移動");
            assertEquals(first, doc.getPage(2), "移動後もラッパー同一性");
            assertEquals(1, doc.getPage(2).getAnnotations().size(),
                    "annotation は移動後も保持される");

            cmd.undo();
            assertEquals(first, doc.getPage(0));
            assertTrue(text(doc, 0).startsWith("Page 1"));
            assertEquals(1, doc.getPage(0).getAnnotations().size());

            cmd.execute();
            assertEquals(first, doc.getPage(2));
        }
    }

    @Test
    void insertPdfAtPositionAndUndoRedo() throws IOException {
        Path mainPdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("main.pdf"), 2);
        Path otherPdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("other.pdf"), 2);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(mainPdf)) {
            PdfPage mainFirst = doc.getPage(0);
            PdfPage mainLast = doc.getPage(1);

            InsertPdfCommand cmd = new InsertPdfCommand(doc, otherPdf, 1, "他PDF挿入");
            cmd.execute();
            assertEquals(4, doc.getPageCount());
            assertEquals(0, doc.indexOfPage(mainFirst));
            assertEquals(3, doc.indexOfPage(mainLast),
                    "既存の末尾ページは挿入ブロックの後へ押し出される");
            assertFalse(text(doc, 1).isEmpty());
            assertFalse(text(doc, 2).isEmpty());

            cmd.undo();
            assertEquals(2, doc.getPageCount());
            assertEquals(0, doc.indexOfPage(mainFirst));
            assertEquals(1, doc.indexOfPage(mainLast));
            assertTrue(text(doc, 0).startsWith("Page 1"));
            assertTrue(text(doc, 1).startsWith("Page 2"));

            cmd.execute();
            assertEquals(4, doc.getPageCount());
            assertEquals(3, doc.indexOfPage(mainLast), "redo でも同じ位置へ挿入される");
        }
    }

    @Test
    void mergePdfAppendsAtEnd() throws IOException {
        Path mainPdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("merge-main.pdf"), 2);
        Path otherPdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("merge-other.pdf"), 2);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(mainPdf)) {
            PdfPage mainFirst = doc.getPage(0);
            PdfPage mainLast = doc.getPage(1);

            InsertPdfCommand cmd = new InsertPdfCommand(doc, otherPdf, 2, "PDF結合");
            cmd.execute();
            assertEquals(4, doc.getPageCount());
            assertEquals(0, doc.indexOfPage(mainFirst), "結合でも既存ページは先頭に留まる");
            assertEquals(1, doc.indexOfPage(mainLast));

            cmd.undo();
            assertEquals(2, doc.getPageCount());
            assertEquals(0, doc.indexOfPage(mainFirst));
            assertEquals(1, doc.indexOfPage(mainLast));

            cmd.execute();
            assertEquals(4, doc.getPageCount());
        }
    }

    @Test
    void splitPdfWritesFileAndUndoRedo() throws IOException {
        Path sourcePdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("split-src.pdf"), 4);
        Path target = tempDir.resolve("split-out.pdf");
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(sourcePdf)) {
            PdfPage page2 = doc.getPage(1);
            PdfPage page3 = doc.getPage(2);

            SplitPdfCommand cmd = new SplitPdfCommand(doc, 1, 2, target);
            cmd.execute();
            assertEquals(2, doc.getPageCount(), "範囲外のページだけが残る");
            assertTrue(text(doc, 0).startsWith("Page 1"));
            assertTrue(text(doc, 1).startsWith("Page 4"));
            assertTrue(Files.exists(target), "分割ファイルが書き出される");

            try (PdfDocument split = new PdfBoxDocumentAdapter().load(target)) {
                assertEquals(2, split.getPageCount());
                assertTrue(text(split, 0).startsWith("Page 2"));
                assertTrue(text(split, 1).startsWith("Page 3"));
            }

            cmd.undo();
            assertEquals(4, doc.getPageCount());
            assertEquals(page2, doc.getPage(1), "undo でもラッパー同一性");
            assertEquals(page3, doc.getPage(2));
            for (int i = 0; i < 4; i++) {
                assertTrue(text(doc, i).startsWith("Page " + (i + 1)));
            }

            cmd.execute();
            assertEquals(2, doc.getPageCount());
            assertTrue(text(doc, 1).startsWith("Page 4"));
        }
    }

    @Test
    void undoManagerTreatsEachPageEditAsOneUndo() throws IOException {
        try (PdfDocument doc = loadPdf("undomgr.pdf", 2)) {
            UndoManager manager = new UndoManager();
            manager.execute(new DuplicatePagesCommand(doc, List.of(0)));
            manager.execute(new MovePageCommand(doc, 0, 2));
            assertEquals(3, doc.getPageCount());

            manager.undo();     // move を取り消し
            assertEquals(3, doc.getPageCount());
            assertTrue(text(doc, 0).startsWith("Page 1"));
            assertTrue(text(doc, 1).startsWith("Page 1"), "複製は undo されない");
            assertTrue(text(doc, 2).startsWith("Page 2"));

            manager.undo();     // duplicate を取り消し
            assertEquals(2, doc.getPageCount());

            manager.redo();     // duplicate をやり直し
            assertEquals(3, doc.getPageCount());
            manager.redo();     // move をやり直し
            assertEquals(3, doc.getPageCount());
            assertTrue(text(doc, 2).startsWith("Page 1"), "redo で移動まで再現される");
        }
    }
}
