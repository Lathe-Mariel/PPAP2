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
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import com.ppap2.model.PdfPage;
import com.ppap2.model.TextMemoAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * オブジェクト選択中にツールを切り替えたときの選択解除（改修）を検証する。
 */
class TextMemoToolDeselectionTest {

    @Test
    void switchingToolDeselectsSelectedObject() {
        MainViewModel vm = new MainViewModel();
        try {
            PdfPage page = new PdfPage(new PDPage(new PDRectangle(600, 800)));
            TextMemoAnnotation memo = new TextMemoAnnotation(
                    new Rectangle2D(72, 700, 100, 30), "メモ",
                    Color.rgb(220, 40, 40), TextMemoAnnotation.FONT_GOTHIC, 12);

            vm.getAnnotations().select(memo, page);
            assertEquals(1, vm.getAnnotations().getSelection().size());

            // 他のツールへ切り替えると選択が解除される
            vm.getToolPanel().setSelectedTool(ToolType.PEN_1);
            assertTrue(vm.getAnnotations().getSelection().isEmpty());

            // 選択ツールへ切り替えた場合も解除される（改修: ツール切替時は全解除）
            vm.getAnnotations().select(memo, page);
            vm.getToolPanel().setSelectedTool(ToolType.SELECT);
            assertTrue(vm.getAnnotations().getSelection().isEmpty());

            // 別のツール（テキスト選択）でも解除される
            vm.getAnnotations().select(memo, page);
            vm.getToolPanel().setSelectedTool(ToolType.TEXT_SELECT);
            assertTrue(vm.getAnnotations().getSelection().isEmpty());
        } finally {
            vm.close();
        }
    }
}
