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

import java.util.List;

/**
 * AI校正の結果（改修）。ビューワ上に表示するだけで PDF は変更しない。
 *
 * @param items 指摘項目（ページ順・行順）
 */
public record AiReviewResult(List<AiReviewItem> items) {

    public AiReviewResult {
        items = List.copyOf(items == null ? List.of() : items);
    }

    public static AiReviewResult empty() {
        return new AiReviewResult(List.of());
    }

    public boolean isEmpty() {
        return items.isEmpty();
    }

    public int size() {
        return items.size();
    }
}
