package com.ppap2.command;

import com.ppap2.model.ImageAnnotation;
import com.ppap2.model.PdfPage;

/** 画像注釈（Subtype=Stamp + /NM マーカー）追加（仕様22）。 */
public final class AddImageCommand extends AbstractAddAnnotationCommand {

    public AddImageCommand(PdfPage page, ImageAnnotation annotation) {
        super(page, annotation);
    }

    @Override
    public String getDescription() {
        return "画像追加";
    }
}
