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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 青文字テキストボックスの件数（改修）を検証する。
 * 文字色の色相が色相1〜色相2の範囲内にあるテキストボックスのみ数える。
 */
class BlueTextCountTest {

    /** 既定の色相範囲（青 240° を中心とする）。 */
    private static final double HUE_1 = 200;
    private static final double HUE_2 = 280;

    @TempDir
    Path tempDir;

    @Test
    void countsOnlyTextMemosWhoseHueIsInRange() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("blue.pdf"), 2);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(source)) {
            addMemo(doc.getPage(0), Color.rgb(0, 0, 255));      // 青（240°）範囲内
            addMemo(doc.getPage(0), Color.hsb(210, 1.0, 1.0));  // 範囲内
            addMemo(doc.getPage(1), Color.hsb(270, 1.0, 1.0));  // 範囲内
            addMemo(doc.getPage(1), Color.rgb(0, 255, 255));   // シアン（180°）範囲外
            addMemo(doc.getPage(1), Color.rgb(255, 0, 0));     // 赤（0°）範囲外
            addMemo(doc.getPage(1), Color.rgb(0, 0, 0));       // 無彩色（色相なし）範囲外
            // テキストボックス以外は対象外
            doc.getPage(0).getAnnotations().add(new SquareAnnotation(
                    new Rectangle2D(10, 10, 20, 20), Color.rgb(0, 0, 255), 1f));

            assertEquals(3, MainViewModel.countTextMemosInHueRange(doc, HUE_1, HUE_2));
        }
    }

    @Test
    void rangeIsIndependentOfSliderOrder() {
        // 色相1・色相2 の指定順が逆でも同じ範囲として扱う
        assertTrue(MainViewModel.isHueWithinRange(Color.rgb(0, 0, 255), 280, 200));
        assertTrue(MainViewModel.isHueWithinRange(Color.hsb(210, 1.0, 1.0), 280, 200));
        assertFalse(MainViewModel.isHueWithinRange(Color.rgb(0, 255, 255), 280, 200));
    }

    @Test
    void grayscaleHasNoHueAndIsExcluded() {
        assertFalse(MainViewModel.isHueWithinRange(Color.rgb(0, 0, 0), 0, 359));
        assertFalse(MainViewModel.isHueWithinRange(Color.rgb(255, 255, 255), 0, 359));
        assertFalse(MainViewModel.isHueWithinRange(Color.rgb(128, 128, 128), 0, 359));
    }

    @Test
    void nullDocumentCountsAsZero() {
        assertEquals(0, MainViewModel.countTextMemosInHueRange(null, HUE_1, HUE_2));
    }

    private static void addMemo(PdfPage page, Color color) {
        page.getAnnotations().add(new TextMemoAnnotation(
                new Rectangle2D(72, 700, 100, 30), "テキスト", color,
                TextMemoAnnotation.FONT_GOTHIC, 12));
    }
}
