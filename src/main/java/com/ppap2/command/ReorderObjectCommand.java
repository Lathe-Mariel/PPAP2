package com.ppap2.command;

import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;

/**
 * annotation の重なり順を変更する（コンテキストメニュー「前面へ移動」「後面へ移動」・改修）。
 *
 * <p>ページの annotation リストの順序が描画順・ヒットテスト順（末尾が最前面）に
 * 対応する。1回の移動 = 1 Undo。</p>
 */
public final class ReorderObjectCommand implements UndoableCommand {

    private final PdfPage page;
    private final PdfAnnotationObject target;
    /** true: 最前面（リスト末尾）へ、false: 最背面（リスト先頭）へ。 */
    private final boolean toFront;
    /** 実行前の位置（undo 用）。 */
    private int fromIndex = -1;

    public ReorderObjectCommand(PdfPage page, PdfAnnotationObject target, boolean toFront) {
        this.page = page;
        this.target = target;
        this.toFront = toFront;
    }

    @Override
    public void execute() {
        fromIndex = page.getAnnotations().indexOf(target);
        if (fromIndex < 0) {
            return;
        }
        page.getAnnotations().remove(fromIndex);
        int to = toFront ? page.getAnnotations().size() : 0;
        page.getAnnotations().add(to, target);
    }

    @Override
    public void undo() {
        int current = page.getAnnotations().indexOf(target);
        if (current < 0) {
            return;
        }
        page.getAnnotations().remove(current);
        int to = Math.max(0, Math.min(fromIndex, page.getAnnotations().size()));
        page.getAnnotations().add(to, target);
    }

    @Override
    public String getDescription() {
        return toFront ? "前面へ移動" : "後面へ移動";
    }
}
