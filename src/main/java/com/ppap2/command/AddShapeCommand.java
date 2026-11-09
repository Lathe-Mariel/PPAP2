package com.ppap2.command;

import com.ppap2.model.PdfPage;
import com.ppap2.model.ShapeAnnotation;

/**
 * 図形注釈（直線・四角形・円・矢印、Subtype=Line/Square/Circle）追加（仕様11）。
 */
public final class AddShapeCommand extends AbstractAddAnnotationCommand {

    public AddShapeCommand(PdfPage page, ShapeAnnotation annotation) {
        super(page, annotation);
    }

    @Override
    public String getDescription() {
        return "図形追加";
    }
}
