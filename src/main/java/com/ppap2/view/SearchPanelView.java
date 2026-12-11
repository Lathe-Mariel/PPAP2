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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.ppap2.model.DictionaryHit;
import com.ppap2.model.LinterWord;
import com.ppap2.model.SearchHit;
import com.ppap2.viewmodel.MainViewModel;
import com.ppap2.viewmodel.SearchViewModel;

import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;

/**
 * 検索・リンタ検索パネル（仕様3 検索 / 仕様16 リンタ検索）。
 *
 * <p>「検索」「リンタ検索」「特殊」の3タブで構成する（改修）。
 * 通常検索（検索語入力・次候補・前候補・オプション）、
 * リンタワード管理（追加・右クリックメニューで削除・ワード色設定・リンタ実行）、
 * 特殊リンタ（クーリエ／上付き）を行う。
 * リンタ・特殊リンタのハイライトはPDFへ保存されない（アプリ設定のみ）。</p>
 *
 * <p>改修: パネル右上の「×」ボタンはタブグループ全体に1つだけ置き、
 * 押すとパネルを非表示にする。</p>
 */
public final class SearchPanelView {

    private static final int LINT_LIST_ROWS = 4;

    private final MainViewModel vm;
    private final SearchViewModel search;
    private final VBox node;
    private final TextField searchField;
    private final Label resultLabel;
    private final Label lintCountLabel;
    /**
     * 検索対象リストの項目クリック中は、リスト自体の scrollTo を行わない（改修）。
     * クリックした項目が見えているのに一覧が勝手にスクロールするのを防ぐ。
     */
    private boolean suppressResultListScroll;
    /** 次候補/前候補などプログラム側から一覧の選択を動かしている間のフラグ（改修）。 */
    private boolean syncingResultSelection;
    /** 特殊リストを色変更に伴って再構築している間のフラグ（改修）。 */
    private boolean refreshingSpecialList;
    /**
     * 辞書タブで2行表示（置き換え単語を表示）しているNG単語（改修）。
     * 同時に1件だけを展開し、同じ項目の再クリックで1行に戻す。
     */
    private DictionaryHit expandedDictionaryHit;

