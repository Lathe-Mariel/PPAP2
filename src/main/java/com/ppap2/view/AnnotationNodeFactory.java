/*
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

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
