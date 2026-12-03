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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.ppap2.ai.AiReviewItem;
import com.ppap2.ai.AiReviewResult;

import javafx.geometry.Rectangle2D;

/** AI校正結果レイヤーの表示切替（改修）のテスト。 */
class PdfViewerViewModelAiVisibilityTest {

    @Test
    void newResultStartsVisibleEvenAfterHiding() {
        PdfViewerViewModel vm = new PdfViewerViewModel();
        vm.setAiReviewVisible(false);
        vm.setAiReviewResult(result());
        assertTrue(vm.isAiReviewVisible(), "新しい結果は表示状態で始まる");
        assertNotNull(vm.getAiReviewResult());
    }

    @Test
    void hidingKeepsResultAndShowingRestoresIt() {
        PdfViewerViewModel vm = new PdfViewerViewModel();
        vm.setAiReviewResult(result());
        vm.setAiReviewVisible(false);
        assertNotNull(vm.getAiReviewResult(), "非表示でも結果は保持する");
        assertFalse(vm.isAiReviewVisible());
        vm.setAiReviewVisible(true);
        assertNotNull(vm.getAiReviewResult());
        assertTrue(vm.isAiReviewVisible());
    }

    @Test
    void clearingResetsVisibility() {
        PdfViewerViewModel vm = new PdfViewerViewModel();
        vm.setAiReviewResult(result());
        vm.setAiReviewVisible(false);
        vm.clearAiReviewResult();
        assertNull(vm.getAiReviewResult());
        assertTrue(vm.isAiReviewVisible());
    }

    private static AiReviewResult result() {
        return new AiReviewResult(List.of(new AiReviewItem(
                0, new Rectangle2D(10, 20, 100, 18), "テスト")));
    }
}
