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

package com.ppap2.model;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 未対応annotation の種別判定（改修: Linkの非表示設定）を検証する。
 */
class UnsupportedAnnotationTest {

    @Test
    void identifiesLinkAnnotation() {
        assertTrue(unsupported("Link").isLink(), "Link はリンクとして判定される");
        assertTrue(unsupported("link").isLink(), "大文字小文字は区別しない");
        assertFalse(unsupported("Widget").isLink());
        assertFalse(unsupported("Popup").isLink());
    }

    private static UnsupportedAnnotation unsupported(String subtype) {
        return new UnsupportedAnnotation(null, subtype,
                new Rectangle2D(0, 0, 10, 10), Color.GRAY);
    }
}
