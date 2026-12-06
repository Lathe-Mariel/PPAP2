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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentIcon;
import com.ppap2.model.CommentStatus;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.LineEnding;
import com.ppap2.model.StrikeoutAnnotation;
import com.ppap2.model.TextMemoAnnotation;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * コンテキストメニュー「プロパティ」の表示内容（改修）を検証する。
 * UI を構築せず、{@link PropertiesDialog#rows} のラベルと値を確認する。
 */
class PropertiesDialogTest {

    @Test
    void strikeoutRowsContainCommonAndTypeSpecificProperties() {
        StrikeoutAnnotation strikeout = new StrikeoutAnnotation(null,
                Color.rgb(250, 50, 55), 1f, 1.0,
                List.of(new Rectangle2D(100, 200, 80, 12)));
        strikeout.initAuthor("校正者A");
        strikeout.initPopupNote("取消しの理由");

        List<String[]> rows = PropertiesDialog.rows(strikeout, null);

        assertEquals("取消線", valueOf(rows, "種類"));
        assertEquals("StrikeOut", valueOf(rows, "PDF種別"));
        assertEquals("校正者A", valueOf(rows, "作成者"));
        assertEquals("x=100.0, y=200.0 pt", valueOf(rows, "位置"));
        assertEquals("80.0 × 12.0 pt", valueOf(rows, "サイズ"));
        assertEquals("#FA3237", valueOf(rows, "色"));
        assertEquals("取消しの理由", valueOf(rows, "ポップアップノート"));
        assertEquals("1行", valueOf(rows, "行数"));
        assertEquals("1.0pt", valueOf(rows, "線幅"));
        assertEquals("100%", valueOf(rows, "不透明度"));
    }

    @Test
    void commentRowsShowIconType() {
        CommentAnnotation comment = new CommentAnnotation(
                new Rectangle2D(72, 700, 22, 22), "本文", "編集者",
                LocalDateTime.of(2026, 1, 15, 10, 30), CommentStatus.OPEN,
                Color.rgb(220, 40, 40), CommentIcon.NOTE);

        List<String[]> rows = PropertiesDialog.rows(comment, null);

        assertEquals("コメント", valueOf(rows, "種類"));
        assertEquals("Text", valueOf(rows, "PDF種別"));
        assertEquals("ノート", valueOf(rows, "アイコン"),
                "Acrobat の「アイコン」プロパティに合わせた種別名を表示する");
        assertEquals("本文", valueOf(rows, "本文"));
    }

    @Test
    void highlightShowsOpacityWithColor() {
        HighlightAnnotation highlight = new HighlightAnnotation(
                List.of(new Rectangle2D(100, 200, 200, 12),
                        new Rectangle2D(100, 186, 150, 12)),
                HighlightAnnotation.YELLOW);

        List<String[]> rows = PropertiesDialog.rows(highlight, null);

        assertEquals("ハイライト", valueOf(rows, "種類"));
        assertEquals("2行", valueOf(rows, "行数"));
        assertEquals("40%", valueOf(rows, "不透明度"));
        assertTrue(valueOf(rows, "色").startsWith("#FFDF00"),
                "ハイライト色は不透明度付きの16進色で表示される");
    }

    @Test
    void textMemoAndLineRowsIncludeStyleProperties() {
        TextMemoAnnotation memo = new TextMemoAnnotation(
                new Rectangle2D(100, 300, 120, 30), "本文", Color.rgb(30, 90, 220),
                TextMemoAnnotation.FONT_MINCHO, 14);
        List<String[]> memoRows = PropertiesDialog.rows(memo, null);
        assertEquals("テキスト", valueOf(memoRows, "種類"));
        assertEquals("本文", valueOf(memoRows, "本文"));
        assertEquals("明朝", valueOf(memoRows, "フォント"));
        assertEquals("14.0pt", valueOf(memoRows, "フォントサイズ"));
        assertEquals("0°", valueOf(memoRows, "回転"));

        LineAnnotation line = new LineAnnotation(null, new Point2D(10, 20),
                new Point2D(110, 120), Color.rgb(220, 40, 40), 2f,
                LineEnding.NONE, LineEnding.CLOSED_ARROW);
        List<String[]> lineRows = PropertiesDialog.rows(line, null);
        assertEquals("矢印", valueOf(lineRows, "種類"));
        assertEquals("x=10.0, y=20.0 pt", valueOf(lineRows, "始点"));
        assertEquals("閉じた矢印", valueOf(lineRows, "終点の線端"));
        assertEquals("2.0pt", valueOf(lineRows, "線幅"));
    }

    private static String valueOf(List<String[]> rows, String label) {
        for (String[] row : rows) {
            if (row[0].equals(label)) {
                return row[1];
            }
        }
        throw new AssertionError("プロパティ行が見つからない: " + label);
    }
}
