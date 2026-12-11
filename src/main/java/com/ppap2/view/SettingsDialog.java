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

import java.util.List;
import java.util.function.IntConsumer;

import com.ppap2.adapter.AppPreferences;
import com.ppap2.ai.AiAgent;
import com.ppap2.viewmodel.ToolPanelViewModel;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.Window;
import javafx.util.StringConverter;

/**
 * 設定ダイアログ（改修）。
 *
 * <p>タブ構成で、「表示」タブに文字サイズ・起動時の既定ズーム倍率・
 * 参照オーバレイのウィンドウ色・スプラッシュ表示設定・
 * ページフローティングパネルの常時表示設定・コンテキストメニューの
 * プロパティ表示設定・見開き表示の開始ページ位置設定・Link annotation の
 * 非表示設定を、「その他」タブに
 * 作成者名と青色テキストボックス判定の色相範囲（色相1・色相2のスライダー）を、
 * 「AI」タブに AI校正で使う AI エージェントの選択・起動コード設定と、
 * AI校正のプロンプトへ追加する指示の入力欄を持つ。
 * OK で確定（{@link AppPreferences} へ永続化）、取消で破棄。
 * アプリケーションのフレーム内に表示する（改修）。</p>
 */
final class SettingsDialog extends Dialog<ButtonType> {

    private final CheckBox splashCheck;
    /** ページフローティングパネルの常時表示設定（改修）。 */
    private final CheckBox floatingPanelCheck;
    /** コンテキストメニューにプロパティを表示する設定（改修）。 */
    private final CheckBox propertiesCheck;
    /** 見開き表示で1ページ目を左側に配置する設定（改修）。 */
    private final CheckBox firstPageOnLeftCheck;
    /** Link annotation を非表示にする設定（改修）。 */
    private final CheckBox hideLinkCheck;
    /** アプリ全体の文字サイズ（改修）。 */
    private final ComboBox<String> fontSizeCombo;
    /** 起動時の既定ズーム倍率（%・改修）。 */
    private final ComboBox<Integer> defaultZoomCombo;
    /** 参照オーバレイの透過ウィンドウの色（改修）。 */
    private final ColorPicker referenceOverlayColorPicker;
    /** 文字サイズ変更時に呼ぶ処理（改修）。 */
    private final IntConsumer onFontSizeChanged;
    /** 作成者名の入力欄（改修。コメント作成者として使う）。 */
    private final TextField authorField;
    /** 青色テキストボックス判定の色相範囲を選ぶスライダー（改修）。 */
    private final Slider blueHue1Slider;
    private final Slider blueHue2Slider;
    private final ToolPanelViewModel tools;
    /** ダイアログのオーナー（AIエージェント設定ダイアログへ引き継ぐ）。 */
    private final Window owner;
    /** AI校正で使う AI エージェント一覧（改修）。 */
    private final ObservableList<AiAgent> aiAgents;
    /** AIタブの AI エージェント選択コンボボックス（改修）。 */
    private final ComboBox<String> aiAgentCombo;
    /** AI校正のプロンプトへ追加する利用者の指示（改修。複数行入力）。 */
    private final TextArea aiPromptField;
    /** AI校正の実行中にターミナルを表示するか（改修）。 */
    private final CheckBox aiTerminalCheck;

    /** 文字サイズの選択肢（px）。 */
    private static final int[] UI_FONT_SIZES = {11, 13, 15, 17};
    private static final String[] UI_FONT_LABELS = {"小", "標準", "大", "特大"};
    /** 既定ズーム倍率の選択肢（%）と範囲（改修）。 */
    private static final Integer[] DEFAULT_ZOOM_PRESETS =
            {25, 50, 75, 100, 125, 150, 200, 250, 300, 400};
    private static final int MIN_DEFAULT_ZOOM_PERCENT = 25;
    private static final int MAX_DEFAULT_ZOOM_PERCENT = 400;

