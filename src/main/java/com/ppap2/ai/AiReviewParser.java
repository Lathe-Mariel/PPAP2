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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javafx.geometry.Rectangle2D;

/**
 * AIエージェントの標準出力（TSV）を {@link AiReviewResult} へ変換する（改修）。
 *
 * <p>形式（UTF-8、1行1件、空行と {@code #} 始まりの行は無視）:</p>
 * <pre>
 * page&lt;TAB&gt;x&lt;TAB&gt;y&lt;TAB&gt;width&lt;TAB&gt;height&lt;TAB&gt;message
 * </pre>
 *
 * <p>{@code page} は1始まり。{@code x, y, width, height} は表示空間の座標
 * （表示ページの左上原点、ページ回転適用後、100%時のポイント）。ビューワに
 * 表示されるページ画像と同じ座標系で、{@code y} は下向き。</p>
 *
 * <p>「校正記号で赤入れ」が ON のエージェントでは、7項目の形式も受け付ける（改修）:</p>
 * <pre>
 * page&lt;TAB&gt;x&lt;TAB&gt;y&lt;TAB&gt;width&lt;TAB&gt;height&lt;TAB&gt;mark&lt;TAB&gt;text
 * </pre>
 * <p>{@code mark} は {@code delete} / {@code insert} / {@code replace} /
 * {@code note}（日本語の「削除」「挿入」「訂正」等も可）。6項目の行は
 * 種類なしの指摘として扱う。</p>
 */
public final class AiReviewParser {

    private AiReviewParser() {
    }

    /**
     * @param output   AIエージェントの標準出力
     * @param pageCount 開いている PDF のページ数（1始まりのページ番号の検証用）
     * @throws AiReviewException 形式が不正な場合
     */
    public static AiReviewResult parse(String output, int pageCount) throws AiReviewException {
        return parse(output, pageCount, null);
    }

    /**
     * 画像モード用。座標はページ画像内の正規化座標（0.0〜1.0）として受け取り、
     * {@code pageSizes} の表示サイズを掛けて表示ポイントへ変換する。
     *
     * @param output    AIエージェントの標準出力
     * @param pageCount 開いている PDF のページ数
     * @param pageSizes 各ページの表示サイズ（画像モードのみ。テキストモードは null）
     * @throws AiReviewException 形式が不正な場合
     */
    public static AiReviewResult parse(String output, int pageCount,
            List<Rectangle2D> pageSizes) throws AiReviewException {
        return parse(output, pageCount, pageSizes, false);
    }