    public SearchPanelView(MainViewModel vm, Runnable onClose) {
        this.vm = vm;
        this.search = vm.getSearch();
        this.node = new VBox(4);
        node.getStyleClass().add("search-panel");
        // パネル右上の「×」閉じボタン（タブグループ全体に1つ・改修）
        node.getChildren().add(PanelHeader.closeRow(onClose));

        // ------------------------------------------------------------ 検索
        searchField = new TextField();
        searchField.setPromptText("検索ワード");
        searchField.getStyleClass().add("search-field");
        searchField.textProperty().bindBidirectional(search.searchWordProperty());
        searchField.setOnAction(e -> search.search());

        Button searchButton = new Button("検索");
        searchButton.getStyleClass().add("search-button");
        searchButton.setOnAction(e -> search.search());
        Button prevButton = new Button("‹");
        prevButton.getStyleClass().add("search-nav");
        prevButton.setOnAction(e -> search.previous());
        Button nextButton = new Button("›");
        nextButton.getStyleClass().add("search-nav");
        nextButton.setOnAction(e -> search.next());
        resultLabel = new Label("");
        resultLabel.getStyleClass().add("search-result-label");

        HBox searchRow = new HBox(4, searchButton, prevButton, nextButton, resultLabel);
        searchRow.setAlignment(Pos.CENTER_LEFT);

        CheckBox caseBox = new CheckBox("大文字小文字を区別");
        caseBox.getStyleClass().add("search-option");
        caseBox.selectedProperty().bindBidirectional(search.caseSensitiveProperty());
        CheckBox widthBox = new CheckBox("全角半角を区別");
        widthBox.getStyleClass().add("search-option");
        widthBox.selectedProperty().bindBidirectional(search.widthSensitiveProperty());
        // オプション変更時は即座に検索し直す（リンタ類はONのときのみ）
        InvalidationListener optionListener = obs -> {
            search.search();
            if (search.isLinterOn()) {
                search.lint(vm.getLinterWords());
            }
        };
        caseBox.selectedProperty().addListener(optionListener);
        widthBox.selectedProperty().addListener(optionListener);

        // 改修: 検索対象リスト（一致語＋前後10文字）。項目の選択でビューワへジャンプ
        ListView<SearchHit> resultsList = new ListView<>(search.getResults());
        resultsList.getStyleClass().add("search-hit-list");
        resultsList.setCellFactory(v -> new SearchHitCell());
        resultsList.setMinHeight(100);
        resultsList.setPrefHeight(160);
        // 次候補/前候補の移動を一覧の選択へ反映する
        search.currentHitProperty().addListener((o, ov, nv) -> {
            syncingResultSelection = true;
            try {
                syncResultSelection(resultsList, nv);
            } finally {
                syncingResultSelection = false;
            }
        });
        // 項目の選択（クリック・キーボード移動）で PDF ビューワへジャンプする（改修）
        resultsList.getSelectionModel().selectedItemProperty().addListener((o, ov, nv) -> {
            if (nv != null && !syncingResultSelection) {
                activateResult(nv);
            }
        });

        Label resultsHeader = new Label("検索対象リスト");
        resultsHeader.getStyleClass().add("panel-section-header");
        VBox searchContent = tabContent(searchField, searchRow, caseBox, widthBox,
                resultsHeader, resultsList);
        VBox.setVgrow(resultsList, Priority.ALWAYS);

        // ------------------------------------------------------ リンタ検索
        ListView<LinterWord> wordList = new ListView<>();
        wordList.getStyleClass().add("linter-word-list");
        wordList.setPrefHeight(LINT_LIST_ROWS * 26);
        wordList.setMinHeight(100);
        wordList.setItems(vm.getLinterWords());
        wordList.setCellFactory(v -> new LinterWordCell());

        // 改修: 色はリストボックス下の ColorChooser ではなく、
        // アイテムのダブルクリックで開く ColorChooser ダイアログで選ぶ
        // （ダブルクリック処理は LinterWordCell 側で行う）

        // 改修: 「削除」ボタンは廃止し、リストアイテムの右クリックメニューから削除する
        // （メニューは LinterWordCell 側で表示する）

        TextField wordField = new TextField();
        wordField.setPromptText("リンタワード");
        wordField.getStyleClass().add("linter-field");
        wordField.setOnAction(e -> addWord(wordField));
        Button addButton = new Button("追加");
        addButton.getStyleClass().add("linter-button");
        addButton.setOnAction(e -> addWord(wordField));
        HBox addRow = new HBox(4, wordField, addButton);
        HBox.setHgrow(wordField, Priority.ALWAYS);

        // ON中は押し込んだ見た目にするため ToggleButton を使う（改修）
        ToggleButton lintButton = new ToggleButton("リンタ");
        lintButton.getStyleClass().add("linter-run-button");
        lintButton.setMaxWidth(Double.MAX_VALUE);
        lintButton.selectedProperty().bindBidirectional(search.linterOnProperty());
        // クリックで selected が切り替わった後に発火するので、
        // 新状態が ON なら実行、OFF ならハイライトを消す
        lintButton.setOnAction(e -> {
            if (search.isLinterOn()) {
                search.lint(vm.getLinterWords());
            } else {
                search.clearLint();
            }
        });
        lintCountLabel = new Label("");
        lintCountLabel.getStyleClass().add("linter-count-label");

        VBox lintContent = tabContent(wordList, addRow, lintButton, lintCountLabel);
        VBox.setVgrow(wordList, Priority.ALWAYS);

        // ------------------------------------------------------------ 特殊
        // 改修: チェックボックス＋色の四角＋ラベル（ラベルダブルクリックで色選択）。
        SpecialOption courierOption = buildSpecialOption(
                "Courierフォントの文字をハイライト", "ダブルクリックで色を変更",
                search.courierLintOnProperty(), search::lintCourier,
                search::clearCourierLint, search.courierColorProperty());
        SpecialOption superscriptOption = buildSpecialOption(
                "上付き文字をハイライト", "ダブルクリックで色を変更",
                search.superscriptLintOnProperty(), search::lintSuperscript,
                search::clearSuperscriptLint, search.superscriptColorProperty());
        SpecialOption figureTableOption = buildSpecialOption(
                "図写真表リスト",
                "「図N」「表N」「写真N」「リストN」（1〜2桁）をハイライト。"
                        + "ダブルクリックで色を変更",
                search.figureTableLintOnProperty(), search::lintFigureTable,
                search::clearFigureTableLint, search.figureTableColorProperty());
        HBox courierRow = courierOption.row();
        Label courierCountLabel = courierOption.countLabel();
        HBox superscriptRow = superscriptOption.row();
        Label superscriptCountLabel = superscriptOption.countLabel();
        HBox figureTableRow = figureTableOption.row();
        Label figureTableCountLabel = figureTableOption.countLabel();

        // 改修: 特殊リンタの検索対象リスト（クーリエ・上付き・図写真表リストをまとめて表示）
        ObservableList<SearchHit> specialItems = FXCollections.observableArrayList();
        ListView<SearchHit> specialList = new ListView<>(specialItems);
        specialList.getStyleClass().add("search-hit-list");
        specialList.setCellFactory(v -> new SearchHitCell());
        specialList.setMinHeight(100);
        specialList.setPrefHeight(160);
        // 項目の選択（クリック・キーボード移動）で PDF ビューワへジャンプする（改修）
        specialList.getSelectionModel().selectedItemProperty().addListener((o, ov, nv) -> {
            if (refreshingSpecialList) {
                return;
            }
            if (nv != null) {
                search.focusSpecialHit(nv);
            } else {
                search.clearSelectedSpecialHit();
            }
        });
        Runnable refreshSpecialList = () -> specialItems.setAll(combinedSpecialHits());
        search.getCourierHits().addListener(
                (ListChangeListener<SearchHit>) c -> refreshSpecialList.run());
        search.getSuperscriptHits().addListener(
                (ListChangeListener<SearchHit>) c -> refreshSpecialList.run());
        search.getFigureTableHits().addListener(
                (ListChangeListener<SearchHit>) c -> refreshSpecialList.run());
        // 色変更時は設定色を反映して検索対象リストを再表示する（改修）。
        // 選択中の項目は維持し、選択変更によるジャンプは抑止する。
        Runnable refreshColors = () -> {
            SearchHit selected = specialList.getSelectionModel().getSelectedItem();
            refreshingSpecialList = true;
            try {
                specialItems.setAll(combinedSpecialHits());
                if (selected != null && specialItems.contains(selected)) {
                    specialList.getSelectionModel().select(selected);
                }
            } finally {
                refreshingSpecialList = false;
            }
        };
        search.courierColorProperty().addListener((o, ov, nv) -> refreshColors.run());
        search.superscriptColorProperty().addListener((o, ov, nv) -> refreshColors.run());
        search.figureTableColorProperty().addListener((o, ov, nv) -> refreshColors.run());

        Label specialHeader = new Label("検索対象リスト");
        specialHeader.getStyleClass().add("panel-section-header");
        // 改修: 「検索対象リスト」ラベルの右横に「拡大」ボタン（虫眼鏡＋）を置く
        ToggleButton enlargeButton = buildEnlargeToggle();
        HBox specialHeaderRow = new HBox(6, specialHeader, enlargeButton);
        specialHeaderRow.setAlignment(Pos.CENTER_LEFT);

        VBox specialContent = tabContent(courierRow, superscriptRow,
                figureTableRow, specialHeaderRow, specialList);
        specialContent.setSpacing(6);
        VBox.setVgrow(specialList, Priority.ALWAYS);

        // ------------------------------------------------------------ 辞書
        // 改修: NGワード辞書の検出。置き換えはせず、NG単語と置き換え単語を提示する。
        Button dictionarySearchButton = new Button("辞書検索");
        dictionarySearchButton.getStyleClass().add("search-button");
        dictionarySearchButton.setMaxWidth(Double.MAX_VALUE);
        dictionarySearchButton.setOnAction(e -> search.scanDictionary());

        Label dictionaryStatusLabel = new Label(
                search.dictionaryStatusProperty().get());
        dictionaryStatusLabel.getStyleClass().add("linter-count-label");
        dictionaryStatusLabel.setWrapText(true);
        search.dictionaryStatusProperty().addListener(
                (o, ov, nv) -> dictionaryStatusLabel.setText(nv));

        ListView<DictionaryHit> dictionaryList =
                new ListView<>(search.getDictionaryHits());
        dictionaryList.getStyleClass().addAll("search-hit-list", "dictionary-list");
        dictionaryList.setCellFactory(v -> new DictionaryHitCell());
        dictionaryList.setMinHeight(100);
        dictionaryList.setPrefHeight(160);

        Label dictionaryHeader = new Label("NG単語リスト");
        dictionaryHeader.getStyleClass().add("panel-section-header");
        VBox dictionaryContent = tabContent(dictionarySearchButton,
                dictionaryStatusLabel, dictionaryHeader, dictionaryList);
        VBox.setVgrow(dictionaryList, Priority.ALWAYS);

        // ---------------------------------------------------------- タブ
        TabPane tabs = new TabPane();
        tabs.getStyleClass().add("search-tabs");
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        Tab searchTab = new Tab("検索", searchContent);
        Tab lintTab = new Tab("リンタ検索", lintContent);
        Tab specialTab = new Tab("特殊", specialContent);
        Tab dictionaryTab = new Tab("辞書", dictionaryContent);
        searchTab.setClosable(false);
        lintTab.setClosable(false);
        specialTab.setClosable(false);
        dictionaryTab.setClosable(false);
        tabs.getTabs().addAll(searchTab, lintTab, specialTab, dictionaryTab);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        node.getChildren().add(tabs);

        // 結果件数・ヒット数の表示更新
        search.getResults().addListener((ListChangeListener<SearchHit>) c -> updateResultLabel());
        search.currentHitProperty().addListener((o, ov, nv) -> updateResultLabel());
        search.getLinterHits().addListener((ListChangeListener<SearchHit>) c ->
                lintCountLabel.setText(countText(search.getLinterHits().size())));
        search.getCourierHits().addListener((ListChangeListener<SearchHit>) c ->
                courierCountLabel.setText(countText(search.getCourierHits().size())));
        search.getSuperscriptHits().addListener((ListChangeListener<SearchHit>) c ->
                superscriptCountLabel.setText(countText(search.getSuperscriptHits().size())));
        search.getFigureTableHits().addListener((ListChangeListener<SearchHit>) c ->
                figureTableCountLabel.setText(
                        countText(search.getFigureTableHits().size())));
        updateResultLabel();
    }

