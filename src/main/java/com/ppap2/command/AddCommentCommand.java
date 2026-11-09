package com.ppap2.command;

import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.PdfPage;

/** コメント（Subtype=Text）追加。 */
public final class AddCommentCommand extends AbstractAddAnnotationCommand {

    public AddCommentCommand(PdfPage page, CommentAnnotation annotation) {
        super(page, annotation);
    }

    @Override
    public String getDescription() {
        return "コメント追加";
    }
}
