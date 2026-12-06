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

import com.ppap2.model.CommentIcon;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.paint.Color;

/**
 * 「コメント」ツールの設定（新規コメントの既定色・アイコン種別・改修）。
 *
 * <p>ツールボタンを右クリックした設定ダイアログで編集され、
 * アプリケーション設定として永続化される。新規コメントの生成時に適用する。</p>
 */
public final class CommentSettings {

    private final ObjectProperty<Color> color;
    private final ObjectProperty<CommentIcon> icon;

    public CommentSettings(Color color, CommentIcon icon) {
        this.color = new SimpleObjectProperty<>(color);
        this.icon = new SimpleObjectProperty<>(
                icon == null ? CommentIcon.COMMENT : icon);
    }

    public ObjectProperty<Color> colorProperty() {
        return color;
    }

    public Color getColor() {
        return color.get();
    }

    public void setColor(Color color) {
        this.color.set(color);
    }

    public ObjectProperty<CommentIcon> iconProperty() {
        return icon;
    }

    public CommentIcon getIcon() {
        return icon.get();
    }

    public void setIcon(CommentIcon icon) {
        this.icon.set(icon == null ? CommentIcon.COMMENT : icon);
    }
}
