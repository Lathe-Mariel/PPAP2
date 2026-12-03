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

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import com.ppap2.model.PdfDocument;

/** 文書読込時の既定ズーム倍率（改修）のテスト。 */
class PdfViewerViewModelDefaultZoomTest {

    @Test
    void appliesDefaultZoomToBothViewsOnDocumentLoad() throws Exception {
        PdfViewerViewModel vm = new PdfViewerViewModel();
        vm.setDefaultZoom(1.5);
        try (PDDocument pd = new PDDocument()) {
            pd.addPage(new PDPage(PDRectangle.A4));
            PdfDocument doc = new PdfDocument(pd, null);
            vm.setDocument(doc);
            assertEquals(1.5, vm.getViewA().getZoom(), 1e-9);
            assertEquals(1.5, vm.getViewB().getZoom(), 1e-9);
        }
    }

    @Test
    void clampsDefaultZoomToViewerRange() throws Exception {
        PdfViewerViewModel vm = new PdfViewerViewModel();
        try (PDDocument pd = new PDDocument()) {
            pd.addPage(new PDPage(PDRectangle.A4));
            PdfDocument doc = new PdfDocument(pd, null);

            vm.setDefaultZoom(10.0);
            vm.setDocument(doc);
            assertEquals(PdfViewerViewModel.MAX_ZOOM, vm.getViewA().getZoom(), 1e-9);

            vm.setDefaultZoom(0.1);
            vm.setDocument(doc);
            assertEquals(PdfViewerViewModel.MIN_ZOOM, vm.getViewA().getZoom(), 1e-9);
        }
    }
}
