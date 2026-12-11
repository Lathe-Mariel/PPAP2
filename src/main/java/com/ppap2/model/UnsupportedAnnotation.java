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

import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 未対応annotation（Link/Popup/FileAttachment/Polygon/Polyline/他ツール製Stamp/
 * Caret/Underline/Squiggly/Widget/Movie/Sound/Screen/RichMedia）。
 *
 * <p>表示のみ。選択・編集・削除は不可。保存時は元の annotation を変更せず温存する。
 * 取消し線（StrikeOut）は {@link StrikeoutAnnotation} として選択・編集できる。</p>
 */
public final class UnsupportedAnnotation extends PdfAnnotationObject {

    private final String subtype;

    public UnsupportedAnnotation(PDAnnotation original, String subtype, Rectangle2D bounds,
            Color color) {
        super(original, bounds, color);
        this.subtype = subtype;
    }

    @Override
    public String getSubtype() {
        return subtype;
    }

    /** 編集不可のため markDirty は無効。 */
    @Override
    public void markDirty() {
        // 未対応annotationは保存時に温存されるためdirtyにしない
    }

    /** 表示対象外（Popupなど親に従属するもの）か。 */
    public boolean isDependent() {
        return getOriginal()
                .map(a -> "Popup".equals(a.getSubtype()))
                .orElse(false);
    }

    /** リンク annotation か（設定で非表示にできる・改修）。 */
    public boolean isLink() {
        return "Link".equalsIgnoreCase(subtype);
    }
}
