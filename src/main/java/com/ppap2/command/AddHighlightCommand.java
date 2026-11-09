package com.ppap2.command;

import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.PdfPage;

/** ハイライト（Subtype=Highlight）追加。 */
public final class AddHighlightCommand extends AbstractAddAnnotationCommand {

    public AddHighlightCommand(PdfPage page, HighlightAnnotation annotation) {
        super(page, annotation);
    }

    @Override
    public String getDescription() {
        return "ハイライト追加";
    }
}
