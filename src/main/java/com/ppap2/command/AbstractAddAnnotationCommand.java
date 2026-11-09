package com.ppap2.command;

import java.util.Objects;

import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;

/**
 * annotation をページへ追加するコマンドの共通基盤。
 */
public abstract class AbstractAddAnnotationCommand implements UndoableCommand {

    protected final PdfPage page;
    protected final PdfAnnotationObject annotation;

    protected AbstractAddAnnotationCommand(PdfPage page, PdfAnnotationObject annotation) {
        this.page = Objects.requireNonNull(page);
        this.annotation = Objects.requireNonNull(annotation);
    }

    @Override
    public void execute() {
        page.getAnnotations().add(annotation);
    }

    @Override
    public void undo() {
        page.getAnnotations().remove(annotation);
    }
}
