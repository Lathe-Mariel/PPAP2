package com.ppap2.view;

import com.ppap2.model.LinterWord;
import com.ppap2.model.SearchHit;
import com.ppap2.viewmodel.MainViewModel;
import com.ppap2.viewmodel.SearchViewModel;

import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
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
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;

/**
 * 検索・リンタ検索パネル（仕様3 検索 / 仕様16 リンタ検索）。
 *
 * <p>通常検索（検索語入力・次候補・前候補・オプション）と
 * リンタワード管理（追加・右クリックメニューで削除・ワード色設定・リンタ実行）を行う。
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

        VBox lintSection = section("リンタ検索対象",
                wordList, addRow, lintButton, lintCountLabel);

        node.getChildren().addAll(searchSection, lintSection);

        // 結果件数・ヒット数の表示更新
        search.getResults().addListener((ListChangeListener<SearchHit>) c -> updateResultLabel());
        search.currentHitProperty().addListener((o, ov, nv) -> updateResultLabel());
        search.getLinterHits().addListener((ListChangeListener<SearchHit>) c ->
                lintCountLabel.setText(search.getLinterHits().size() + " 件"));
        // ワード一覧の変化（Preferences再読込による置換）でセルの選択を維持する
        updateResultLabel();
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
