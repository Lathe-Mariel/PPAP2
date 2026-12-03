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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.ppap2.model.SquareAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * コンテキストメニューのグループ化項目の表示条件（改修）を検証する。
 *
 * <p>{@link ContextMenuBuilder} 本体は JavaFX コントロールを生成するため、
 * 表示条件の判定メソッドだけをテストする。</p>
 */
class ContextMenuGroupingTest {

    private static final Color RED = Color.rgb(220, 40, 40);

    @Test
    void multiSelectionCanGroupAndCannotUngroup() {
        SquareAnnotation a = square(10, 10);
        SquareAnnotation b = square(40, 10);
        List<SquareAnnotation> targets = List.of(a, b);

        assertTrue(ContextMenuBuilder.canGroup(targets),
                "複数選択ならグループ化を表示する");
        assertFalse(ContextMenuBuilder.canUngroup(targets),
                "未グループなら解除は表示しない");
    }

    @Test
    void groupedSelectionCanOnlyUngroup() {
        SquareAnnotation a = square(10, 10);
        SquareAnnotation b = square(40, 10);
        UUID groupId = UUID.randomUUID();
        a.setGroupId(groupId);
        b.setGroupId(groupId);
        List<SquareAnnotation> targets = List.of(a, b);

        assertFalse(ContextMenuBuilder.canGroup(targets),
                "全員同じグループなら再グループ化は表示しない");
        assertTrue(ContextMenuBuilder.canUngroup(targets),
                "グループ化済みなら解除を表示する");
    }

    @Test
    void partiallyGroupedSelectionCanGroupAndUngroup() {
        SquareAnnotation a = square(10, 10);
        SquareAnnotation b = square(40, 10);
        a.setGroupId(UUID.randomUUID());

        assertTrue(ContextMenuBuilder.canGroup(List.of(a, b)),
                "グループと未グループが混在していればグループ化できる");
        assertTrue(ContextMenuBuilder.canUngroup(List.of(a, b)));
    }

    @Test
    void singleSelectionCannotGroup() {
        SquareAnnotation a = square(10, 10);
        assertFalse(ContextMenuBuilder.canGroup(List.of(a)));
    }

    private static SquareAnnotation square(double x, double y) {
        return new SquareAnnotation(new Rectangle2D(x, y, 20, 20), RED, 2f);
    }
}