    /**
     * 校正記号（赤入れ）を受け付けるか指定して解析する（改修）。
     *
     * @param output           AIエージェントの標準出力
     * @param pageCount        開いている PDF のページ数
     * @param pageSizes        各ページの表示サイズ（画像モードのみ。テキストモードは null）
     * @param correctionMarks  「校正記号で赤入れ」が ON のエージェントか。
     *                         7項目（page, x, y, width, height, mark, text）を
     *                         校正記号として受け付ける
     */
    public static AiReviewResult parse(String output, int pageCount,
            List<Rectangle2D> pageSizes, boolean correctionMarks) throws AiReviewException {
        List<AiReviewItem> items = new ArrayList<>();
        if (output == null || output.isBlank()) {
            return new AiReviewResult(items);
        }
        String text = output.startsWith("﻿") ? output.substring(1) : output;
        String[] lines = text.split("\r?\n", -1);
        boolean sawProse = false;
        for (int i = 0; i < lines.length; i++) {
            String rawLine = lines[i];
            String line = rawLine.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            // Claude Code 等が Markdown のコードフェンスを付けた場合は無視する
            if (line.startsWith("```")) {
                continue;
            }
            int lineNumber = i + 1;
            if (countTabs(rawLine) < 5) {
                // TSV ではない説明文・前置き・後書きは無視する（改修）
                sawProse = true;
                continue;
            }
            String[] fields = correctionMarks
                    ? rawLine.split("\t", 7) : rawLine.split("\t", 6);
            if (fields.length < 6) {
                throw formatError(lineNumber,
                        "タブ区切りの6項目（page, x, y, width, height, message）が必要です");
            }
            int page;
            double x;
            double y;
            double width;
            double height;
            try {
                page = Integer.parseInt(fields[0].strip());
                x = Double.parseDouble(fields[1].strip());
                y = Double.parseDouble(fields[2].strip());
                width = Double.parseDouble(fields[3].strip());
                height = Double.parseDouble(fields[4].strip());
            } catch (NumberFormatException e) {
                throw formatError(lineNumber, "数値の解析に失敗しました");
            }
            if (page < 1 || page > pageCount) {
                throw formatError(lineNumber,
                        "ページ番号が範囲外です（1〜" + pageCount + "）: " + page);
            }
            if (!Double.isFinite(x) || !Double.isFinite(y)
                    || !Double.isFinite(width) || !Double.isFinite(height)
                    || width < 0 || height < 0) {
                throw formatError(lineNumber, "座標・サイズが不正です");
            }
            // 7項目目があれば校正記号（赤入れ）として扱う（改修）
            AiReviewMark mark = AiReviewMark.NONE;
            String message;
            if (correctionMarks && fields.length >= 7) {
                String markToken = fields[5].strip();
                mark = markToken.isEmpty()
                        ? AiReviewMark.NONE : parseMark(markToken, lineNumber);
                message = fields[6].strip();
            } else {
                message = fields[5].strip();
            }
            // 削除は追加する文字を持たないため、メッセージ無しを許可する
            if (message.isEmpty() && mark != AiReviewMark.DELETE) {
                throw formatError(lineNumber, "指摘内容が空です");
            }
            items.add(new AiReviewItem(page - 1,
                    mapBounds(page - 1, x, y, width, height, pageSizes), message, mark));
        }
        if (items.isEmpty() && sawProse) {
            throw new AiReviewException(
                    "AI校正の結果に TSV 形式の行が見つかりませんでした。"
                    + "AIエージェントの出力形式を確認してください。");
        }
        return new AiReviewResult(items);
    }

    /** 校正記号の種類を解析する（英語・日本語の別名を受け付ける・改修）。 */
    private static AiReviewMark parseMark(String token, int lineNumber)
            throws AiReviewException {
        return switch (token.toLowerCase(Locale.ROOT)) {
            case "delete", "削除", "トル", "toru" -> AiReviewMark.DELETE;
            case "insert", "挿入", "イレ", "ire" -> AiReviewMark.INSERT;
            case "replace", "訂正", "修正", "置換", "change" -> AiReviewMark.REPLACE;
            case "note", "comment", "コメント", "注記" -> AiReviewMark.NOTE;
            default -> throw formatError(lineNumber,
                    "校正記号の種類が不正です（delete/insert/replace/note）: " + token);
        };
    }

    /** 画像モードの正規化座標をページ表示座標へ変換する。 */
    private static Rectangle2D mapBounds(int pageIndex, double x, double y,
            double width, double height, List<Rectangle2D> pageSizes) {
        if (pageSizes == null || pageIndex < 0 || pageIndex >= pageSizes.size()) {
            return new Rectangle2D(x, y, width, height);
        }
        Rectangle2D size = pageSizes.get(pageIndex);
        double nx = clamp01(x);
        double ny = clamp01(y);
        double nw = Math.min(clamp01(width), 1.0 - nx);
        double nh = Math.min(clamp01(height), 1.0 - ny);
        return new Rectangle2D(nx * size.getWidth(), ny * size.getHeight(),
                nw * size.getWidth(), nh * size.getHeight());
    }

    private static double clamp01(double value) {
        if (!Double.isFinite(value)) {
            return 0;
        }
        return Math.max(0, Math.min(1, value));
    }

    private static int countTabs(String line) {
        int count = 0;
        for (int i = 0; i < line.length(); i++) {
            if (line.charAt(i) == '\t') {
                count++;
            }
        }
        return count;
    }

    private static AiReviewException formatError(int lineNumber, String detail) {
        return new AiReviewException(
                "AI校正の結果を解析できませんでした（" + lineNumber + "行目: " + detail + "）。");
    }
}
