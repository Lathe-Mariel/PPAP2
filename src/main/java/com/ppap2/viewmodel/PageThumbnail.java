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

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.image.Image;

/**
 * サムネイル1枚分のViewModel。
 */
public final class PageThumbnail {

    private final int pageIndex;
    private final double aspectRatio;
    private final ObjectProperty<Image> image = new SimpleObjectProperty<>();

    /**
     * @param pageIndex  0始まりのページインデックス
     * @param aspectRatio 幅/高さ比（プレースホルダの表示に使用）
     */
    public PageThumbnail(int pageIndex, double aspectRatio) {
        this.pageIndex = pageIndex;
        this.aspectRatio = aspectRatio;
    }

    public int getPageIndex() {
        return pageIndex;
    }

    public double getAspectRatio() {
        return aspectRatio;
    }

    public ObjectProperty<Image> imageProperty() {
        return image;
    }

    public Image getImage() {
        return image.get();
    }
}