    /** タブ内の共通レイアウト（縦並び）。 */
    private static VBox tabContent(Node... children) {
        VBox box = new VBox(4, children);
        box.getStyleClass().add("search-tab-content");
        return box;
    }

    /** ヒット件数の表示（0件なら空欄）。 */
    private static String countText(int count) {
        return count == 0 ? "" : count + " 件";
    }

    /** 検索対象リストの項目選択: 一覧をスクロールせずに該当箇所へジャンプする。 */
    private void activateResult(SearchHit hit) {
        suppressResultListScroll = true;
        try {
            search.selectResult(hit);
        } finally {
            suppressResultListScroll = false;
        }
    }

    /** 現在の検索候補を一覧の選択状態へ反映する（改修）。 */
    private void syncResultSelection(ListView<SearchHit> list, SearchHit hit) {
        if (hit == null) {
            list.getSelectionModel().clearSelection();
            return;
        }
        int index = list.getItems().indexOf(hit);
        if (index >= 0) {
            list.getSelectionModel().select(index);
            // 利用者が一覧の項目を選択したときはスクロールしない（選択項目は見えている）
            if (!suppressResultListScroll) {
                list.scrollTo(index);
            }
        }
    }

    /** クーリエ・上付きのヒットをページ・位置順にまとめる（改修）。 */
    private List<SearchHit> combinedSpecialHits() {
        List<SearchHit> all = new ArrayList<>();
        all.addAll(search.getCourierHits());
        all.addAll(search.getSuperscriptHits());
        all.addAll(search.getFigureTableHits());
        all.sort(Comparator.comparingInt(SearchHit::getPageIndex)
                .thenComparingDouble(hit -> hit.getBounds().getMinY())
                .thenComparingDouble(hit -> hit.getBounds().getMinX()));
        return all;
    }

