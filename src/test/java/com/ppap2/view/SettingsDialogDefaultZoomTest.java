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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/** 設定ダイアログの「デフォルトズーム」入力（25〜400%）のテスト（改修）。 */
class SettingsDialogDefaultZoomTest {

    @Test
    void parsesPercentValues() {
        assertEquals(100, SettingsDialog.parseDefaultZoomPercent("100"));
        assertEquals(100, SettingsDialog.parseDefaultZoomPercent("100%"));
        assertEquals(25, SettingsDialog.parseDefaultZoomPercent(" 25 % "));
    }

    @Test
    void clampsToConfiguredRange() {
        assertEquals(25, SettingsDialog.parseDefaultZoomPercent("10"));
        assertEquals(25, SettingsDialog.parseDefaultZoomPercent("0"));
        assertEquals(25, SettingsDialog.parseDefaultZoomPercent("-50"));
        assertEquals(400, SettingsDialog.parseDefaultZoomPercent("500"));
        assertEquals(400, SettingsDialog.parseDefaultZoomPercent("1000"));
    }

    @Test
    void rejectsInvalidInput() {
        assertNull(SettingsDialog.parseDefaultZoomPercent(null));
        assertNull(SettingsDialog.parseDefaultZoomPercent(""));
        assertNull(SettingsDialog.parseDefaultZoomPercent("abc"));
        assertNull(SettingsDialog.parseDefaultZoomPercent("100.5"));
    }
}
