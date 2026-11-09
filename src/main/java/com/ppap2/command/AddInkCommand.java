package com.ppap2.command;

import com.ppap2.model.InkAnnotation;
import com.ppap2.model.PdfPage;

/** 手書きメモ（Subtype=Ink）追加。1ストローク = 1 annotation = 1 undo（仕様11）。 */
public final class AddInkCommand extends AbstractAddAnnotationCommand {

    public AddInkCommand(PdfPage page, InkAnnotation annotation) {
        super(page, annotation);
    }

    @Override
    public String getDescription() {
        return "手書き追加";
    }
}