    /** イベント対象がチェックボックスの内側か（ダブルクリックの色選択を抑止）。 */
    private static boolean isInsideCheckBox(Object target) {
        if (!(target instanceof Node node)) {
            return false;
        }
        for (Node n = node; n != null; n = n.getParent()) {
            if (n instanceof CheckBox) {
                return true;
            }
        }
        return false;
    }

    private void addWord(TextField wordField) {
        String text = wordField.getText();
        if (text != null && !text.isBlank()) {
            vm.addLinterWord(text.strip());
            wordField.clear();
            if (search.isLinterOn()) {
                search.lint(vm.getLinterWords());
            }
        }
    }

    /** 指定ワードを一覧から削除し、リンタON中は再検索する（改修: 右クリックメニュー用）。 */
    private void removeWord(LinterWord word) {
        if (word == null) {
            return;
        }
        vm.removeLinterWord(word.getWord());
        if (search.isLinterOn()) {
            search.lint(vm.getLinterWords());
        }
    }

    private void updateResultLabel() {
        int total = search.getResults().size();
        if (total == 0) {
            resultLabel.setText("");
            return;
        }
        int index = search.getResults().indexOf(search.getCurrentHit());
        resultLabel.setText((index < 0 ? 0 : index + 1) + " / " + total + " 件");
    }

