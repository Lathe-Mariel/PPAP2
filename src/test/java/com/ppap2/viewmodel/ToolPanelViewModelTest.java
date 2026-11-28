package com.ppap2.viewmodel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.ppap2.model.TextMemoAnnotation;

/** 編集者名（コメント作成者）の設定のテスト（改修）。 */
class ToolPanelViewModelTest {

    @Test
    void authorIsTrimmed() {
        ToolPanelViewModel vm = new ToolPanelViewModel();
        vm.setAuthor("  山田 太郎  ");
        assertEquals("山田 太郎", vm.getAuthor());
    }

    @Test
    void blankAuthorFallsBackToDefault() {
        ToolPanelViewModel vm = new ToolPanelViewModel();
        vm.setAuthor("   ");
        assertEquals(ToolPanelViewModel.DEFAULT_AUTHOR, vm.getAuthor());
        vm.setAuthor(null);
        assertEquals(ToolPanelViewModel.DEFAULT_AUTHOR, vm.getAuthor());
    }

    @Test
    void memoFontSizeIsClamped() {
        ToolPanelViewModel vm = new ToolPanelViewModel();
        vm.setMemoFontSize(1000);
        assertEquals(96, vm.getMemoFontSize(), 0.001);
        vm.setMemoFontSize(1);
        assertEquals(6, vm.getMemoFontSize(), 0.001);
    }

    @Test
    void memoLineSpacingIsClamped() {
        ToolPanelViewModel vm = new ToolPanelViewModel();
        vm.setMemoLineSpacing(100);
        assertEquals(TextMemoAnnotation.MAX_LINE_SPACING, vm.getMemoLineSpacing(), 0.001);
        vm.setMemoLineSpacing(0.01);
        assertEquals(TextMemoAnnotation.MIN_LINE_SPACING, vm.getMemoLineSpacing(), 0.001);
    }

    @Test
    void memoFontFamilyCanBeChanged() {
        ToolPanelViewModel vm = new ToolPanelViewModel();
        vm.setMemoFontFamily(TextMemoAnnotation.FONT_MINCHO);
        assertEquals(TextMemoAnnotation.FONT_MINCHO, vm.getMemoFontFamily());
    }
}
