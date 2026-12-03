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

import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.PdfPage;

import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

/** 手書き（Ink）選択時のリサイズハンドル表示（改修）を検証する。 */
class InkNodeResizeHandleTest {

    @Test
    void handlesAreVisibleOnlyWhenSelected() {
        PdfPage page = new PdfPage(new PDPage(new PDRectangle(600, 800)));
        InkAnnotation ink = new InkAnnotation(null, Color.rgb(40, 40, 40), 2f, 1.0,
                List.of(stroke()));
        InkNode node = new InkNode(ink, page);

        List<Rectangle> handles = new ArrayList<>();
        for (Node child : node.getChildrenUnmodifiable()) {
            if (child instanceof Parent parent) {
                for (Node grandChild : parent.getChildrenUnmodifiable()) {
                    if (grandChild instanceof Rectangle rect
                            && rect.getStyleClass().contains("resize-handle")) {
                        handles.add(rect);
                    }
                }
            }
        }
        assertEquals(4, handles.size(), "四隅にハンドルがある");
        assertTrue(handles.stream().noneMatch(Rectangle::isVisible),
                "未選択ではハンドルを表示しない");
        assertTrue(handles.stream().allMatch(Rectangle::isMouseTransparent),
                "未選択ではマウス操作を透過する");

        node.setSelected(true);
        assertTrue(handles.stream().allMatch(Rectangle::isVisible),
                "選択中はハンドルを表示する");
        assertTrue(handles.stream().noneMatch(Rectangle::isMouseTransparent),
                "選択中はハンドルを操作できる");

        node.setSelected(false);
        assertTrue(handles.stream().noneMatch(Rectangle::isVisible));
    }

    private static InkStroke stroke() {
        InkStroke stroke = new InkStroke();
        stroke.addPoint(new InkPoint(100, 500, 0.5));
        stroke.addPoint(new InkPoint(160, 560, 0.5));
        return stroke;
    }
}
