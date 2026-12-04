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
 * AI校正に使う AI エージェントの設定（改修）。
 *
 * @param name            設定ダイアログのコンボボックスに表示する名前
 * @param command         起動コード（{@code {pdf}} を開いている PDF のパスに置換する）
 * @param sendAsImages    PDF をページ画像に変換して渡すか（改修）
 * @param correctionMarks 校正記号（赤入れ）で指摘させるか（改修）
 */
public record AiAgent(String name, String command, boolean sendAsImages,
        boolean correctionMarks) {

    public AiAgent {
        name = name == null ? "" : name.strip();
        command = command == null ? "" : command.strip();
    }

    /** 画像も校正記号も使わない従来の設定。 */
    public AiAgent(String name, String command) {
        this(name, command, false, false);
    }

    /** 校正記号を使わない設定。 */
    public AiAgent(String name, String command, boolean sendAsImages) {
        this(name, command, sendAsImages, false);
    }

    /** 名前と起動コードがそろっているか。 */
    public boolean isConfigured() {
        return !name.isEmpty() && !command.isEmpty();
    }
}