    SettingsDialog(Window owner, ToolPanelViewModel tools,
            IntConsumer onFontSizeChanged) {
        this.tools = tools;
        this.onFontSizeChanged = onFontSizeChanged;
        this.owner = owner;
        this.aiAgents = FXCollections.observableArrayList(AppPreferences.loadAiAgents());
        if (owner != null) {
            initOwner(owner);
        }
        setTitle("設定");
        setHeaderText(null);

        // 作成者名（改修）。コメント作成者として使う名前を設定し、永続化する。
        authorField = new TextField(tools.getAuthor());
        authorField.setPromptText(ToolPanelViewModel.DEFAULT_AUTHOR);
        authorField.setPrefColumnCount(16);
        HBox.setHgrow(authorField, Priority.ALWAYS);
        Label authorLabel = new Label("作成者名:");
        HBox authorRow = new HBox(8, authorLabel, authorField);
        authorRow.setAlignment(Pos.CENTER_LEFT);
        authorRow.getStyleClass().add("settings-author-row");

        // アプリ全体の文字サイズ（改修）
        fontSizeCombo = new ComboBox<>();
        fontSizeCombo.getItems().addAll(UI_FONT_LABELS);
        fontSizeCombo.setValue(labelForSize(AppPreferences.loadUiFontSize()));
        Label fontSizeLabel = new Label("文字サイズ:");
        HBox fontSizeRow = new HBox(8, fontSizeLabel, fontSizeCombo);
        fontSizeRow.setAlignment(Pos.CENTER_LEFT);

        // 起動時の既定ズーム倍率（改修）。25〜400% の任意値を入力できる。
        defaultZoomCombo = new ComboBox<>();
        defaultZoomCombo.setEditable(true);
        defaultZoomCombo.setPrefWidth(100);
        defaultZoomCombo.getItems().addAll(DEFAULT_ZOOM_PRESETS);
        defaultZoomCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(Integer value) {
                return value == null ? "" : value + "%";
            }

            @Override
            public Integer fromString(String text) {
                return parseDefaultZoomPercent(text);
            }
        });
        int defaultZoomPercent =
                (int) Math.round(AppPreferences.loadDefaultZoom() * 100);
        defaultZoomCombo.setValue(defaultZoomPercent);
        defaultZoomCombo.getEditor().setText(defaultZoomPercent + "%");
        Label defaultZoomLabel = new Label("デフォルトズーム:");
        HBox defaultZoomRow = new HBox(8, defaultZoomLabel, defaultZoomCombo);
        defaultZoomRow.setAlignment(Pos.CENTER_LEFT);

        // 参照オーバレイの透過ウィンドウの色（改修）
        referenceOverlayColorPicker = new ColorPicker(
                AppPreferences.loadReferenceOverlayColor());
        referenceOverlayColorPicker.setPrefWidth(120);
        Label referenceOverlayColorLabel =
                new Label("参照オーバレイのウィンドウ色:");
        HBox referenceOverlayColorRow = new HBox(8,
                referenceOverlayColorLabel, referenceOverlayColorPicker);
        referenceOverlayColorRow.setAlignment(Pos.CENTER_LEFT);

        splashCheck = new CheckBox("スプラッシュを表示");
        splashCheck.setSelected(AppPreferences.loadShowSplash());

        // 改修: ページ選択・ズームのフローティングパネルを常時表示する
        floatingPanelCheck = new CheckBox("ページフローティングパネルを常時表示");
        floatingPanelCheck.setSelected(tools.isAlwaysShowPagePanel());

        // 改修: 全オブジェクトのコンテキストメニューに「プロパティ」を表示する
        propertiesCheck = new CheckBox("コンテキストメニューにプロパティを表示する");
        propertiesCheck.setSelected(tools.isShowContextMenuProperties());

        // 改修: 見開き表示で1ページ目を左側に配置する（既定は右側。以降のページも
        // これに合わせて左右交互に配置される）
        firstPageOnLeftCheck = new CheckBox("1ページ目を左側に配置する（見開き表示）");
        firstPageOnLeftCheck.setSelected(tools.isFirstPageOnLeft());

        // 改修: Link annotation（リンクが張られた文字列）のハイライトを非表示にする
        hideLinkCheck = new CheckBox("Linkをハイライトしない");
        hideLinkCheck.setSelected(tools.isHideLinkAnnotations());

        // AI校正で使う AI エージェント（改修）
        aiAgentCombo = new ComboBox<>();
        aiAgentCombo.setPrefWidth(240);
        refreshAiAgentCombo(null);
        Button aiConfigButton = new Button("設定");
        aiConfigButton.setOnAction(e -> openAiAgentSettings());
        HBox aiAgentRow = new HBox(8,
                new Label("AIエージェント:"), aiAgentCombo, aiConfigButton);
        aiAgentRow.setAlignment(Pos.CENTER_LEFT);

        // AI校正のプロンプトへ追加する指示（改修）。入力内容は永続化する。
        // 改修: 複数行の指示を入力できるようテキストエリアにする
        aiPromptField = new TextArea(AppPreferences.loadAiPrompt());
        aiPromptField.setPromptText(
                "例: 「テストケース」の表記を「テスト・ケース」に統一する");
        aiPromptField.setWrapText(true);
        aiPromptField.setPrefRowCount(3);
        aiPromptField.setPrefColumnCount(30);
        aiPromptField.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(aiPromptField, Priority.ALWAYS);
        Label aiPromptLabel = new Label("プロンプト入力:");
        aiPromptLabel.setMinWidth(Region.USE_PREF_SIZE);
        HBox aiPromptRow = new HBox(8, aiPromptLabel, aiPromptField);
        aiPromptRow.setAlignment(Pos.TOP_LEFT);

        // AI校正の実行中にターミナルを表示するか（改修）
        aiTerminalCheck = new CheckBox("ターミナルを表示");
        aiTerminalCheck.setSelected(AppPreferences.loadShowAiTerminal());

        Label aiHint = new Label(
                "AI エージェントの起動コマンドだけを設定してください。開いている PDF の"
                + "パスはアプリが自動で渡します（環境変数 PPAP2_PDF でも参照できます）。"
                + "校正結果は標準出力、または環境変数 PPAP2_RESULT_FILE が指すファイルへ、"
                + "タブ区切りで page / x / y / width / height / message を"
                + "1行1件出力してください。"
                + "claude / ollama launch claude の場合は、非対話モードと校正プロンプトを"
                + "自動で付けます。Ollama のモデルを指定する場合もサブコマンドが必要です"
                + "（例: ollama launch claude --model deepseek-v4.1-flash:cloud）。"
                + "「ollama --model ...」のように launch claude を省略すると、PDF のパスが"
                + "Ollama のサブコマンドとして解釈されて失敗します。"
                + "「ollama run ...」は会話モデルを直接起動するだけで PDF を読めないため、"
                + "校正には使用できません。"
                + "「設定」では、エージェントごとに「画像で渡す」「校正記号で赤入れ」を"
                + "切り替えられます。"
                + "「ターミナルを表示」を ON にすると、実行中の出力と状態を別ウィンドウに"
                + "表示します。"
                + "「プロンプト入力」の内容は、校正プロンプトへの追加指示として使われます。");
        aiHint.setWrapText(true);
        VBox aiBox = new VBox(10, aiAgentRow, aiPromptRow, aiTerminalCheck, aiHint);
        aiBox.getStyleClass().add("settings-box");
        Tab aiTab = new Tab("AI");
        aiTab.setClosable(false);
        aiTab.setContent(aiBox);

        // 青色テキストボックス判定の色相範囲（改修）。文字色の色相が
        // 色相1〜色相2の範囲内なら「青文字」とみなす。
        blueHue1Slider = new Slider(0, 359, tools.getBlueTextHue1());
        blueHue2Slider = new Slider(0, 359, tools.getBlueTextHue2());
        HBox blueHue1Row = hueRow("色相1:", blueHue1Slider);
        HBox blueHue2Row = hueRow("色相2:", blueHue2Slider);

        TabPane tabs = new TabPane();
        tabs.getStyleClass().add("settings-tabs");
        // 「表示」タブ: 画面表示に関する設定
        Tab displayTab = new Tab("表示");
        displayTab.setClosable(false);
        VBox displayBox = new VBox(10, fontSizeRow, defaultZoomRow,
                referenceOverlayColorRow, splashCheck,
                floatingPanelCheck, propertiesCheck, firstPageOnLeftCheck,
                hideLinkCheck);
        displayBox.getStyleClass().add("settings-box");
        displayTab.setContent(displayBox);
        // 「その他」タブ: 表示以外の設定（作成者名など）
        Tab otherTab = new Tab("その他");
        otherTab.setClosable(false);
        // 改修: 2つの色相スライダーを「青文字として認識する色の範囲」としてグルーピングする
        VBox blueRangeBox = blueRangeGroup(blueHue1Row, blueHue2Row);
        VBox otherBox = new VBox(10, authorRow, blueRangeBox);
        otherBox.getStyleClass().add("settings-box");
        otherTab.setContent(otherBox);
        tabs.getTabs().addAll(displayTab, otherTab, aiTab);

        getDialogPane().setContent(tabs);
        getDialogPane().setPrefWidth(460);
        getDialogPane().setPrefHeight(450);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
    }

    /** 表示し、OK のときだけ設定を永続化する。 */
    void showAndApply() {
        showAndWait().filter(button -> button == ButtonType.OK).ifPresent(button -> {
            // 空欄は既定の作成者名に正規化してから永続化する（改修）
            tools.setAuthor(authorField.getText());
            AppPreferences.saveAuthorName(tools.getAuthor());
            AppPreferences.saveShowSplash(splashCheck.isSelected());
            // 改修: 起動時の既定ズーム倍率
            Integer defaultZoomPercent = parseDefaultZoomPercent(
                    defaultZoomCombo.getEditor().getText());
            if (defaultZoomPercent == null) {
                defaultZoomPercent = defaultZoomCombo.getValue();
            }
            if (defaultZoomPercent != null) {
                AppPreferences.saveDefaultZoom(defaultZoomPercent / 100.0);
            }
            // 改修: 参照オーバレイの透過ウィンドウの色
            AppPreferences.saveReferenceOverlayColor(
                    referenceOverlayColorPicker.getValue());
            // 改修: ページフローティングパネルの常時表示
            tools.setAlwaysShowPagePanel(floatingPanelCheck.isSelected());
            AppPreferences.saveAlwaysShowPagePanel(
                    floatingPanelCheck.isSelected());
            // 改修: コンテキストメニューのプロパティ表示
            tools.setShowContextMenuProperties(propertiesCheck.isSelected());
            AppPreferences.saveShowContextMenuProperties(
                    propertiesCheck.isSelected());
            // 改修: 見開き表示の開始ページ位置
            tools.setFirstPageOnLeft(firstPageOnLeftCheck.isSelected());
            AppPreferences.saveFirstPageOnLeft(firstPageOnLeftCheck.isSelected());
            // 改修: Link annotation のハイライト非表示
            tools.setHideLinkAnnotations(hideLinkCheck.isSelected());
            AppPreferences.saveHideLinkAnnotations(hideLinkCheck.isSelected());
            // 改修: AI校正で使う AI エージェント
            AppPreferences.saveAiAgents(aiAgents);
            AppPreferences.saveSelectedAiAgentName(aiAgentCombo.getValue());
            // 改修: AI校正のプロンプトへ追加する指示
            AppPreferences.saveAiPrompt(aiPromptField.getText());
            // 改修: AI校正の実行中にターミナルを表示するか
            AppPreferences.saveShowAiTerminal(aiTerminalCheck.isSelected());
            // 改修: 青色テキストボックス判定の色相範囲
            tools.setBlueTextHue1(blueHue1Slider.getValue());
            tools.setBlueTextHue2(blueHue2Slider.getValue());
            tools.persistBlueTextHueRange();
            // 改修: アプリ全体の文字サイズ
            int fontSize = sizeForLabel(fontSizeCombo.getValue());
            AppPreferences.saveUiFontSize(fontSize);
            if (onFontSizeChanged != null) {
                onFontSizeChanged.accept(fontSize);
            }
        });
    }

    /** 青文字判定の色相範囲スライダーをラベル付きでまとめる（改修）。 */
    private static VBox blueRangeGroup(HBox hue1Row, HBox hue2Row) {
        Label label = new Label("青文字として認識する色の範囲");
        label.getStyleClass().add("settings-group-label");
        VBox group = new VBox(6, label, hue1Row, hue2Row);
        group.getStyleClass().add("settings-group");
        return group;
    }

    /** 色相スライダーの行（ラベル＋スライダー＋色見本＋度数）を作る（改修）。 */
    private static HBox hueRow(String label, Slider slider) {
        slider.setBlockIncrement(1);
        HBox.setHgrow(slider, Priority.ALWAYS);
        Rectangle swatch = new Rectangle(16, 16);
        swatch.setFill(Color.hsb(slider.getValue(), 1.0, 1.0));
        slider.valueProperty().addListener((o, ov, nv) ->
                swatch.setFill(Color.hsb(nv.doubleValue(), 1.0, 1.0)));
        Label value = new Label();
        value.setMinWidth(44);
        value.textProperty().bind(Bindings.createStringBinding(
                () -> String.format("%.0f°", slider.getValue()),
                slider.valueProperty()));
        HBox row = new HBox(8, new Label(label), slider, swatch, value);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /** AIエージェント選択コンボを現在の一覧へ更新する（改修）。 */
    private void refreshAiAgentCombo(String previous) {
        List<String> names = aiAgents.stream().map(AiAgent::name).toList();
        String selected = previous;
        if (selected == null || selected.isBlank()) {
            selected = AppPreferences.loadSelectedAiAgentName();
        }
        aiAgentCombo.getItems().setAll(names);
        if (!selected.isBlank() && names.contains(selected)) {
            aiAgentCombo.setValue(selected);
        } else if (!names.isEmpty()) {
            aiAgentCombo.setValue(names.get(0));
        } else {
            aiAgentCombo.setValue(null);
        }
    }

    /** AIエージェント名と起動コードの対応表ダイアログを開く（改修）。 */
    private void openAiAgentSettings() {
        String previous = aiAgentCombo.getValue();
        // 設定ダイアログ自身をオーナーにして、その前面に表示する
        Window dialogOwner = getDialogPane().getScene() == null
                ? owner : getDialogPane().getScene().getWindow();
        List<AiAgent> updated = new AiAgentSettingsDialog(dialogOwner, aiAgents).showAndApply();
        if (updated == null) {
            return; // 取消
        }
        aiAgents.setAll(updated);
        refreshAiAgentCombo(previous);
    }

    /** 既定ズームの入力（"100" / "100%"）を 25〜400% の整数へ正規化する（改修）。 */
    static Integer parseDefaultZoomPercent(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            int value = Integer.parseInt(text.replace("%", "").trim());
            return Math.max(MIN_DEFAULT_ZOOM_PERCENT,
                    Math.min(MAX_DEFAULT_ZOOM_PERCENT, value));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 保存値に最も近い選択肢のラベルを返す。 */
    private static String labelForSize(int size) {
        int index = 1; // 既定は「標準」
        int best = Integer.MAX_VALUE;
        for (int i = 0; i < UI_FONT_SIZES.length; i++) {
            int diff = Math.abs(UI_FONT_SIZES[i] - size);
            if (diff < best) {
                best = diff;
                index = i;
            }
        }
        return UI_FONT_LABELS[index];
    }

    /** ラベルに対応する px を返す（不明なら標準=13）。 */
    private static int sizeForLabel(String label) {
        for (int i = 0; i < UI_FONT_LABELS.length; i++) {
            if (UI_FONT_LABELS[i].equals(label)) {
                return UI_FONT_SIZES[i];
            }
        }
        return 13;
    }
}
