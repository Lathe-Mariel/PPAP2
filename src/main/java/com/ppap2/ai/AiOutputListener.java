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
 * AIエージェントの出力を1行ずつ受け取るリスナー（改修）。
 * 呼び出しはエージェントの stdout/stderr を読むスレッドで行われる。
 */
@FunctionalInterface
public interface AiOutputListener {

    /**
     * @param standardError 標準エラー出力なら true
     * @param line          改行を除いた1行
     */
    void onOutput(boolean standardError, String line);
}
