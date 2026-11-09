package com.ppap2.command;

import com.ppap2.model.PdfPage;
import com.ppap2.model.TextMemoAnnotation;

/** テキストメモ（Subtype=FreeText）追加。 */
public final class AddTextMemoCommand extends AbstractAddAnnotationCommand {

    public AddTextMemoCommand(PdfPage page, TextMemoAnnotation annotation) {
        super(page, annotation);
    }

    @Override
    public String getDescription() {
        return "テキストメモ追加";
    }
}
