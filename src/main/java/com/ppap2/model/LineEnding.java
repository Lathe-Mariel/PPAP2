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

/**
 * PDF のラインエンディング（/LE）スタイル。
 * Acrobat の線オブジェクトの始点・終点に付けられる形状に対応する。
 */
public enum LineEnding {

    /** なし。 */
    NONE("なし", "None"),
    /** 閉じた矢印（塗りつぶし三角形）。 */
    CLOSED_ARROW("閉じた矢印", "ClosedArrow"),
    /** 開いた矢印（V字の線）。 */
    OPEN_ARROW("開いた矢印", "OpenArrow"),
    /** 突き合わせ（線端に垂直な短い線）。 */
    BUTT("突き合わせ", "Butt"),
    /** ひし形。 */
    DIAMOND("ひし形", "Diamond"),
    /** 円形。 */
    CIRCLE("円形", "Circle"),
    /** 四角形。 */
    SQUARE("四角形", "Square");

    private final String label;
    private final String pdfName;

    LineEnding(String label, String pdfName) {
        this.label = label;
        this.pdfName = pdfName;
    }

    /** 設定ダイアログ等の表示名。 */
    public String getLabel() {
        return label;
    }

    /** PDF の /LE に書く名前。 */
    public String getPdfName() {
        return pdfName;
    }

    public boolean isNone() {
        return this == NONE;
    }

    /** 矢印（開き・閉じ）か。 */
    public boolean isArrow() {
        return this == CLOSED_ARROW || this == OPEN_ARROW;
    }

    /** /LE の名前から復元する。未知・null はなし。 */
    public static LineEnding ofPdf(String name) {
        if (name == null) {
            return NONE;
        }
        return switch (name) {
            case "ClosedArrow", "RClosedArrow" -> CLOSED_ARROW;
            case "OpenArrow", "ROpenArrow" -> OPEN_ARROW;
            case "Butt" -> BUTT;
            case "Diamond" -> DIAMOND;
            case "Circle" -> CIRCLE;
            case "Square" -> SQUARE;
            default -> NONE;
        };
    }

    /** 設定の保存文字列（enum 名）から復元する。不正なら fallback。 */
    public static LineEnding ofPreference(String name, LineEnding fallback) {
        if (name != null) {
            for (LineEnding ending : values()) {
                if (ending.name().equals(name)) {
                    return ending;
                }
            }
        }
        return fallback;
    }

    @Override
    public String toString() {
        return label;
    }
}
