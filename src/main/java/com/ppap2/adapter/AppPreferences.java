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

package com.ppap2.adapter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.prefs.Preferences;

import com.ppap2.ai.AiAgent;
import com.ppap2.model.CommentIcon;
import com.ppap2.model.LineEnding;

import javafx.scene.paint.Color;

/**
 * アプリケーション設定（最近のファイル・ペン/ハイライト/図形設定・作成者名・
 * スプラッシュ表示・ウィンドウサイズ・右サイドパネル表示・コンテキストメニューの
 * プロパティ表示）の永続化。
 * java.util.prefs.Preferences（Windowsレジストリ）を利用する。
 *
 * <p>リンタワードは仕様上セッション内のみで扱い、永続化しない。</p>
 */
public final class AppPreferences {

    private static final Preferences PREFS = Preferences.userNodeForPackage(AppPreferences.class);
    private static final String KEY_RECENT = "recent.file.";
    private static final String KEY_RECENT_COUNT = "recent.count";
    private static final String KEY_PEN_COLOR = "pen.color.";
    private static final String KEY_PEN_WIDTH = "pen.width.";
    private static final String KEY_PEN_OPACITY = "pen.opacity.";
    private static final String KEY_HIGHLIGHT_COLOR = "highlight.color.";
    private static final String KEY_HIGHLIGHT_OPACITY = "highlight.opacity.";
    private static final String KEY_SHAPE_COLOR = "shape.color.";
    private static final String KEY_SHAPE_WIDTH = "shape.width.";
    private static final String KEY_SHAPE_START_ENDING = "shape.startEnding.";
    private static final String KEY_SHAPE_END_ENDING = "shape.endEnding.";
    private static final String KEY_SHOW_SPLASH = "splash.show";
    private static final String KEY_AUTHOR = "author.name";
    /** 新規コメントの既定色（改修）。 */
    private static final String KEY_COMMENT_COLOR = "comment.color";
    /** 新規コメントの既定アイコン種別（改修・Acrobat 互換）。 */
    private static final String KEY_COMMENT_ICON = "comment.icon";
    /** ページ選択・ズームのフローティングパネルを常時表示するか（改修）。 */
    private static final String KEY_ALWAYS_SHOW_PAGE_PANEL = "pagePanel.alwaysShow";
    /** コンテキストメニューに「プロパティ」を表示するか（改修）。 */
    private static final String KEY_CONTEXT_MENU_PROPERTIES = "contextMenu.properties";
    /** アプリ全体のUI基準文字サイズ（px・改修）。 */
    private static final String KEY_UI_FONT_SIZE = "ui.fontSize";
    /** 見開き表示で1ページ目（開始ページ）を左側に配置するか（改修）。 */
    private static final String KEY_FIRST_PAGE_ON_LEFT = "view.firstPageOnLeft";
    /** Link annotation を非表示にするか（改修）。 */
    private static final String KEY_HIDE_LINK_ANNOTATIONS = "view.hideLinkAnnotations";
    /** アプリケーション起動時（PDFを開いたとき）の既定ズーム倍率（改修）。 */
    private static final String KEY_DEFAULT_ZOOM = "view.defaultZoom";
    /** 参照オーバレイの透過ウィンドウの背景色（改修）。 */
    private static final String KEY_REFERENCE_OVERLAY_COLOR = "referenceOverlay.color";
    /** 参照オーバレイのウィンドウ色の既定値（改修）。 */
    public static final Color DEFAULT_REFERENCE_OVERLAY_COLOR = Color.web("#8066cc");
    /** 既定ズーム倍率の範囲（25%〜400%）。 */
    public static final double MIN_DEFAULT_ZOOM = 0.25;
    public static final double MAX_DEFAULT_ZOOM = 4.0;
    /** 既定ズーム倍率の初期値（100%）。 */
    public static final double DEFAULT_ZOOM = 1.0;
    private static final String KEY_WINDOW_WIDTH = "window.width";
    private static final String KEY_WINDOW_HEIGHT = "window.height";
    /** PDF表示領域と右サイドパネルの分割位置（PDF表示側の比率・改修）。 */
    private static final String KEY_MAIN_DIVIDER = "layout.mainDivider";
    private static final String KEY_SHOW_SEARCH_PANEL = "panel.search.visible";
    private static final String KEY_SHOW_WORK_LIST = "panel.workList.visible";
    private static final String KEY_SHOW_REDLINE_LIST = "panel.redlineList.visible";
    /** 赤入れ一覧の絞り込みと PDF ビューワの表示を連動するか（改修）。 */
    private static final String KEY_REDLINE_VIEW_LINK = "panel.redlineViewLink";
    /** 右サイドパネル内の各パネルの高さ比率（改修）。 */
    private static final String KEY_RIGHT_PANEL_WEIGHT = "panel.weight.";
    private static final String KEY_MEMO_FONT = "memo.font";
    private static final String KEY_MEMO_FONT_SIZE = "memo.fontSize";
    private static final String KEY_MEMO_LINE_SPACING = "memo.lineSpacing";
    /** 青色テキストボックス判定の色相範囲（色相1・色相2・改修）。 */
    private static final String KEY_BLUE_HUE_1 = "text.blue.hue1";
    private static final String KEY_BLUE_HUE_2 = "text.blue.hue2";
    /** 青色判定範囲の既定値（色相・度）。青（240°）を中心にした範囲（改修）。 */
    private static final double DEFAULT_BLUE_HUE_1 = 200;
    private static final double DEFAULT_BLUE_HUE_2 = 280;
    /** AI校正の AI エージェント設定（改修）。 */
    private static final String KEY_AI_AGENT_COUNT = "ai.agent.count";
    private static final String KEY_AI_AGENT_NAME = "ai.agent.name.";
    private static final String KEY_AI_AGENT_COMMAND = "ai.agent.command.";
    /** PDF を画像化して渡すか（改修）。 */
    private static final String KEY_AI_AGENT_IMAGES = "ai.agent.images.";
    /** 校正記号（赤入れ）で指摘させるか（改修）。 */
    private static final String KEY_AI_AGENT_MARKS = "ai.agent.marks.";
    private static final String KEY_AI_AGENT_SELECTED = "ai.agent.selected";
    /** AI校正のプロンプトへ追加する利用者の指示（改修）。 */
    private static final String KEY_AI_PROMPT = "ai.prompt";
    /** AI校正の実行中にターミナルを表示するか（改修）。 */
    private static final String KEY_AI_TERMINAL_SHOW = "ai.terminal.show";
    /** 登録できる AI エージェントの上限（異常データ対策）。 */
    private static final int MAX_AI_AGENTS = 50;
    private static final int MAX_RECENT = 10;

