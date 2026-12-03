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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.SquareAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** 投げ縄の Shift 追加選択（改修）で使う選択の合成を検証する。 */
class LassoSelectionUnionTest {

    private static final Color RED = Color.rgb(220, 40, 40);

    @Test
    void unionKeepsExistingSelectionAndAddsNewHits() {
        PdfAnnotationObject a = square(0);
        PdfAnnotationObject b = square(30);
        PdfAnnotationObject c = square(60);

        List<PdfAnnotationObject> result = AnnotationOverlayController.unionSelection(
                List.of(a, b), List.of(b, c));

        assertEquals(List.of(a, b, c), result,
                "既存の選択を先に保ち、重複なく新しいヒットを追加する");
    }

    @Test
    void emptyOrNullListsAreHandled() {
        PdfAnnotationObject a = square(0);

        assertEquals(List.of(a),
                AnnotationOverlayController.unionSelection(List.of(), List.of(a)));
        assertEquals(List.of(a),
                AnnotationOverlayController.unionSelection(List.of(a), List.of()));
        assertTrue(AnnotationOverlayController.unionSelection(null, null).isEmpty());
    }

    private static SquareAnnotation square(double x) {
        return new SquareAnnotation(new Rectangle2D(x, 0, 20, 20), RED, 2f);
    }
}
