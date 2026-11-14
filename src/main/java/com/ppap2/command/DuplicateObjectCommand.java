package com.ppap2.command;

import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;

/**
 * annotation の複製をページへ追加する（コンテキストメニュー「複製」・改修）。
 * 1回の複製 = 1 Undo。
 */
public final class DuplicateObjectCommand extends AbstractAddAnnotationCommand {

    public DuplicateObjectCommand(PdfPage page, PdfAnnotationObject annotation) {
        super(page, annotation);
    }

    @Override
    public void execute() {
        page.getAnnotations().add(annotation);
    }

    @Override
    public void undo() {
        page.getAnnotations().remove(annotation);
    }

    @Override
    public String getDescription() {
        return "複製";
    }
}
