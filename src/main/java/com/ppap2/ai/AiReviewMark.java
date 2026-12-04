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

/**
 * AI校正で返される赤入れ（校正記号）の種類（改修）。
 *
 * <p>AI エージェントの「校正記号で赤入れ」が ON のとき、各指摘は校正記号の
 * 種類付きで返される。ビューワは PDF を変更せず、この種類に応じた記号を
 * 表示専用オーバーレイに描く。</p>
 */
public enum AiReviewMark {

    /** 種類なし（従来の指摘。矩形＋メッセージで表示）。 */
    NONE,

    /** 削除（トル）。対象の文字をループで囲む。 */
    DELETE,

    /** 挿入（イレ）。対象位置に挿入記号（∧）と挿入する文字を描く。 */
    INSERT,

    /** 訂正（文字を変える）。対象の文字を囲み、正しい文字を添える。 */
    REPLACE,

    /** 注記。対象位置にコメントを表示する。 */
    NOTE
}