    private AppPreferences() {
    }

    /** 最近開いたファイル一覧（新しい順、存在するファイルのみ）。 */
    public static List<Path> loadRecentFiles() {
        int count = PREFS.getInt(KEY_RECENT_COUNT, 0);
        List<Path> result = new ArrayList<>();
        for (int i = 0; i < count && result.size() < MAX_RECENT; i++) {
            String value = PREFS.get(KEY_RECENT + i, null);
            if (value == null) {
                continue;
            }
            try {
                Path p = Path.of(value);
                if (Files.exists(p)) {
                    result.add(p);
                }
            } catch (Exception ignore) {
                // 不正なパスは読み飛ばす
            }
        }
        return result;
    }

    /** 最近開いたファイルの先頭に追加する。 */
    public static void addRecentFile(Path file) {
        Path abs = file.toAbsolutePath().normalize();
        List<Path> current = new ArrayList<>(loadRecentFiles());
        current.remove(abs);
        current.add(0, abs);
        saveRecentList(current);
    }

    /** 最近開いたファイルから削除する（ファイル消滅時に呼び出し）。 */
    public static void removeRecentFile(Path file) {
        Path abs = file.toAbsolutePath().normalize();
        List<Path> current = new ArrayList<>(loadRecentFiles());
        if (current.remove(abs)) {
            saveRecentList(current);
        }
    }

