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

import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import com.ppap2.model.LineAnnotation;
import com.ppap2.model.LineEnding;
import com.ppap2.model.PdfPage;

import javafx.geometry.Point2D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

/**
 * 直線の選択ハンドル位置（改修）を検証する。
 * 四角・円・突き合わせ・ひし形のエンディングでは、線端中心の図形と重ならないよう
 * ハンドルを外側へハンドル幅分移動する。
 */
class ShapeNodeHandleTest {

    private static final Color RED = Color.rgb(220, 40, 40);

    @Test
    void centerEndingHandlesAreShiftedOutward() {
        for (LineEnding ending : List.of(LineEnding.SQUARE, LineEnding.CIRCLE,
                LineEnding.BUTT, LineEnding.DIAMOND)) {
            List<Double> centers = handleCenters(line(LineEnding.NONE, ending));
            assertEquals(2, centers.size());
            assertEquals(100, centers.get(0), 0.01,
                    ending + " 始点ハンドルは線端のまま");
            assertEquals(200 + AnnotationNode.HANDLE_SIZE, centers.get(1), 0.01,
                    ending + " 終点ハンドルは外側へハンドル幅分移動");
        }
    }

    @Test
    void arrowAndNoneHandlesStayAtEndpoints() {
        for (LineEnding ending : List.of(LineEnding.NONE, LineEnding.CLOSED_ARROW,
                LineEnding.OPEN_ARROW)) {
            List<Double> centers = handleCenters(line(LineEnding.NONE, ending));
            assertEquals(100, centers.get(0), 0.01);
            assertEquals(200, centers.get(1), 0.01,
                    ending + " のハンドルは線端のまま");
        }
    }

    @Test
    void startEndingHandleIsShiftedOutward() {
        List<Double> centers = handleCenters(line(LineEnding.SQUARE, LineEnding.NONE));
        assertEquals(100 - AnnotationNode.HANDLE_SIZE, centers.get(0), 0.01,
                "始点の四角形も外側へ移動する");
        assertEquals(200, centers.get(1), 0.01);
    }

    private static ShapeNode line(LineEnding startEnding, LineEnding endEnding) {
        PdfPage page = new PdfPage(new PDPage(new PDRectangle(589.605f, 802.204f)));
        LineAnnotation line = new LineAnnotation(
                new Point2D(100, 500), new Point2D(200, 500), RED, 2f,
                startEnding, endEnding);
        return new ShapeNode(line, page);
    }

    private static List<Double> handleCenters(ShapeNode node) {
        Group content = (Group) node.getChildrenUnmodifiable().get(0);
        List<Double> centers = new ArrayList<>();
        for (Node child : content.getChildrenUnmodifiable()) {
            if (child instanceof Rectangle rect
                    && rect.getStyleClass().contains("resize-handle")) {
                centers.add(rect.getX() + rect.getWidth() / 2);
            }
        }
        centers.sort(Double::compare);
        return centers;
    }
}
