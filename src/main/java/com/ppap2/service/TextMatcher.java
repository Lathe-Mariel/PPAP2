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
 * 改行文字を無視する文字列一致（検索・リンタ検索用・改修）。
 *
 * <p>対象ワード内の任意の位置に改行文字が入っていても一致させる。
 * たとえば対象ワード "OpenAI" は、テキスト側の "Open\nAI" にも一致する。
 * 対象ワード自身に改行が含まれる場合（他アプリから折り返し付きで貼り付けた等）
 * は {@link #stripNewlines(String)} で取り除いてから使う。</p>
 *
 * <p>正規化（大小・全半角）は呼び出し側で済ませておく。本クラスは
 * 正規化後の文字列に対して改行だけを読み飛ばす。返す位置は入力文字列の
 * インデックスであり、文字矩形（Glyph）との対応を保つ。</p>
 */
final class TextMatcher {

    /** 一致区間 [from, to)。to は最後に一致した文字の次（改行を含みうる）。 */
    record Span(int from, int to) {
    }

    private TextMatcher() {
    }

    /** 改行文字（CR/LF・Unicode 行区切り）か。 */
    static boolean isNewline(char c) {
        return TextNormalizer.isNewline(c);
    }

    /** 文字列から改行文字を取り除く（対象ワードの前処理用）。 */
    static String stripNewlines(String text) {
        return TextNormalizer.removeNewlines(text);
    }

    /**
     * {@code from} 以降で {@code word} が一致する最初の区間を返す。
     * 一致しない場合は null。テキスト中の改行は読み飛ばし、区間には含める。
     */
    static Span indexOf(String text, String word, int from) {
        if (text == null || word == null || word.isEmpty()) {
            return null;
        }
        int start = Math.max(0, from);
        for (int i = start; i < text.length(); i++) {
            if (isNewline(text.charAt(i)) || text.charAt(i) != word.charAt(0)) {
                continue;
            }
            int end = matchAt(text, i, word);
            if (end >= 0) {
                return new Span(i, end);
            }
        }
        return null;
    }

    /**
     * {@code index} の文字から {@code word} に一致するか。一致すれば最後に
     * 一致した文字の次のインデックス（exclusive）を返し、不一致なら -1。
     * テキスト中の改行は任意の位置で読み飛ばす。
     */
    static int matchAt(String text, int index, String word) {
        if (text == null || word == null || word.isEmpty() || index < 0
                || index >= text.length()) {
            return -1;
        }
        int ti = index;
        for (int wi = 0; wi < word.length(); wi++) {
            while (ti < text.length() && isNewline(text.charAt(ti))) {
                ti++;
            }
            if (ti >= text.length() || text.charAt(ti) != word.charAt(wi)) {
                return -1;
            }
            ti++;
        }
        return ti;
    }
}
