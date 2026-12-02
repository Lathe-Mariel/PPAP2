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

package com.ppap2.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.model.PdfDocument;
import com.ppap2.testutil.TestPdfGenerator;
import com.ppap2.viewmodel.PdfViewerViewModel.PageLayout;

/**
 * 見開き表示の開始ページ位置設定（改修）を検証する。
 * 既定は1ページ目を右単独、設定時は1ページ目を左にして以降を左右交互に配置する。
 */
class PageLayoutEngineFacingParityTest {

    @TempDir
    Path tempDir;

    @Test
    void defaultPlacesFirstPageOnRightAndPairsPagesFromTwo() throws IOException {
        try (PdfDocument doc = open(4)) {
            PageLayoutEngine engine = new PageLayoutEngine(slot -> { });
            engine.setDocument(doc);
            engine.setMode(PageLayout.FACING);
            engine.setZoom(1.0);

            PageLayoutEngine.Slot page1 = engine.findSlot(0);
            PageLayoutEngine.Slot page2 = engine.findSlot(1);
            PageLayoutEngine.Slot page3 = engine.findSlot(2);

            assertTrue(page1.x > page2.x, "既定は1ページ目を右側に単独配置");
            assertTrue(page1.y < page2.y, "1ページ目は先頭行");
            assertEquals(page2.y, page3.y, 0.001, "2ページ目と3ページ目が同じ見開き");
            assertTrue(page2.x < page3.x, "2ページ目が左、3ページ目が右");
        }
    }

    @Test
    void firstPageOnLeftPlacesOneLeftTwoRightAndAlternates() throws IOException {
        try (PdfDocument doc = open(4)) {
            PageLayoutEngine engine = new PageLayoutEngine(slot -> { });
            engine.setDocument(doc);
            engine.setMode(PageLayout.FACING);
            engine.setZoom(1.0);
            engine.setFirstPageOnLeft(true);

            PageLayoutEngine.Slot page1 = engine.findSlot(0);
            PageLayoutEngine.Slot page2 = engine.findSlot(1);
            PageLayoutEngine.Slot page3 = engine.findSlot(2);
            PageLayoutEngine.Slot page4 = engine.findSlot(3);

            assertEquals(page1.y, page2.y, 0.001, "1ページ目と2ページ目が同じ見開き");
            assertTrue(page1.x < page2.x, "1ページ目が左、2ページ目が右");
            assertEquals(page1.x, page3.x, 0.001, "3ページ目も左");
            assertEquals(page2.x, page4.x, 0.001, "4ページ目も右");
            assertTrue(page1.y < page3.y, "次の見開きは下の行");
        }
    }

    @Test
    void togglingBackReturnsFirstPageToRight() throws IOException {
        try (PdfDocument doc = open(3)) {
            PageLayoutEngine engine = new PageLayoutEngine(slot -> { });
            engine.setDocument(doc);
            engine.setMode(PageLayout.FACING);
            engine.setFirstPageOnLeft(true);
            engine.setFirstPageOnLeft(false);

            assertTrue(engine.findSlot(0).x > engine.findSlot(1).x,
                    "既定に戻すと1ページ目は右側");
        }
    }

    private PdfDocument open(int pages) throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(
                tempDir.resolve("facing-" + pages + ".pdf"), pages);
        return new PdfBoxDocumentAdapter().load(source);
    }
}
