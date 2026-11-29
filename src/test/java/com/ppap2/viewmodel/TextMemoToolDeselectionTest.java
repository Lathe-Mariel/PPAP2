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
 * テキストメモ選択中に他のツールへ切り替えたときの選択解除（改修）を検証する。
 */
class TextMemoToolDeselectionTest {

    @Test
    void switchingToAnotherToolDeselectsTextMemo() {
        MainViewModel vm = new MainViewModel();
        try {
            PdfPage page = new PdfPage(new PDPage(new PDRectangle(600, 800)));
            TextMemoAnnotation memo = new TextMemoAnnotation(
                    new Rectangle2D(72, 700, 100, 30), "メモ",
                    Color.rgb(220, 40, 40), TextMemoAnnotation.FONT_GOTHIC, 12);

            vm.getAnnotations().select(memo, page);
            assertEquals(1, vm.getAnnotations().getSelection().size());

            // 他のツールへ切り替えるとテキストメモの選択が解除される
            vm.getToolPanel().setSelectedTool(ToolType.PEN_1);
            assertTrue(vm.getAnnotations().getSelection().isEmpty());

            // 選択ツールへ戻すだけでは解除しない
            vm.getAnnotations().select(memo, page);
            vm.getToolPanel().setSelectedTool(ToolType.SELECT);
            assertEquals(1, vm.getAnnotations().getSelection().size());

            // 別のツール（テキスト選択）でも解除される
            vm.getToolPanel().setSelectedTool(ToolType.TEXT_SELECT);
            assertTrue(vm.getAnnotations().getSelection().isEmpty());
        } finally {
            vm.close();
        }
    }
}
