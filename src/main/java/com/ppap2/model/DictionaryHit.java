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

import java.util.List;

/**
 * 辞書検索で検出されたNG単語（改修: NGワード辞書対応）。
 *
 * <p>NG単語1語につき1件。検出順（PDFの先頭ページ・先頭位置から）に並べる。
 * 置き換え単語は {@link #replacement()} で取得する。{@link #occurrences()} は
 * PDFビューワのハイライト用に、一致箇所を表示空間の矩形付きで保持する。</p>
 *
 * @param entry       辞書の1組
 * @param occurrences 一致箇所（ページ順・位置順）
 */
public record DictionaryHit(DictionaryEntry entry, List<SearchHit> occurrences) {

    public DictionaryHit {
        if (entry == null) {
            throw new IllegalArgumentException("entry must not be null");
        }
        occurrences = occurrences == null ? List.of() : List.copyOf(occurrences);
    }

    /** PDF全体での出現回数。 */
    public int count() {
        return occurrences.size();
    }

    /** 最初に出現したページ（0始まり・出現なしは -1）。 */
    public int firstPageIndex() {
        return occurrences.isEmpty() ? -1 : occurrences.get(0).getPageIndex();
    }

    /** 使わない単語（検索対象リストの1行目）。 */
    public String ngWord() {
        return entry.ngWord();
    }

    /** 置き換え単語（検索対象リストの2行目）。 */
    public String replacement() {
        return entry.replacement();
    }
}
