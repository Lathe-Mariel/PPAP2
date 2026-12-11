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
 * NGワード辞書の1組（改修: NGワード辞書対応）。
 *
 * <p>辞書ファイルの1行に対応する。行頭の {@link #replacement()} が
 * 置き換え先の単語、タブの後ろの {@link #ngWord()} が使わない単語である。</p>
 *
 * @param replacement 置き換え単語（辞書ファイルの行頭）
 * @param ngWord      使わない単語（辞書ファイルのタブ以降）
 */
public record DictionaryEntry(String replacement, String ngWord) {

    public DictionaryEntry {
        replacement = replacement == null ? "" : replacement;
        ngWord = ngWord == null ? "" : ngWord;
    }
}
