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

import java.util.List;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import com.ppap2.model.PdfPage;
import com.ppap2.model.TextMemoAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * ツール切り替え時のアノテーション選択状態（改修）を検証する。
 * 「選択」ツール・「投げ縄」ツールから切り替えた場合は選択を保持し、
 * それ以外のツールから切り替えた場合は従来どおり解除する。
 */
class ToolSwitchSelectionTest {

    private static final Color RED = Color.rgb(220, 40, 40);

    @Test
    void switchingFromSelectToolPreservesSelection() {
        MainViewModel vm = new MainViewModel();
        try {
            PdfPage page = page();
            TextMemoAnnotation memo = memo(72, 700);
            vm.getAnnotations().select(memo, page);
            assertEquals(1, vm.getAnnotations().getSelection().size());

            // 選択ツール → ペンツール: 選択を保持する
            vm.getToolPanel().setSelectedTool(ToolType.PEN_1);
            assertEquals(1, vm.getAnnotations().getSelection().size());
            assertTrue(vm.getAnnotations().isSelected(memo));

            // ペン → 選択ツール: 他ツール起点なので従来どおり解除される
            vm.getToolPanel().setSelectedTool(ToolType.SELECT);
            assertTrue(vm.getAnnotations().getSelection().isEmpty());

            // 選択ツール → テキスト選択: 選択を保持する
            vm.getAnnotations().select(memo, page);
            vm.getToolPanel().setSelectedTool(ToolType.TEXT_SELECT);
            assertEquals(1, vm.getAnnotations().getSelection().size());
            assertTrue(vm.getAnnotations().isSelected(memo));
        } finally {
            vm.close();
        }
    }

    @Test
    void switchingFromLassoPreservesMultipleSelection() {
        MainViewModel vm = new MainViewModel();
        try {
            PdfPage page = page();
            TextMemoAnnotation first = memo(72, 700);
            TextMemoAnnotation second = memo(72, 600);
            // 投げ縄ツールへ切り替えてから複数選択する
            vm.getToolPanel().setSelectedTool(ToolType.LASSO);
            vm.getAnnotations().selectMultiple(List.of(first, second), page);
            assertEquals(2, vm.getAnnotations().getSelection().size());

            // 投げ縄 → 円ツール: 複数選択を保持する
            vm.getToolPanel().setSelectedTool(ToolType.CIRCLE);
            assertEquals(2, vm.getAnnotations().getSelection().size());
            assertTrue(vm.getAnnotations().isSelected(first));
            assertTrue(vm.getAnnotations().isSelected(second));
        } finally {
            vm.close();
        }
    }

    @Test
    void switchingFromOtherToolClearsSelection() {
        MainViewModel vm = new MainViewModel();
        try {
            PdfPage page = page();
            TextMemoAnnotation memo = memo(72, 700);
            // ペンツールへ切り替えてから選択する
            vm.getToolPanel().setSelectedTool(ToolType.PEN_1);
            vm.getAnnotations().select(memo, page);
            assertEquals(1, vm.getAnnotations().getSelection().size());

            // ペン → 選択ツール: 従来どおり選択を解除する
            vm.getToolPanel().setSelectedTool(ToolType.SELECT);
            assertTrue(vm.getAnnotations().getSelection().isEmpty());
        } finally {
            vm.close();
        }
    }

    private static PdfPage page() {
        return new PdfPage(new PDPage(new PDRectangle(600, 800)));
    }

    private static TextMemoAnnotation memo(double x, double y) {
        return new TextMemoAnnotation(
                new Rectangle2D(x, y, 100, 30), "メモ",
                RED, TextMemoAnnotation.FONT_GOTHIC, 12);
    }
}