    private static void saveRecentList(List<Path> files) {
        List<Path> trimmed = files.size() > MAX_RECENT
                ? new ArrayList<>(files.subList(0, MAX_RECENT))
                : files;
        for (int i = 0; i < MAX_RECENT; i++) {
            PREFS.remove(KEY_RECENT + i);
        }
        for (int i = 0; i < trimmed.size(); i++) {
            PREFS.put(KEY_RECENT + i, trimmed.get(i).toString());
        }
        PREFS.putInt(KEY_RECENT_COUNT, trimmed.size());
    }

    // ---------------------------------------------------------- ペン設定

    /** ペン設定を保存する（index は 0 起動: ペン1=0, ペン2=1, ペン3=2）。 */
    public static void savePenSettings(int index, Color color, double width,
            double opacity) {
        int rgb = ((int) Math.round(color.getRed() * 255) << 16)
                | ((int) Math.round(color.getGreen() * 255) << 8)
                | (int) Math.round(color.getBlue() * 255);
        PREFS.putInt(KEY_PEN_COLOR + index, rgb);
        PREFS.putDouble(KEY_PEN_WIDTH + index, width);
        PREFS.putDouble(KEY_PEN_OPACITY + index, opacity);
    }

    /** 保存されたペンの色。未設定なら fallback。 */
    public static Color loadPenColor(int index, Color fallback) {
        int rgb = PREFS.getInt(KEY_PEN_COLOR + index, -1);
        if (rgb < 0) {
            return fallback;
        }
        return Color.rgb((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
    }

    /** 保存されたペンの線幅。未設定なら fallback。 */
    public static double loadPenWidth(int index, double fallback) {
        return PREFS.getDouble(KEY_PEN_WIDTH + index, fallback);
    }

    /** 保存されたペンの不透明度。未設定なら fallback。 */
    public static double loadPenOpacity(int index, double fallback) {
        return PREFS.getDouble(KEY_PEN_OPACITY + index, fallback);
    }

    // ---------------------------------------------------- ハイライト設定

    /** ハイライト設定を保存する（index は 0 起動: ハイライト1=0, ハイライト2=1, ハイライト3=2）。 */
    public static void saveHighlightSettings(int index, Color color, double opacity) {
        int rgb = ((int) Math.round(color.getRed() * 255) << 16)
                | ((int) Math.round(color.getGreen() * 255) << 8)
                | (int) Math.round(color.getBlue() * 255);
        PREFS.putInt(KEY_HIGHLIGHT_COLOR + index, rgb);
        PREFS.putDouble(KEY_HIGHLIGHT_OPACITY + index, opacity);
    }

    /** 保存されたハイライトの色。未設定なら fallback。 */
    public static Color loadHighlightColor(int index, Color fallback) {
        int rgb = PREFS.getInt(KEY_HIGHLIGHT_COLOR + index, -1);
        if (rgb < 0) {
            return fallback;
        }
        return Color.rgb((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
    }

    /** 保存されたハイライトの透明度。未設定なら fallback。 */
    public static double loadHighlightOpacity(int index, double fallback) {
        return PREFS.getDouble(KEY_HIGHLIGHT_OPACITY + index, fallback);
    }

    // -------------------------------------------------------- 図形設定

    /** 図形設定を保存する（index は 0 起動: 直線=0, 四角=1, 円=2, 矢印=3）。 */
    public static void saveShapeSettings(int index, Color color, double width) {
        int rgb = ((int) Math.round(color.getRed() * 255) << 16)
                | ((int) Math.round(color.getGreen() * 255) << 8)
                | (int) Math.round(color.getBlue() * 255);
        PREFS.putInt(KEY_SHAPE_COLOR + index, rgb);
        PREFS.putDouble(KEY_SHAPE_WIDTH + index, width);
    }

    /** 保存された図形の色。未設定なら fallback。 */
    public static Color loadShapeColor(int index, Color fallback) {
        int rgb = PREFS.getInt(KEY_SHAPE_COLOR + index, -1);
        if (rgb < 0) {
            return fallback;
        }
        return Color.rgb((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
    }

    /** 保存された図形の線幅。未設定なら fallback。 */
    public static double loadShapeWidth(int index, double fallback) {
        return PREFS.getDouble(KEY_SHAPE_WIDTH + index, fallback);
    }

    /** 保存された矢印の始点エンディング。未設定・不正なら fallback。 */
    public static LineEnding loadShapeStartEnding(int index, LineEnding fallback) {
        return LineEnding.ofPreference(
                PREFS.get(KEY_SHAPE_START_ENDING + index, null), fallback);
    }

    /** 保存された矢印の終点エンディング。未設定・不正なら fallback。 */
    public static LineEnding loadShapeEndEnding(int index, LineEnding fallback) {
        return LineEnding.ofPreference(
                PREFS.get(KEY_SHAPE_END_ENDING + index, null), fallback);
    }

    /** 矢印の始点・終点エンディングを永続化する。 */
    public static void saveShapeEndings(int index, LineEnding start, LineEnding end) {
        PREFS.put(KEY_SHAPE_START_ENDING + index,
                (start == null ? LineEnding.NONE : start).name());
        PREFS.put(KEY_SHAPE_END_ENDING + index,
                (end == null ? LineEnding.NONE : end).name());
    }

    // -------------------------------------------------------- テキストメモ設定

    /** テキストメモの既定フォント（外観名）。未設定・空なら fallback。 */
    public static String loadMemoFontFamily(String fallback) {
        String family = PREFS.get(KEY_MEMO_FONT, null);
        return family == null || family.isBlank() ? fallback : family;
    }

    /** テキストメモの既定フォントサイズ（pt）。未設定なら fallback。 */
    public static double loadMemoFontSize(double fallback) {
        return PREFS.getDouble(KEY_MEMO_FONT_SIZE, fallback);
    }

    /** テキストメモの既定行間（倍率）。未設定なら fallback。 */
    public static double loadMemoLineSpacing(double fallback) {
        return PREFS.getDouble(KEY_MEMO_LINE_SPACING, fallback);
    }

    /** テキストメモの既定設定（フォント・サイズ・行間）を永続化する。 */
    public static void saveMemoSettings(String fontFamily, double fontSize,
            double lineSpacing) {
        if (fontFamily != null && !fontFamily.isBlank()) {
            PREFS.put(KEY_MEMO_FONT, fontFamily);
        }
        PREFS.putDouble(KEY_MEMO_FONT_SIZE, fontSize);
        PREFS.putDouble(KEY_MEMO_LINE_SPACING, lineSpacing);
    }

    // ------------------------------------------ 青色テキストボックス判定範囲

    /** 青色テキストボックス判定の色相1（度・改修）。 */
    public static double loadBlueTextHue1() {
        return normalizeHue(PREFS.getDouble(KEY_BLUE_HUE_1, DEFAULT_BLUE_HUE_1));
    }

    /** 青色テキストボックス判定の色相2（度・改修）。 */
    public static double loadBlueTextHue2() {
        return normalizeHue(PREFS.getDouble(KEY_BLUE_HUE_2, DEFAULT_BLUE_HUE_2));
    }

    /** 青色テキストボックス判定の色相範囲を永続化する（改修）。 */
    public static void saveBlueTextHueRange(double hue1, double hue2) {
        PREFS.putDouble(KEY_BLUE_HUE_1, normalizeHue(hue1));
        PREFS.putDouble(KEY_BLUE_HUE_2, normalizeHue(hue2));
    }

    /** 色相を 0〜360 の範囲へ正規化する（360 は 0・改修）。 */
    private static double normalizeHue(double hue) {
        double normalized = hue % 360.0;
        return normalized < 0 ? normalized + 360.0 : normalized;
    }

    // --------------------------------------------------- AI校正エージェント

    /**
     * 登録されている AI エージェント一覧（改修）。名前が空の項目は読み飛ばす。
     * 同じ名前が重複している場合は最初の1件だけを返す。
     */
    public static List<AiAgent> loadAiAgents() {
        int count = Math.max(0, Math.min(MAX_AI_AGENTS,
                PREFS.getInt(KEY_AI_AGENT_COUNT, 0)));
        List<AiAgent> agents = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String name = PREFS.get(KEY_AI_AGENT_NAME + i, null);
            if (name == null || name.isBlank()) {
                continue;
            }
            String trimmed = name.strip();
            if (names.contains(trimmed)) {
                continue;
            }
            names.add(trimmed);
            agents.add(new AiAgent(trimmed,
                    PREFS.get(KEY_AI_AGENT_COMMAND + i, ""),
                    PREFS.getBoolean(KEY_AI_AGENT_IMAGES + i, false),
                    PREFS.getBoolean(KEY_AI_AGENT_MARKS + i, false)));
        }
        return agents;
    }

    /** AI エージェントの一覧を保存する（名前が空の項目は保存しない・改修）。 */
    public static void saveAiAgents(List<AiAgent> agents) {
        for (int i = 0; i < MAX_AI_AGENTS; i++) {
            PREFS.remove(KEY_AI_AGENT_NAME + i);
            PREFS.remove(KEY_AI_AGENT_COMMAND + i);
            PREFS.remove(KEY_AI_AGENT_IMAGES + i);
            PREFS.remove(KEY_AI_AGENT_MARKS + i);
        }
        int count = 0;
        if (agents != null) {
            for (AiAgent agent : agents) {
                if (agent == null || agent.name().isEmpty() || count >= MAX_AI_AGENTS) {
                    continue;
                }
                PREFS.put(KEY_AI_AGENT_NAME + count, agent.name());
                PREFS.put(KEY_AI_AGENT_COMMAND + count, agent.command());
                PREFS.putBoolean(KEY_AI_AGENT_IMAGES + count, agent.sendAsImages());
                PREFS.putBoolean(KEY_AI_AGENT_MARKS + count, agent.correctionMarks());
                count++;
            }
        }
        PREFS.putInt(KEY_AI_AGENT_COUNT, count);
    }

    /** 現在選択されている AI エージェント名（未設定なら空文字・改修）。 */
    public static String loadSelectedAiAgentName() {
        String name = PREFS.get(KEY_AI_AGENT_SELECTED, "");
        return name == null ? "" : name.strip();
    }

    /** 選択中の AI エージェント名を保存する（空なら未設定・改修）。 */
    public static void saveSelectedAiAgentName(String name) {
        String trimmed = name == null ? "" : name.strip();
        if (trimmed.isEmpty()) {
            PREFS.remove(KEY_AI_AGENT_SELECTED);
        } else {
            PREFS.put(KEY_AI_AGENT_SELECTED, trimmed);
        }
    }

    /** 利用者が入力した AI校正のプロンプト（追加指示・改修）。未設定なら空文字。 */
    public static String loadAiPrompt() {
        String prompt = PREFS.get(KEY_AI_PROMPT, "");
        return prompt == null ? "" : prompt.strip();
    }

    /** AI校正のプロンプト（追加指示）を永続化する（空なら未設定に戻す・改修）。 */
    public static void saveAiPrompt(String prompt) {
        String trimmed = prompt == null ? "" : prompt.strip();
        if (trimmed.isEmpty()) {
            PREFS.remove(KEY_AI_PROMPT);
        } else {
            PREFS.put(KEY_AI_PROMPT, trimmed);
        }
    }

    /** AI校正の実行中にターミナルを表示するか（未設定なら表示・改修）。 */
    public static boolean loadShowAiTerminal() {
        return PREFS.getBoolean(KEY_AI_TERMINAL_SHOW, true);
    }

    /** AI校正のターミナル表示設定を永続化する（改修）。 */
    public static void saveShowAiTerminal(boolean show) {
        PREFS.putBoolean(KEY_AI_TERMINAL_SHOW, show);
    }

    // ------------------------------------------------------------ 作成者名

    /** 保存された作成者名（改修）。未設定・空なら fallback を返す。 */
    public static String loadAuthorName(String fallback) {
        String name = PREFS.get(KEY_AUTHOR, null);
        return name == null || name.isBlank() ? fallback : name;
    }

    /** 作成者名を永続化する（改修）。空文字なら未設定に戻す（次回は既定名）。 */
    public static void saveAuthorName(String name) {
        String trimmed = name == null ? "" : name.strip();
        if (trimmed.isEmpty()) {
            PREFS.remove(KEY_AUTHOR);
        } else {
            PREFS.put(KEY_AUTHOR, trimmed);
        }
    }

    // ------------------------------------------------ 赤入れ一覧の表示リンク

    /** 赤入れ一覧の絞り込みと PDF ビューワの表示を連動するか（改修）。 */
    public static boolean loadRedlineViewLink(boolean fallback) {
        return PREFS.getBoolean(KEY_REDLINE_VIEW_LINK, fallback);
    }

    public static void saveRedlineViewLink(boolean enabled) {
        PREFS.putBoolean(KEY_REDLINE_VIEW_LINK, enabled);
    }

    // ---------------------------------------------------- コメントツール設定

    /** 新規コメントの既定色とアイコン種別を永続化する（改修）。 */
    public static void saveCommentSettings(Color color, CommentIcon icon) {
        if (color != null) {
            int rgb = ((int) Math.round(color.getRed() * 255) << 16)
                    | ((int) Math.round(color.getGreen() * 255) << 8)
                    | (int) Math.round(color.getBlue() * 255);
            PREFS.putInt(KEY_COMMENT_COLOR, rgb);
        }
        if (icon != null) {
            PREFS.put(KEY_COMMENT_ICON, icon.getPdfName());
        }
    }

    /** 保存された新規コメントの既定色。未設定なら fallback。 */
    public static Color loadCommentColor(Color fallback) {
        int rgb = PREFS.getInt(KEY_COMMENT_COLOR, -1);
        if (rgb < 0) {
            return fallback;
        }
        return Color.rgb((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
    }

    /** 保存された新規コメントの既定アイコン種別（未設定は「コメント」）。 */
    public static CommentIcon loadCommentIcon() {
        return CommentIcon.fromPdfName(PREFS.get(KEY_COMMENT_ICON,
                CommentIcon.COMMENT.getPdfName()));
    }

    // ------------------------------------------------------ スプラッシュ表示

    /** 起動時にスプラッシュを表示するか（改修: 永続化）。未設定なら表示する。 */
    public static boolean loadShowSplash() {
        return PREFS.getBoolean(KEY_SHOW_SPLASH, true);
    }

    public static void saveShowSplash(boolean show) {
        PREFS.putBoolean(KEY_SHOW_SPLASH, show);
    }

    // -------------------------------------- ページフローティングパネル

    /** ページ選択・ズームのフローティングパネルを常時表示するか（改修）。未設定なら false。 */
    public static boolean loadAlwaysShowPagePanel() {
        return PREFS.getBoolean(KEY_ALWAYS_SHOW_PAGE_PANEL, false);
    }

    public static void saveAlwaysShowPagePanel(boolean alwaysShow) {
        PREFS.putBoolean(KEY_ALWAYS_SHOW_PAGE_PANEL, alwaysShow);
    }

    // ------------------------------------------ コンテキストメニューのプロパティ

    /**
     * オブジェクトのコンテキストメニューに「プロパティ」を表示するか（改修）。
     * 未設定なら false（従来どおり表示しない）。
     */
    public static boolean loadShowContextMenuProperties() {
        return PREFS.getBoolean(KEY_CONTEXT_MENU_PROPERTIES, false);
    }

    public static void saveShowContextMenuProperties(boolean show) {
        PREFS.putBoolean(KEY_CONTEXT_MENU_PROPERTIES, show);
    }

    // ------------------------------------------------ アプリ全体の文字サイズ

    /** アプリ全体のUI基準文字サイズ（px）。未設定・不正なら 13。 */
    public static int loadUiFontSize() {
        int size = PREFS.getInt(KEY_UI_FONT_SIZE, 13);
        return Math.max(9, Math.min(24, size));
    }

    /** アプリ全体のUI基準文字サイズを永続化する（改修）。 */
    public static void saveUiFontSize(int size) {
        if (size >= 9 && size <= 24) {
            PREFS.putInt(KEY_UI_FONT_SIZE, size);
        }
    }

    // ------------------------------------------------ 見開きの開始ページ位置

    /** 見開き表示で1ページ目を左側に配置するか（既定 false = 右側・改修）。 */
    public static boolean loadFirstPageOnLeft() {
        return PREFS.getBoolean(KEY_FIRST_PAGE_ON_LEFT, false);
    }

    /** 見開き表示で1ページ目を左側に配置するかを永続化する（改修）。 */
    public static void saveFirstPageOnLeft(boolean firstPageOnLeft) {
        PREFS.putBoolean(KEY_FIRST_PAGE_ON_LEFT, firstPageOnLeft);
    }

    // ------------------------------------------------ Link annotation の表示

    /** Link annotation を非表示にするか（既定 false = 表示・改修）。 */
    public static boolean loadHideLinkAnnotations() {
        return PREFS.getBoolean(KEY_HIDE_LINK_ANNOTATIONS, false);
    }

    /** Link annotation を非表示にするかを永続化する（改修）。 */
    public static void saveHideLinkAnnotations(boolean hide) {
        PREFS.putBoolean(KEY_HIDE_LINK_ANNOTATIONS, hide);
    }

    // ------------------------------------------------ 起動時の既定ズーム倍率

    /**
     * アプリケーション起動時（PDFを開いたとき）の既定ズーム倍率（改修）。
     * 1.0 = 100%。未設定・不正なら 1.0 を返す。
     */
    public static double loadDefaultZoom() {
        double value = PREFS.getDouble(KEY_DEFAULT_ZOOM, DEFAULT_ZOOM);
        return Double.isFinite(value)
                ? Math.max(MIN_DEFAULT_ZOOM, Math.min(MAX_DEFAULT_ZOOM, value))
                : DEFAULT_ZOOM;
    }

    /** 起動時の既定ズーム倍率を永続化する（25%〜400%のみ・改修）。 */
    public static void saveDefaultZoom(double zoom) {
        if (Double.isFinite(zoom)
                && zoom >= MIN_DEFAULT_ZOOM && zoom <= MAX_DEFAULT_ZOOM) {
            PREFS.putDouble(KEY_DEFAULT_ZOOM, zoom);
        }
    }

    // -------------------------------------- 参照オーバレイのウィンドウ色

    /** 参照オーバレイの透過ウィンドウの背景色を永続化する（改修）。 */
    public static void saveReferenceOverlayColor(Color color) {
        if (color == null) {
            return;
        }
        int rgb = ((int) Math.round(color.getRed() * 255) << 16)
                | ((int) Math.round(color.getGreen() * 255) << 8)
                | (int) Math.round(color.getBlue() * 255);
        PREFS.putInt(KEY_REFERENCE_OVERLAY_COLOR, rgb);
    }

    /**
     * 保存された参照オーバレイのウィンドウ色（改修）。
     * 未設定のときは既定の {@link #DEFAULT_REFERENCE_OVERLAY_COLOR}（#8066cc）。
     */
    public static Color loadReferenceOverlayColor() {
        int rgb = PREFS.getInt(KEY_REFERENCE_OVERLAY_COLOR, -1);
        if (rgb < 0) {
            return DEFAULT_REFERENCE_OVERLAY_COLOR;
        }
        return Color.rgb((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
    }

    // ------------------------------------------------------ ウィンドウサイズ

    /** 前回終了時のメインウィンドウ幅。未設定・不正なら fallback を返す。 */
    public static double loadWindowWidth(double fallback) {
        return loadWindowSize(KEY_WINDOW_WIDTH, fallback);
    }

    /** 前回終了時のメインウィンドウ高さ。未設定・不正なら fallback を返す。 */
    public static double loadWindowHeight(double fallback) {
        return loadWindowSize(KEY_WINDOW_HEIGHT, fallback);
    }

    /**
     * メインウィンドウの大きさを永続化する（改修）。
     *
     * <p>ウィンドウ未表示などで 0・NaN・無限大になった場合は保存しない。
     * 幅・高さはそれぞれ独立に検証する。</p>
     */
    public static void saveWindowSize(double width, double height) {
        if (isValidWindowSize(width)) {
            PREFS.putDouble(KEY_WINDOW_WIDTH, width);
        }
        if (isValidWindowSize(height)) {
            PREFS.putDouble(KEY_WINDOW_HEIGHT, height);
        }
    }

    private static double loadWindowSize(String key, double fallback) {
        double value = PREFS.getDouble(key, -1);
        return isValidWindowSize(value) ? value : fallback;
    }

    private static boolean isValidWindowSize(double value) {
        return Double.isFinite(value) && value > 0;
    }

    // ------------------------------------------ PDF表示／右パネルの幅比率

    /** 前回終了時のメイン領域の分割位置（PDF表示側の比率）。未設定・不正なら -1。 */
    public static double loadMainDividerPosition() {
        double value = PREFS.getDouble(KEY_MAIN_DIVIDER, -1);
        return Double.isFinite(value) && value > 0 && value < 1 ? value : -1;
    }

    /** メイン領域の分割位置（PDF表示側の比率）を永続化する（改修）。 */
    public static void saveMainDividerPosition(double position) {
        if (Double.isFinite(position) && position > 0 && position < 1) {
            PREFS.putDouble(KEY_MAIN_DIVIDER, position);
        }
    }

    // --------------------------------------------------- 右サイドパネル表示

    /** 検索パネルを表示するか（改修: 永続化）。未設定なら表示する。 */
    public static boolean loadShowSearchPanel() {
        return PREFS.getBoolean(KEY_SHOW_SEARCH_PANEL, true);
    }

    /** 作業一覧パネルを表示するか（改修: 永続化）。未設定なら表示する。 */
    public static boolean loadShowWorkList() {
        return PREFS.getBoolean(KEY_SHOW_WORK_LIST, true);
    }

    /** 赤入れ一覧パネルを表示するか（改修: 永続化）。未設定なら非表示。 */
    public static boolean loadShowRedlineList() {
        return PREFS.getBoolean(KEY_SHOW_REDLINE_LIST, false);
    }

    /** 右サイドパネル（検索・作業一覧・赤入れ一覧）の表示状態を永続化する。 */
    public static void savePanelVisibility(boolean searchPanel, boolean workList,
            boolean redlineList) {
        PREFS.putBoolean(KEY_SHOW_SEARCH_PANEL, searchPanel);
        PREFS.putBoolean(KEY_SHOW_WORK_LIST, workList);
        PREFS.putBoolean(KEY_SHOW_REDLINE_LIST, redlineList);
    }

    // -------------------------------------- 右サイドパネル内の高さ比率

    /**
     * 右サイドパネル内の各パネルの高さ比率（重み）。未設定・不正なら fallback。
     *
     * @param panelId パネル識別子（"search" / "workList" / "redlineList"）
     */
    public static double loadRightPanelWeight(String panelId, double fallback) {
        double value = PREFS.getDouble(KEY_RIGHT_PANEL_WEIGHT + panelId, fallback);
        return Double.isFinite(value) && value > 0 ? value : fallback;
    }

    /**
     * 右サイドパネル内の各パネルの高さ比率を永続化する（改修）。
     *
     * @param weights パネル識別子 → 高さ比率
     */
    public static void saveRightPanelWeights(Map<String, Double> weights) {
        for (Map.Entry<String, Double> entry : weights.entrySet()) {
            double value = entry.getValue();
            if (entry.getKey() != null && Double.isFinite(value) && value > 0) {
                PREFS.putDouble(KEY_RIGHT_PANEL_WEIGHT + entry.getKey(), value);
            }
        }
    }
}
