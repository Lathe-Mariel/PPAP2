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

package com.ppap2.service;

/**
 * 検索・リンタ用の文字列正規化（仕様16 オプション）。
 *
 * <p>大文字小文字を区別しない場合は小文字へ、全角半角を区別しない場合は
 * 全角ASCII（U+FF01〜U+FF5E）と全角空白（U+3000）を半角へ置き換える。
 * いずれも1文字→1文字の長さ保存変換のため、正規化後の位置で一致させれば
 * 元の文字位置にそのまま対応付けられる。</p>
 */
public final class TextNormalizer {

    private TextNormalizer() {
    }

    /**
     * @param text           対象文字列
     * @param caseSensitive  true = 大文字小文字を区別する
     * @param widthSensitive true = 全角半角を区別する
     */
    public static String normalize(String text, boolean caseSensitive, boolean widthSensitive) {
        if (text == null || (caseSensitive && widthSensitive)) {
            return text == null ? "" : text;
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!widthSensitive) {
                c = toHalfWidth(c);
            }
            if (!caseSensitive) {
                c = Character.toLowerCase(c);
            }
            sb.append(c);
        }
        return sb.toString();
    }

    /**
     * 改行文字（CR/LF・Unicode 行区切り U+2028/U+2029）を取り除く（改修）。
     * テキスト選択した文字列をコンテキストメニューの各機能へ渡すときに使う。
     */
    public static String removeNewlines(String text) {
        if (text == null || text.isEmpty()) {
            return text == null ? "" : text;
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!isNewline(c)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 改行文字か（CR/LF・Unicode 行区切り）。 */
    public static boolean isNewline(char c) {
        return c == '\n' || c == '\r' || c == ' ' || c == ' ';
    }

    /** 全角ASCII・全角空白を半角へ（それ以外はそのまま）。 */
    private static char toHalfWidth(char c) {
        if (c >= 0xFF01 && c <= 0xFF5E) {
            return (char) (c - 0xFEE0);
        }
        if (c == 0x3000) {
            return ' ';
        }
        return c;
    }
}
