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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationInk;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationSquare;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.model.InkAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.testutil.TestPdfGenerator;

/**
 * 他ツールが書いた annotation 不透明度（/CA）の再現を検証する。
 *
 * <p>他ツール（Acrobat・Foxit等）は annotation 辞書のPDF標準キー /CA に
 * 不透明度を設定する。PPAP2 は対応7種を自前描画するため、読み込みで /CA を
 * モデル化しないと不透明度1で表示されてしまう。</p>
 */
class PdfAnnotationReaderOpacityTest {

    @TempDir
    Path tempDir;

    @Test
    void otherToolSquareOpacityIsReadFromCA() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("source.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PDAnnotationSquare square = new PDAnnotationSquare();
            square.setRectangle(new PDRectangle(100, 600, 80, 50));
            square.getCOSObject().setFloat(COSName.CA, 0.501961f);
            annotsOf(doc).add(square.getCOSObject());

            new PdfAnnotationReader().read(doc);

            SquareAnnotation model = find(doc.getPage(0), SquareAnnotation.class);
            assertEquals(0.501961, model.getOpacity(), 0.0001,
                    "他ツールの /CA が図形の不透明度として読み込まれる");
            assertFalse(model.isDirty(), "読み取りだけでは温存対象のまま");
        }
    }

    @Test
    void otherToolInkOpacityIsReadFromCA() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("source.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PDAnnotationInk ink = new PDAnnotationInk();
            ink.setRectangle(new PDRectangle(100, 600, 20, 20));
            ink.setInkList(new float[][]{{100, 610, 110, 605}});
            ink.getCOSObject().setFloat(COSName.CA, 0.5f);
            annotsOf(doc).add(ink.getCOSObject());

            new PdfAnnotationReader().read(doc);

            InkAnnotation model = find(doc.getPage(0), InkAnnotation.class);
            assertEquals(0.5, model.getOpacity(), 0.0001,
                    "他ツールの /CA が手書きの不透明度として読み込まれる");
        }
    }

    @Test
    void legacyPpap2OpacityKeyStillRead() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("source.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PDAnnotationInk ink = new PDAnnotationInk();
            ink.setRectangle(new PDRectangle(100, 600, 20, 20));
            ink.setInkList(new float[][]{{100, 610, 110, 605}});
            ink.getCOSObject().setFloat(PdfAnnotationReader.KEY_OPACITY, 0.5f);
            annotsOf(doc).add(ink.getCOSObject());

            new PdfAnnotationReader().read(doc);

            InkAnnotation model = find(doc.getPage(0), InkAnnotation.class);
            assertEquals(0.5, model.getOpacity(), 0.0001,
                    "旧PPAP2形式の /PPAP2Opacity も引き続き読み込まれる");
        }
    }

    @Test
    void editingOtherToolSquareKeepsOpacityOnSave() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("source.pdf"), 1);
        Path saved = tempDir.resolve("saved.pdf");
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            PDAnnotationSquare square = new PDAnnotationSquare();
            square.setRectangle(new PDRectangle(100, 600, 80, 50));
            square.getCOSObject().setFloat(COSName.CA, 0.5f);
            annotsOf(doc).add(square.getCOSObject());

            new PdfAnnotationReader().read(doc);

            // 編集（移動）しても保存後のPDFから /CA が消えないこと
            SquareAnnotation model = find(doc.getPage(0), SquareAnnotation.class);
            model.translate(10, 10);

            doc.getLock().writeLock().lock();
            try {
                new PdfAnnotationWriter(doc.getPdDocument()).apply(doc);
            } finally {
                doc.getLock().writeLock().unlock();
            }
            new PdfBoxDocumentAdapter().save(doc, saved);
            PdfAnnotationWriter.markAllClean(doc);
        }

        try (PdfDocument reloaded = new PdfBoxDocumentAdapter().load(saved)) {
            new PdfAnnotationReader().read(reloaded);
            SquareAnnotation model = find(reloaded.getPage(0), SquareAnnotation.class);
            assertEquals(0.5, model.getOpacity(), 0.0001,
                    "編集・保存しても不透明度は標準キー /CA で保持される");
            assertTrue(model.getOriginal().isPresent());
        }
    }

    private static COSArray annotsOf(PdfDocument doc) {
        org.apache.pdfbox.pdmodel.PDPage pdPage = doc.getPdDocument().getPage(0);
        COSBase base = pdPage.getCOSObject().getDictionaryObject(COSName.ANNOTS);
        if (base instanceof COSArray annots) {
            return annots;
        }
        COSArray created = new COSArray();
        pdPage.getCOSObject().setItem(COSName.ANNOTS, created);
        return created;
    }

    private static <T extends PdfAnnotationObject> T find(PdfPage page, Class<T> type) {
        List<PdfAnnotationObject> models = page.getAnnotations();
        for (PdfAnnotationObject model : models) {
            if (type.isInstance(model)) {
                return type.cast(model);
            }
        }
        throw new AssertionError("annotation が見つからない: " + type.getSimpleName());
    }
}
