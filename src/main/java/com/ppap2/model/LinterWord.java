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

import javafx.scene.paint.Color;

/** リンタ（表記統一）チェックワード。PDFには保存せずアプリ設定として管理する。 */
public final class LinterWord {

    private final String word;
    /** ワードごとのハイライト色（未指定時は既定色）。 */
    private final Color color;
    /** リンタ検索の対象にするか（ON/OFF・改修）。 */
    private boolean enabled;

    public LinterWord(String word, Color color) {
        this(word, color, true);
    }

    /** ON/OFF を指定して生成する（改修）。 */
    public LinterWord(String word, Color color, boolean enabled) {
        this.word = word == null ? "" : word;
        this.color = color == null ? Color.ORANGE : color;
        this.enabled = enabled;
    }

    public String getWord() {
        return word;
    }

    public Color getColor() {
        return color;
    }

    /** リンタ検索の対象か（改修）。 */
    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isValid() {
        return !word.isBlank();
    }
}
