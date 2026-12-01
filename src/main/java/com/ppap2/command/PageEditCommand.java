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

package com.ppap2.command;

/**
 * ページ構造を変更するコマンドのマーカー（仕様21: 挿入/削除/回転/複製/並べ替え/結合/分割/他PDF挿入）。
 *
 * <p>MainViewModel がコマンド実行後にページ数・サムネイル・レイアウトの
 * 再構築を行うための判別に使用する。</p>
 */
public interface PageEditCommand extends UndoableCommand {
}
