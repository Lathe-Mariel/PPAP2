package com.ppap2.view;

import com.ppap2.model.LinterWord;
import com.ppap2.model.SearchHit;
import com.ppap2.viewmodel.MainViewModel;
import com.ppap2.viewmodel.SearchViewModel;

import javafx.beans.InvalidationListener;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

/**
 * 検索・リンタ検索パネル（仕様3 検索 / 仕様16 リンタ検索）。
 *
 * <p>通常検索（検索語入力・次候補・前候補・オプション）と
 * リンタワード管理（追加・削除・ワード色設定・リンタ実行）を行う。
 * リンタのハイライトはPDFへ保存されない（アプリ設定のみ）。</p>
 *
 * <p>改修: パネル右上の「×」ボタンでパネルを非表示にする。</p>
 */
public final class SearchPanelView {

    private static final int LINT_LIST_ROWS = 4;

    private final MainViewModel vm;
    private final SearchViewModel search;
    private final VBox node;
    private final TextField searchField;
    private final Label resultLabel;
    private final Label lintCountLabel;

    public SearchPanelView(MainViewModel vm, Runnable onClose) {
        this.vm = vm;
        this.search = vm.getSearch();
        this.node = new VBox(6);
        node.getStyleClass().add("search-panel");
        // パネル右上の「×」閉じボタン（改修）
        node.getChildren().add(PanelHeader.closeRow(onClose));

        // ----------------------------------------------------------- 検索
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
        // オプション変更時は即座に検索し直す（リンタはONのときのみ）
        InvalidationListener optionListener = obs -> {
            search.search();
            if (search.isLinterOn()) {
                search.lint(vm.getLinterWords());
            }
        };
        caseBox.selectedProperty().addListener(optionListener);
        widthBox.selectedProperty().addListener(optionListener);

        VBox searchSection = section("検索", searchField, searchRow, caseBox, widthBox);

        // ---------------------------------------------------------- リンタ
        ListView<LinterWord> wordList = new ListView<>();
        wordList.getStyleClass().add("linter-word-list");
        wordList.setPrefHeight(LINT_LIST_ROWS * 26);
        wordList.setMinHeight(100);
        wordList.setItems(vm.getLinterWords());
        wordList.setCellFactory(v -> new LinterWordCell());

        ColorPicker colorPicker = new ColorPicker();
        colorPicker.getStyleClass().add("linter-color-picker");
        colorPicker.setPrefWidth(90);
        colorPicker.valueProperty().addListener((o, ov, nv) -> {
            LinterWord selected = wordList.getSelectionModel().getSelectedItem();
            if (selected != null && nv != null) {
                vm.setLinterWordColor(selected.getWord(), nv);
                if (search.isLinterOn()) {
                    search.lint(vm.getLinterWords());
                }
            }
        });
        Button removeButton = new Button("削除");
        removeButton.getStyleClass().add("linter-button");
        removeButton.setOnAction(e -> {
            LinterWord selected = wordList.getSelectionModel().getSelectedItem();
            if (selected != null) {
                vm.removeLinterWord(selected.getWord());
                if (search.isLinterOn()) {
                    search.lint(vm.getLinterWords());
                }
            }
        });
        HBox colorRow = new HBox(4, colorPicker, removeButton);
        colorRow.setAlignment(Pos.CENTER_LEFT);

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

        VBox lintSection = section("リンタ（表記統一確認）",
                wordList, colorRow, addRow, lintButton, lintCountLabel);

        node.getChildren().addAll(searchSection, lintSection);

        // 結果件数・ヒット数の表示更新
        search.getResults().addListener((ListChangeListener<SearchHit>) c -> updateResultLabel());
        search.currentHitProperty().addListener((o, ov, nv) -> updateResultLabel());
        search.getLinterHits().addListener((ListChangeListener<SearchHit>) c ->
                lintCountLabel.setText(search.getLinterHits().size() + " 件"));
        // ワード一覧の変化（Preferences再読込による置換）でセルの選択を維持する
        updateResultLabel();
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

    private void updateResultLabel() {
        int total = search.getResults().size();
        if (total == 0) {
            resultLabel.setText("");
            return;
        }
        int index = search.getResults().indexOf(search.getCurrentHit());
        resultLabel.setText((index < 0 ? 0 : index + 1) + " / " + total + " 件");
    }

    private static VBox section(String title, Node... children) {
        Label header = new Label(title);
        header.getStyleClass().add("panel-section-header");
        VBox box = new VBox(4, header);
        box.getStyleClass().add("search-section");
        box.getChildren().addAll(children);
        VBox.setMargin(box, new Insets(0, 0, 4, 0));
        return box;
    }

    public Node getNode() {
        return node;
    }

    /** ワードと色見本を並べるリンタワードのセル。 */
    private static final class LinterWordCell extends ListCell<LinterWord> {

        private final HBox box;
        private final Rectangle swatch;
        private final Label word;

        LinterWordCell() {
            getStyleClass().add("linter-word-cell");
            box = new HBox(6);
            box.setAlignment(Pos.CENTER_LEFT);
            swatch = new Rectangle(10, 10);
            word = new Label();
            word.getStyleClass().add("linter-word-label");
            Region filler = new Region();
            HBox.setHgrow(filler, Priority.ALWAYS);
            box.getChildren().addAll(swatch, word, filler);
            setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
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
            word.setText(item.getWord());
            setGraphic(box);
        }
    }
}
