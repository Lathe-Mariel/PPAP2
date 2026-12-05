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

package com.ppap2.view;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** ユーザマニュアル（Markdown）がリソースとして同梱されることの確認（改修）。 */
class UserManualViewTest {

    @Test
    void manualIsPackagedAsMarkdownResource() throws Exception {
        String markdown = UserManualView.loadManualMarkdown();

        assertFalse(markdown.isBlank(), "マニュアルが空");
        assertTrue(markdown.contains("# PPAP2 PDF校正・レビューシステム ユーザマニュアル"),
                "タイトル見出しがない");
        assertTrue(markdown.contains("## 11. 設定"), "設定の節がない");
        assertTrue(markdown.contains("### 3.5 右側パネル群"), "画面構成の節がない");
    }
}
