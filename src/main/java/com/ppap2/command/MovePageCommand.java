package com.ppap2.command;

import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;

/**
 * ページ並べ替え（仕様21: 並べ替え。サムネイルD&D用）。1コマンド = 1 Undo。
 *
 * <p>{@code to} は from のページを除去した後のリストにおける挿入位置として解釈する。
 * undo は逆方向の移動で元に戻す（ラッパーの同一性は removePage/insertPage で保たれる）。</p>
 */
public final class MovePageCommand implements PageEditCommand {

    private final PdfDocument doc;
    private final int from;
    private final int to;

    public MovePageCommand(PdfDocument doc, int from, int to) {
        this.doc = doc;
        this.from = from;
        this.to = to;
    }

    @Override
    public void execute() {
        if (from < 0 || from >= doc.getPageCount()) {
            return;
        }
        PdfPage page = doc.removePage(from);
        doc.insertPage(Math.min(to, doc.getPageCount()), page);
    }

    @Override
    public void undo() {
        if (to < 0 || to >= doc.getPageCount()) {
            return;
        }
        PdfPage page = doc.removePage(Math.min(to, doc.getPageCount() - 1));
        doc.insertPage(Math.min(from, doc.getPageCount()), page);
    }

    @Override
    public String getDescription() {
        return "ページ並べ替え";
    }
}
