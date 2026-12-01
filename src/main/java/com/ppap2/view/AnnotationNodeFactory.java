package com.ppap2.view;

import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.ImageAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.StrikeoutAnnotation;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.model.UnsupportedAnnotation;

/** annotation モデルに対応する表示ノードを生成する。 */
public final class AnnotationNodeFactory {

    private AnnotationNodeFactory() {
    }

    public static AnnotationNode create(PdfAnnotationObject model, PdfPage page) {
        AnnotationNode node = switch (model) {
            case CommentAnnotation a -> new CommentIconNode(a, page);
            case TextMemoAnnotation a -> new TextMemoNode(a, page);
            case HighlightAnnotation a -> new HighlightNode(a, page);
            case StrikeoutAnnotation a -> new StrikeoutNode(a, page);
            case InkAnnotation a -> new InkNode(a, page);
            case LineAnnotation a -> new ShapeNode(a, page);
            case SquareAnnotation a -> new ShapeNode(a, page);
            case CircleAnnotation a -> new ShapeNode(a, page);
            case ImageAnnotation a -> new ImageNode(a, page);
            case UnsupportedAnnotation a -> new UnsupportedAnnotationNode(a, page);
            default -> new UnsupportedAnnotationNode(
                    new UnsupportedAnnotation(null, model.getSubtype(),
                            model.getBounds(), model.getColor()), page);
        };
        node.attach();
        return node;
    }
}
