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

package com.ppap2.viewmodel;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * AI校正ターミナルの表示設定（{@link AiTerminalSession#isTerminalVisible()}・改修）のテスト。
 */
class AiTerminalSessionTest {

    @Test
    void terminalIsVisibleByDefault() {
        AiTerminalSession session = new AiTerminalSession("agent", "copilot", false);
        assertTrue(session.isTerminalVisible());
    }

    @Test
    void terminalVisibilityCanBeTurnedOff() {
        AiTerminalSession session = new AiTerminalSession("agent", "copilot", false, false);
        assertFalse(session.isTerminalVisible());
    }
}
