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

/**
 * ツールパネルで選択できるツール。
 */
public enum ToolType {

    /** annotation の選択・編集ツール */
    SELECT("選択"),
    /** 投げ縄選択（自由曲線で囲んだ/触れた annotation をまとめて選択） */
    LASSO("投げ縄"),
    /** 元PDFテキストの選択（仕様10） */
    TEXT_SELECT("テキスト選択"),
    /** コメント追加（Subtype=Text） */
    COMMENT("コメント"),
    /** テキストメモ追加（Subtype=FreeText） */
    TEXT_MEMO("テキストメモ"),
    /** 矩形ハイライト追加（Subtype=Highlight）。ハイライト1〜3はそれぞれ独自の色と透明度を持つ。 */
    HIGHLIGHT_1("ハイライト1"),
    /** 矩形ハイライト追加（Subtype=Highlight）・ハイライト2。 */
    HIGHLIGHT_2("ハイライト2"),
    /** 矩形ハイライト追加（Subtype=Highlight）・ハイライト3。 */
    HIGHLIGHT_3("ハイライト3"),
    /** 手書きメモ（Subtype=Ink、仕様11）。ペン1〜3はそれぞれ独自の色と線幅を持つ。 */
    PEN_1("ペン1"),
    /** 手書きメモ（Subtype=Ink）・ペン2。 */
    PEN_2("ペン2"),
    /** 手書きメモ（Subtype=Ink）・ペン3。 */
    PEN_3("ペン3"),
    /** 直線（Subtype=Line）。直線・四角・円・矢印はそれぞれ独自の色と線幅を持つ。 */
    LINE("直線"),
    /** 四角形（Subtype=Square） */
    SQUARE("四角"),
    /** 円（Subtype=Circle） */
    CIRCLE("円"),
    /** 矢印（Subtype=Line + 終点矢印） */
    ARROW("矢印"),
    /** 画像注釈の追加（Subtype=Stamp、仕様22） */
    IMAGE("画像");

    private final String label;

    ToolType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** 図形作成ツール（直線・四角・円・矢印）か。 */
    public boolean isShapeTool() {
        return this == LINE || this == SQUARE || this == CIRCLE || this == ARROW;
    }

    /** ペンツール（ペン1〜3）か。 */
    public boolean isPenTool() {
        return this == PEN_1 || this == PEN_2 || this == PEN_3;
    }

    /** ハイライトツール（ハイライト1〜3）か。 */
    public boolean isHighlightTool() {
        return this == HIGHLIGHT_1 || this == HIGHLIGHT_2 || this == HIGHLIGHT_3;
    }

    /** ハイライトの番号（0起動。ハイライト1=0, ハイライト2=1, ハイライト3=2）。ハイライト以外は -1。 */
    public int highlightIndex() {
        if (!isHighlightTool()) {
            return -1;
        }
        return switch (this) {
            case HIGHLIGHT_1 -> 0;
            case HIGHLIGHT_2 -> 1;
            default -> 2;
        };
    }

    /** ペンの番号（0起動。ペン1=0, ペン2=1, ペン3=2）。ペン以外は -1。 */
    public int penIndex() {
        if (!isPenTool()) {
            return -1;
        }
        return switch (this) {
            case PEN_1 -> 0;
            case PEN_2 -> 1;
            default -> 2;
        };
    }

    /** 図形の番号（0起動。直線=0, 四角=1, 円=2, 矢印=3）。図形ツール以外は -1。 */
    public int shapeIndex() {
        if (!isShapeTool()) {
            return -1;
        }
        return switch (this) {
            case LINE -> 0;
            case SQUARE -> 1;
            case CIRCLE -> 2;
            default -> 3;
        };
    }

    /** ドラッグで領域/端点を作成するツールか。 */
    public boolean isDragCreateTool() {
        return this == TEXT_MEMO || isHighlightTool() || isShapeTool();
    }
}
