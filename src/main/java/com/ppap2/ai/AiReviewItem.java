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

package com.ppap2.ai;

import javafx.geometry.Rectangle2D;

/**
 * AI校正の指摘1件（改修）。表示専用で PDF には保存しない。
 *
 * @param pageIndex     ページ（0始まり）
 * @param displayBounds 表示空間の矩形（左上原点・ページ回転適用後・100%時の
 *                      ポイント。ビューワのページ画像と同じ座標系）
 * @param message       指摘内容（校正記号では挿入・訂正する文字、または注記）
 * @param mark          赤入れ（校正記号）の種類（改修）
 */
public record AiReviewItem(int pageIndex, Rectangle2D displayBounds, String message,
        AiReviewMark mark) {

    public AiReviewItem {
        message = message == null ? "" : message;
        mark = mark == null ? AiReviewMark.NONE : mark;
    }

    /** 校正記号なしの指摘（従来の矩形＋メッセージ表示）。 */
    public AiReviewItem(int pageIndex, Rectangle2D displayBounds, String message) {
        this(pageIndex, displayBounds, message, AiReviewMark.NONE);
    }
}
