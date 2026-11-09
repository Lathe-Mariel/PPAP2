package com.ppap2.command;

import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;

/**
 * 空白ページの挿入（仕様21: 挿入）。
 *
 * <p>挿入サイズは挿入位置の既存ページに合わせる（末尾以降はA4）。
 * undo でページを除去し、redo で同一ページを復元する。</p>
 */
public final class InsertBlankPageCommand implements PageEditCommand {

    private final PdfDocument doc;
    private final int index;
    private PDPage pdPage;
    private PdfPage wrapper;

    public InsertBlankPageCommand(PdfDocument doc, int index) {
        this.doc = doc;
        this.index = index;
    }

    @Override
    public void execute() {
        if (pdPage == null) {
            PDRectangle size = index < doc.getPageCount()
                    ? doc.getPage(index).getPdPage().getCropBox()
                    : PDRectangle.A4;
            pdPage = new PDPage(size);
            wrapper = doc.adoptPage(pdPage);
        }
        doc.insertPage(Math.min(index, doc.getPageCount()), wrapper);
    }

    @Override
    public void undo() {
        doc.removePage(doc.indexOfPage(wrapper));
    }

    @Override
    public String getDescription() {
        return "ページ挿入";
    }
}
