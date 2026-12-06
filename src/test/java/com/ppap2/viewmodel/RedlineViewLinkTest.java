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

package com.ppap2.viewmodel;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentStatus;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 赤入れ一覧の「表示リンク」（絞り込み結果だけを PDF ビューワに表示・改修）のテスト。
 */
class RedlineViewLinkTest {

    @Test
    void visibleSetRestrictsOnlyItsLayer() {
        try (MainViewModel vm = new MainViewModel()) {
            CommentAnnotation hit = comment();
            CommentAnnotation other = comment();

            assertTrue(vm.isEditAnnotationVisible(other), "制限なしは全表示");

            vm.setEditVisibleAnnotations(List.of(hit));
            assertTrue(vm.isEditAnnotationVisible(hit), "絞り込みにヒットした項目は表示");
            assertFalse(vm.isEditAnnotationVisible(other), "ヒットしない項目は非表示");
            assertTrue(vm.isReferenceAnnotationVisible(other),
                    "参照オーバレイは編集タブの絞り込みの影響を受けない");
            assertTrue(vm.isAiAnnotationVisible(other),
                    "AI校正レイヤは編集タブの絞り込みの影響を受けない");

            vm.clearRedlineVisibleAnnotations();
            assertTrue(vm.isEditAnnotationVisible(other), "制限解除で全表示へ戻る");
        }
    }

    @Test
    void emptyVisibleSetHidesEveryAnnotation() {
        try (MainViewModel vm = new MainViewModel()) {
            CommentAnnotation annotation = comment();
            vm.setEditVisibleAnnotations(List.of());
            assertFalse(vm.isEditAnnotationVisible(annotation),
                    "ヒット0件のときは PDF 上に何も表示しない");
        }
    }

    private static CommentAnnotation comment() {
        return new CommentAnnotation(new Rectangle2D(0, 0, 22, 22), "", "編集者",
                LocalDateTime.now(), CommentStatus.OPEN, Color.RED);
    }
}