    /** 特殊検索オプションの行（チェックボックス＋色の四角＋ラベル＋件数）。 */
    private record SpecialOption(HBox row, Label countLabel) {
    }

    /**
     * 特殊検索オプションの1行を生成する（改修）。
     *
     * <p>チェックボックスとラベルの間に色の四角を置き、ラベルのダブルクリックで
     * ColorPicker を表示する。色は {@code colorProperty} と双方向に連動する。</p>
     */
    private SpecialOption buildSpecialOption(String labelText, String tooltip,
            BooleanProperty onProperty, Runnable run, Runnable clear,
            ObjectProperty<Color> colorProperty) {
        CheckBox check = new CheckBox();
        check.selectedProperty().bindBidirectional(onProperty);
        check.setOnAction(e -> {
            if (onProperty.get()) {
                run.run();
            } else {
                clear.run();
            }
        });

        Rectangle swatch = new Rectangle(10, 10);
        swatch.getStyleClass().add("search-option-swatch");
        swatch.setFill(colorProperty.get());
        colorProperty.addListener((o, ov, nv) -> {
            if (nv != null) {
                swatch.setFill(nv);
            }
        });
        // 色見本の位置に透明な ColorPicker を重ね、ラベル操作でパレットを開く
        ColorPicker picker = new ColorPicker();
        picker.setOpacity(0);
        picker.setMouseTransparent(true);
        picker.setFocusTraversable(false);
        picker.setMinSize(10, 10);
        picker.setPrefSize(10, 10);
        picker.setMaxSize(10, 10);
        picker.valueProperty().bindBidirectional(colorProperty);
        StackPane swatchHolder = new StackPane(swatch, picker);
        swatchHolder.setMinSize(10, 10);
        swatchHolder.setPrefSize(10, 10);
        swatchHolder.setMaxSize(10, 10);

        Label label = new Label(labelText);
        label.getStyleClass().add("search-option");
        label.setWrapText(true);
        label.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(label, Priority.ALWAYS);
        if (tooltip != null && !tooltip.isBlank()) {
            Tooltip.install(label, new Tooltip(tooltip));
        }
        label.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                Platform.runLater(picker::show);
            }
        });

        Label countLabel = new Label("");
        countLabel.getStyleClass().add("linter-count-label");
        HBox row = new HBox(6, check, swatchHolder, label, countLabel);
        row.setAlignment(Pos.CENTER_LEFT);
        return new SpecialOption(row, countLabel);
    }

    /** 検索対象のハイライトを拡大表示するトグル（虫眼鏡＋・改修）。 */
    private ToggleButton buildEnlargeToggle() {
        Circle lens = new Circle(6, 6, 4);
        lens.setFill(Color.TRANSPARENT);
        lens.setStroke(Color.web("#dddddd"));
        lens.setStrokeWidth(1.3);
        Line handle = new Line(9, 9, 12.5, 12.5);
        handle.setStroke(Color.web("#dddddd"));
        handle.setStrokeWidth(1.6);
        Line plusH = new Line(4, 6, 8, 6);
        plusH.setStroke(Color.web("#dddddd"));
        plusH.setStrokeWidth(1.2);
        Line plusV = new Line(6, 4, 6, 8);
        plusV.setStroke(Color.web("#dddddd"));
        plusV.setStrokeWidth(1.2);
        Group icon = new Group(lens, handle, plusH, plusV);
        icon.setMouseTransparent(true);
        ToggleButton toggle = new ToggleButton();
        toggle.setGraphic(icon);
        toggle.getStyleClass().add("special-enlarge-button");
        toggle.setTooltip(new Tooltip("検索対象のハイライトを拡大表示"));
        toggle.selectedProperty()
                .bindBidirectional(search.specialHighlightEnlargedProperty());
        return toggle;
    }

    public Node getNode() {
        return node;
    }

    /**
     * 目のアイコン（外側の輪郭＋瞳）を生成する（改修）。
     * チェックボックスの左横に表示する装飾アイコン。
     */
    private static Group createEyeIcon() {
        SVGPath outline = new SVGPath();
        outline.setContent("M1 8 C4 3 12 3 15 8 C12 13 4 13 1 8 Z");
        outline.setFill(Color.TRANSPARENT);
        // リンタワード一覧は白地のため、見える濃さのグレーにする
        outline.setStroke(Color.web("#555555"));
        outline.setStrokeWidth(1.2);
        Circle pupil = new Circle(8, 8, 2.2, Color.web("#555555"));
        Group eye = new Group(outline, pupil);
        eye.setMouseTransparent(true);
        return eye;
    }

    /**
     * 検索対象リストのセル（改修）。
     * 「一致語の前10文字＋一致語＋後10文字」を1行（折り返しあり）で表示する。
     */
    private static final class SearchHitCell extends ListCell<SearchHit> {

        private final TextFlow flow = new TextFlow();
        private final Text beforeText = new Text();
        private final Text matchText = new Text();
        private final Text afterText = new Text();

        SearchHitCell() {
            getStyleClass().add("search-hit-cell");
            beforeText.getStyleClass().add("hit-context-text");
            afterText.getStyleClass().add("hit-context-text");
            matchText.getStyleClass().add("hit-match-text");
            flow.getChildren().addAll(beforeText, matchText, afterText);
            flow.setLineSpacing(1);
            setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
            // 一覧の幅に合わせて折り返す
            listViewProperty().addListener((o, ov, nv) -> {
                if (ov != null) {
                    flow.prefWidthProperty().unbind();
                }
                if (nv != null) {
                    flow.prefWidthProperty().bind(nv.widthProperty().subtract(28));
                }
            });
        }

        @Override
        protected void updateItem(SearchHit item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null);
                return;
            }
            Color color = item.getHighlightColor();
            Color emphasis = color == null ? Color.web("#b35900") : color;
            beforeText.setText(item.getContextBefore());
            matchText.setText(item.getMatchedText());
            // CSS の既定色ではなく、設定色をインラインで適用する（改修）
            matchText.setStyle("-fx-fill: " + toCssColor(emphasis) + ";");
            afterText.setText(item.getContextAfter());
            setGraphic(flow);
        }

        /** JavaFX Color を CSS の #RRGGBB 表記へ変換する。 */
        private static String toCssColor(Color c) {
            return String.format("#%02X%02X%02X",
                    (int) Math.round(c.getRed() * 255),
                    (int) Math.round(c.getGreen() * 255),
                    (int) Math.round(c.getBlue() * 255));
        }
    }

    /**
     * 辞書タブのNG単語リストのセル（改修: NGワード辞書対応）。
     *
     * <p>通常はNG単語の1行。クリックすると2行目に置き換え単語を表示し、
     * 同じ項目をもう一度クリックするか、別の項目をクリックすると1行に戻る。
     * 2行表示は同時に1件だけである。</p>
     */
    private final class DictionaryHitCell extends ListCell<DictionaryHit> {

        private final Label ngLabel = new Label();
        private final Label replacementLabel = new Label();
        private final VBox box = new VBox(2, ngLabel, replacementLabel);

        DictionaryHitCell() {
            getStyleClass().add("dictionary-cell");
            ngLabel.getStyleClass().add("dictionary-ng-label");
            replacementLabel.getStyleClass().add("dictionary-replacement-label");
            ngLabel.setWrapText(true);
            replacementLabel.setWrapText(true);
            setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
            setOnMouseClicked(e -> {
                if (e.getButton() != javafx.scene.input.MouseButton.PRIMARY
                        || getItem() == null) {
                    return;
                }
                // 同じ項目なら1行へ、別の項目ならその項目を2行表示にする
                boolean expand = !getItem().equals(expandedDictionaryHit);
                expandedDictionaryHit = expand ? getItem() : null;
                getListView().refresh();
                if (expand) {
                    // PDFビューワの該当単語をハイライトし、先頭の一致へ移動する
                    search.selectDictionaryHit(getItem());
                } else {
                    search.clearDictionaryHighlight();
                }
            });
        }

        @Override
        protected void updateItem(DictionaryHit item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null);
                return;
            }
            ngLabel.setText(item.ngWord());
            boolean expanded = item.equals(expandedDictionaryHit);
            replacementLabel.setText(expanded ? item.replacement() : "");
            replacementLabel.setVisible(expanded);
            replacementLabel.setManaged(expanded);
            setGraphic(box);
        }
    }

    /**
     * ワードのセル（改修: 目のアイコン＋ON/OFFチェックボックス＋色見本＋ワード）。
     * チェックを外したワードはリンタ検索の対象外になる。
     */
    private final class LinterWordCell extends ListCell<LinterWord> {

        private final HBox box;
        private final Group eye;
        private final CheckBox enabledCheck;
        private final Rectangle swatch;
        private final Label word;
        /**
         * ダブルクリック時に直接パレットを開くための ColorPicker（改修）。
         * 見た目は色見本の矩形のままにしたいので、色見本の位置に透明で重ねる。
         */
        private final ColorPicker colorPicker;
        /** updateItem からの setValue で色変更処理が走らないようにするフラグ。 */
        private boolean updatingColor;
        /** パレットを開いたときの対象ワード（セル再利用時も正しいワードへ反映する）。 */
        private String colorTargetWord;

        LinterWordCell() {
            getStyleClass().add("linter-word-cell");
            box = new HBox(6);
            box.setAlignment(Pos.CENTER_LEFT);
            eye = createEyeIcon();
            enabledCheck = new CheckBox();
            enabledCheck.getStyleClass().add("linter-word-check");
            enabledCheck.setOnAction(e -> toggleEnabled());
            swatch = new Rectangle(10, 10);
            colorPicker = new ColorPicker();
            colorPicker.setOpacity(0);
            colorPicker.setMouseTransparent(true);
            colorPicker.setFocusTraversable(false);
            colorPicker.setMinSize(10, 10);
            colorPicker.setPrefSize(10, 10);
            colorPicker.setMaxSize(10, 10);
            colorPicker.valueProperty().addListener((o, ov, nv) -> applyPickedColor(nv));
            // 色見本と同じ位置に ColorPicker を重ね、show() のアンカーにする
            StackPane swatchHolder = new StackPane(swatch, colorPicker);
            swatchHolder.setMinSize(10, 10);
            swatchHolder.setPrefSize(10, 10);
            swatchHolder.setMaxSize(10, 10);
            word = new Label();
            word.getStyleClass().add("linter-word-label");
            Region filler = new Region();
            HBox.setHgrow(filler, Priority.ALWAYS);
            // 目のアイコンはチェックボックスの左横に置く（改修）
            box.getChildren().addAll(eye, enabledCheck, swatchHolder, word, filler);
            setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
            // 改修: アイテムのダブルクリックで ColorPicker のパレットを直接表示する
            // （チェックボックス上のダブルクリックは ON/OFF 操作を優先して除外）
            setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && getItem() != null
                        && !isInsideCheckBox(e.getTarget())) {
                    openColorPicker(getItem());
                }
            });
            // 改修: 右クリックで「色選択」「削除」メニューを表示する
            setOnContextMenuRequested(e -> {
                LinterWord item = getItem();
                if (item == null) {
                    return;
                }
                // 右クリックした行を選択し、操作対象を示す
                getListView().getSelectionModel().select(getIndex());
                MenuItem color = new MenuItem("色選択");
                color.setOnAction(ev -> openColorPicker(item));
                MenuItem delete = new MenuItem("削除");
                delete.setOnAction(ev -> removeWord(item));
                ContextMenu menu = new ContextMenu(color,
                        new SeparatorMenuItem(), delete);
                ContextMenuTracker.show(menu, this, e.getScreenX(), e.getScreenY());
                e.consume();
            });
        }

        /** 色見本の位置に重ねた ColorPicker のパレットを開く（改修）。 */
        private void openColorPicker(LinterWord item) {
            if (item == null) {
                return;
            }
            colorTargetWord = item.getWord();
            // クリック／メニュー処理中ではなく次のパルスでパレットを開く
            Platform.runLater(colorPicker::show);
        }

        /** ColorPicker で選ばれた色をワードへ反映する（改修）。 */
        private void applyPickedColor(Color color) {
            String word = colorTargetWord;
            if (updatingColor || color == null || word == null) {
                return;
            }
            // パレットを閉じる処理の途中で一覧セルを作り直さないよう、次パルスで反映する
            Platform.runLater(() -> {
                vm.setLinterWordColor(word, color);
                if (search.isLinterOn()) {
                    search.lint(vm.getLinterWords());
                }
            });
        }

        /** ON/OFF をモデルへ反映し、リンタON中なら再検索する。 */
        private void toggleEnabled() {
            LinterWord item = getItem();
            if (item == null) {
                return;
            }
            vm.setLinterWordEnabled(item.getWord(), enabledCheck.isSelected());
            applyEnabledStyle(item.isEnabled());
            if (search.isLinterOn()) {
                search.lint(vm.getLinterWords());
            }
        }

        @Override
        protected void updateItem(LinterWord item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null);
                return;
            }
            Color color = item.getColor() == null ? Color.ORANGE : item.getColor();
            swatch.setFill(color);
            // 次のダブルクリックで現在色からパレットを開けるように同期する
            updatingColor = true;
            try {
                colorPicker.setValue(color);
            } finally {
                updatingColor = false;
            }
            word.setText(item.getWord());
            enabledCheck.setSelected(item.isEnabled());
            applyEnabledStyle(item.isEnabled());
            setGraphic(box);
        }

        /** OFFのワードはアイコン・色見本・ラベルを薄く表示する。 */
        private void applyEnabledStyle(boolean enabled) {
            double opacity = enabled ? 1.0 : 0.4;
            eye.setOpacity(opacity);
            swatch.setOpacity(opacity);
            word.setOpacity(opacity);
        }
    }
}
