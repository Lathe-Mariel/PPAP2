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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import javafx.geometry.Rectangle2D;

/** AI校正結果（TSV）の解析テスト（改修）。 */
class AiReviewParserTest {

    @Test
    void parsesValidLinesAndSkipsComments() throws Exception {
        String output = "# AI校正結果\n"
                + "1\t10\t20\t100\t18\t誤字があります\n"
                + "\n"
                + "2\t30\t40\t50\t12\t表記ゆれ：サーバ/サーバー\r\n";
        AiReviewResult result = AiReviewParser.parse(output, 2);

        assertEquals(2, result.size());
        AiReviewItem first = result.items().get(0);
        assertEquals(0, first.pageIndex());
        assertEquals(10, first.displayBounds().getMinX(), 1e-9);
        assertEquals(20, first.displayBounds().getMinY(), 1e-9);
        assertEquals(100, first.displayBounds().getWidth(), 1e-9);
        assertEquals(18, first.displayBounds().getHeight(), 1e-9);
        assertEquals("誤字があります", first.message());
        assertEquals(1, result.items().get(1).pageIndex());
    }

    @Test
    void mapsNormalizedImageCoordinatesToPagePoints() throws Exception {
        List<Rectangle2D> pageSizes = List.of(new Rectangle2D(0, 0, 600, 800));
        AiReviewResult result = AiReviewParser.parse(
                "1\t0.5\t0.25\t0.1\t0.05\tmsg\n", 1, pageSizes);
        AiReviewItem item = result.items().get(0);
        assertEquals(300, item.displayBounds().getMinX(), 1e-9);
        assertEquals(200, item.displayBounds().getMinY(), 1e-9);
        assertEquals(60, item.displayBounds().getWidth(), 1e-9);
        assertEquals(40, item.displayBounds().getHeight(), 1e-9);
    }

    @Test
    void keepsTabsInsideMessage() throws Exception {
        AiReviewResult result = AiReviewParser.parse(
                "1\t0\t0\t10\t10\t左\t右\n", 1);
        assertEquals("左\t右", result.items().get(0).message());
    }

    @Test
    void stripsByteOrderMark() throws Exception {
        AiReviewResult result = AiReviewParser.parse(
                "﻿1\t0\t0\t10\t10\tok\n", 1);
        assertEquals(1, result.size());
    }

    @Test
    void toleratesCodeFencesAndProseAroundTsv() throws Exception {
        String output = "校正結果です:\n"
                + "```tsv\n"
                + "1\t0\t0\t10\t10\tok\n"
                + "```\n"
                + "以上です。\n";
        AiReviewResult result = AiReviewParser.parse(output, 1);
        assertEquals(1, result.size());
        assertEquals("ok", result.items().get(0).message());
    }

    @Test
    void rejectsProseOnlyOutput() {
        assertThrows(AiReviewException.class,
                () -> AiReviewParser.parse("校正結果はありません。\n", 1));
    }

    @Test
    void emptyOutputIsEmptyResult() throws Exception {
        assertTrue(AiReviewParser.parse("", 3).isEmpty());
        assertTrue(AiReviewParser.parse(null, 3).isEmpty());
    }

    @Test
    void rejectsMalformedOutput() {
        assertThrows(AiReviewException.class,
                () -> AiReviewParser.parse("1\t0\t0\t10\t10\n", 1));
        assertThrows(AiReviewException.class,
                () -> AiReviewParser.parse("x\t0\t0\t10\t10\tmsg\n", 1));
        assertThrows(AiReviewException.class,
                () -> AiReviewParser.parse("2\t0\t0\t10\t10\tmsg\n", 1));
        assertThrows(AiReviewException.class,
                () -> AiReviewParser.parse("1\t0\t0\t-1\t10\tmsg\n", 1));
        assertThrows(AiReviewException.class,
                () -> AiReviewParser.parse("1\t0\t0\t10\t10\t\n", 1));
        assertThrows(AiReviewException.class,
                () -> AiReviewParser.parse("1\tNaN\t0\t10\t10\tmsg\n", 1));
    }

    @Test
    void parsesCorrectionMarksWhenEnabled() throws Exception {
        String output = "1\t10\t20\t100\t18\tdelete\t\n"
                + "1\t10\t50\t100\t18\treplace\tテスト・ケース\n"
                + "2\t10\t60\t100\t18\t挿入\t追記する\n"
                + "2\t0\t0\t10\t10\tnote\t確認してください\n";
        AiReviewResult result = AiReviewParser.parse(output, 2, null, true);

        assertEquals(4, result.size());
        assertEquals(AiReviewMark.DELETE, result.items().get(0).mark());
        assertEquals("", result.items().get(0).message());
        assertEquals(AiReviewMark.REPLACE, result.items().get(1).mark());
        assertEquals("テスト・ケース", result.items().get(1).message());
        assertEquals(AiReviewMark.INSERT, result.items().get(2).mark());
        assertEquals("追記する", result.items().get(2).message());
        assertEquals(AiReviewMark.NOTE, result.items().get(3).mark());
    }

    @Test
    void sixFieldLineIsPlainFindingInCorrectionMode() throws Exception {
        AiReviewResult result = AiReviewParser.parse(
                "1\t0\t0\t10\t10\tmsg\n", 1, null, true);
        assertEquals(AiReviewMark.NONE, result.items().get(0).mark());
        assertEquals("msg", result.items().get(0).message());
    }

    @Test
    void correctionModeKeepsTabsInsideText() throws Exception {
        AiReviewResult result = AiReviewParser.parse(
                "1\t0\t0\t10\t10\tnote\t左\t右\n", 1, null, true);
        assertEquals(AiReviewMark.NOTE, result.items().get(0).mark());
        assertEquals("左\t右", result.items().get(0).message());
    }

    @Test
    void rejectsUnknownCorrectionMark() {
        assertThrows(AiReviewException.class,
                () -> AiReviewParser.parse(
                        "1\t0\t0\t10\t10\tmove\tx\n", 1, null, true));
    }

    @Test
    void emptyMarkTokenIsPlainFinding() throws Exception {
        AiReviewResult result = AiReviewParser.parse(
                "1\t0\t0\t10\t10\t\tmsg\n", 1, null, true);
        assertEquals(AiReviewMark.NONE, result.items().get(0).mark());
        assertEquals("msg", result.items().get(0).message());
    }
}
