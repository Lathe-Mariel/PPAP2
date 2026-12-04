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

import org.junit.jupiter.api.Test;

import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;

/**
 * アイコンの白い背景を透明化する処理（{@link MainView#removeWhiteBackground}・改修）のテスト。
 */
class MainViewIconBackgroundTest {

    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLACK = 0xFF000000;

    @Test
    void removesBorderConnectedWhiteButKeepsEnclosedWhite() {
        // 外周の白・黒い輪郭・輪郭に囲まれた白（ペンギンのおなか相当）
        WritableImage source = new WritableImage(5, 5);
        PixelWriter writer = source.getPixelWriter();
        for (int y = 0; y < 5; y++) {
            for (int x = 0; x < 5; x++) {
                boolean ring = (x >= 1 && x <= 3 && y >= 1 && y <= 3)
                        && !(x == 2 && y == 2);
                writer.setArgb(x, y, ring ? BLACK : WHITE);
            }
        }

        Image result = MainView.removeWhiteBackground(source);
        PixelReader reader = result.getPixelReader();

        assertEquals(0, reader.getArgb(0, 0) >>> 24, "外周につながる白は透明");
        assertEquals(0, reader.getArgb(4, 0) >>> 24, "外周につながる白は透明");
        assertEquals(255, reader.getArgb(1, 1) >>> 24, "黒い輪郭は残る");
        assertEquals(255, reader.getArgb(2, 2) >>> 24, "輪郭に囲まれた白は残る");
        assertEquals(WHITE, reader.getArgb(2, 2), "囲まれた白の色は変わらない");
    }

    @Test
    void keepsImageWithoutWhiteBorderUntouched() {
        WritableImage source = new WritableImage(2, 2);
        PixelWriter writer = source.getPixelWriter();
        writer.setArgb(0, 0, BLACK);
        writer.setArgb(1, 0, BLACK);
        writer.setArgb(0, 1, BLACK);
        writer.setArgb(1, 1, BLACK);

        Image result = MainView.removeWhiteBackground(source);
        PixelReader reader = result.getPixelReader();
        assertEquals(BLACK, reader.getArgb(0, 0));
        assertEquals(BLACK, reader.getArgb(1, 1));
    }
}
