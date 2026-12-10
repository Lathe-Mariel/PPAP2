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

import java.io.File;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ppap2.adapter.AppPreferences;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.viewmodel.MainViewModel;
import com.ppap2.viewmodel.PageEditorViewModel;
import com.ppap2.viewmodel.PdfViewerViewModel;
import com.ppap2.viewmodel.ThumbnailViewModel;
import com.ppap2.viewmodel.ViewerState;

import javafx.animation.PauseTransition;
import javafx.beans.binding.Bindings;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.ListChangeListener;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelReader;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;
import javafx.scene.input.Dragboard;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.TransferMode;
import javafx.scene.Node;
import javafx.geometry.Insets;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import javafx.util.Duration;

/**
 * アプリケーションのメインウィンドウ。
 * メニューバー・ツールバー・サムネイル・PDFビューア（分割対応）・ステータスバーで構成する。
 */
public class MainView {

    private static final double[] ZOOM_PRESETS = {0.25, 0.5, 1.0, 1.5, 2.0, 4.0};

    /** 右サイドパネルの幅（PDF表示側の分割比率の既定値・改修）。 */
    private static final double DEFAULT_MAIN_DIVIDER = 0.78;
    /** 右サイドパネルの初期幅として許容する範囲（px・改修）。 */
    private static final double MIN_RIGHT_PANEL_WIDTH = 260;
    private static final double MAX_RIGHT_PANEL_WIDTH = 380;
    /** 右サイドパネルの高さ比率を永続化するときのパネル識別子（改修）。 */
    private static final String PANEL_SEARCH = "search";
    private static final String PANEL_WORK_LIST = "workList";
    private static final String PANEL_REDLINE_LIST = "redlineList";
    /** ディバイダーのドラッグ中に連続で保存しないための待ち時間（ms・改修）。 */
    private static final double DIVIDER_SAVE_DELAY_MS = 500;

    private final Stage stage;
    private final MainViewModel vm;
    private final BorderPane root;
    /** メニューバー右端のページ・ズーム表示（改修: ステータスバー廃止）。 */
    private final PageZoomIndicatorView pageZoom;
    private final PdfViewerView viewerA;
    private final PdfViewerView viewerB;
    private final SplitPane splitPane;
    private final HBox splitControlBar;
    private final ThumbnailPanelView thumbnailPanel;
    private final ToolPanelView toolPanel;
    private final SearchPanelView searchPanel;
    /** 作業一覧パネル（改修。開いてから編集した項目。デフォルト表示）。 */
    private final AnnotationListView workList;
    /** 赤入れ一覧パネル（改修。デフォルト非表示）。 */
    private final AnnotationListView redlineList;
    /** AI校正の実行内容を表示するターミナル（改修）。 */
    private AiTerminalWindow aiTerminalWindow;
    /** 右サイドのパネルを束ねる SplitPane（表示切替で項目を増減）。 */
    private final SplitPane rightPanel;
    /** PDF表示領域と右サイドパネルの幅を調整する横方向 SplitPane（改修）。 */
    private final SplitPane mainSplit;
    /** メイン領域の分割位置（PDF表示側の比率。0〜1、未設定は -1）。 */
    private double mainDividerPosition;
    /** 右サイドパネル内の各パネルの高さ比率（識別子→比率・改修）。 */
    private final Map<String, Double> rightPanelWeights = new HashMap<>();
    /** プログラム側で分割位置を設定している間は、ユーザー操作として保存しない（改修）。 */
    private boolean updatingDividerPositions;
    /** ディバイダー操作の終了後にまとめて保存するタイマー（改修）。 */
    private final PauseTransition dividerSaveDelay =
            new PauseTransition(Duration.millis(DIVIDER_SAVE_DELAY_MS));
    private CheckMenuItem searchPanelItem;
    private CheckMenuItem workListItem;
    private CheckMenuItem redlineListItem;
    private final Menu recentMenu;
    private final ThumbnailViewModel thumbnailVm = new ThumbnailViewModel();

    public MainView(Stage stage) {
        this.stage = stage;
        this.vm = new MainViewModel();

        root = new BorderPane();
        root.getStyleClass().add("main-view");
        // 改修: アプリ全体の文字サイズを適用する（CSSは em で相対指定）
        applyUiFontSize(AppPreferences.loadUiFontSize());

        pageZoom = new PageZoomIndicatorView();

        viewerA = new PdfViewerView(vm, vm.getViewer().getViewA(), true);
        viewerB = new PdfViewerView(vm, vm.getViewer().getViewB(), false);

        splitPane = new SplitPane();
        splitPane.getStyleClass().add("pdf-split");
        splitPane.setOrientation(javafx.geometry.Orientation.VERTICAL);
        splitPane.getItems().add(viewerA.getNode());

        splitControlBar = buildSplitControlBar();

        VBox centerBox = new VBox();
        centerBox.getStyleClass().add("viewer-center");
        centerBox.getChildren().addAll(splitControlBar, splitPane);
        VBox.setVgrow(splitPane, Priority.ALWAYS);

        toolPanel = new ToolPanelView(vm.getToolPanel(), vm.getUndoRedo());
        // 「×」閉じボタン → メニュー項目を非選択に（updateRightPanel 経由で非表示）
        searchPanel = new SearchPanelView(vm, () -> searchPanelItem.setSelected(false));
        // コメント一覧に代えて作業一覧を常時表示する（改修）
        workList = new AnnotationListView(vm, vm.getWorkItems(), "作業一覧",
                "（まだ編集した項目はありません）", () -> workListItem.setSelected(false));
        redlineList = new AnnotationListView(vm, vm.getRedlines(), "赤入れ一覧",
                "（追記された項目はありません）", () -> redlineListItem.setSelected(false),
                true);
        // 右サイドパネルは境界線（ディバイダー）をドラッグして
        // 検索パネル・作業一覧・赤入れ一覧の大きさを調整できるよう SplitPane にする。
        // パネルの表示/非表示は updateRightPanel() で SplitPane の項目を増減して反映する。
        rightPanel = new SplitPane();
        rightPanel.getStyleClass().add("right-side-panel");
        rightPanel.setOrientation(javafx.geometry.Orientation.VERTICAL);
        ((javafx.scene.layout.Region) searchPanel.getNode()).setMinHeight(120);
        ((javafx.scene.layout.Region) workList.getNode()).setMinHeight(100);
        ((javafx.scene.layout.Region) redlineList.getNode()).setMinHeight(100);
        // 改修: 前回終了時の各パネルの高さ比率を復元する
        rightPanelWeights.put(PANEL_SEARCH,
                AppPreferences.loadRightPanelWeight(PANEL_SEARCH, 1.0));
        rightPanelWeights.put(PANEL_WORK_LIST,
                AppPreferences.loadRightPanelWeight(PANEL_WORK_LIST, 1.0));
        rightPanelWeights.put(PANEL_REDLINE_LIST,
                AppPreferences.loadRightPanelWeight(PANEL_REDLINE_LIST, 1.0));
        HBox centerHolder = new HBox(toolPanel.getNode(), centerBox);
        centerHolder.getStyleClass().add("center-holder");
        HBox.setHgrow(centerBox, Priority.ALWAYS);

        // 改修: PDF表示領域と右サイドパネルの幅をディバイダーのドラッグで調整できるようにする。
        // 右パネルの幅はウィンドウのリサイズに追従させず（ビューア側を伸縮）、
        // 分割位置は終了時に永続化して次回起動時に復元する。
        mainDividerPosition = AppPreferences.loadMainDividerPosition();
        mainSplit = new SplitPane();
        mainSplit.getStyleClass().add("main-split");
        mainSplit.setOrientation(javafx.geometry.Orientation.HORIZONTAL);
        mainSplit.getItems().addAll(centerHolder, rightPanel);
        SplitPane.setResizableWithParent(rightPanel, Boolean.FALSE);
        // レイアウト確定前は保存値（未設定なら既定比率）で初期化しておく
        mainSplit.setDividerPositions(mainDividerPosition > 0
                ? mainDividerPosition : DEFAULT_MAIN_DIVIDER);
        // 実際の幅が決まったら、右パネルの推奨幅に合う分割位置を適用する
        mainSplit.widthProperty().addListener(new ChangeListener<Number>() {
            @Override
            public void changed(ObservableValue<? extends Number> observable,
                    Number oldWidth, Number newWidth) {
                if (newWidth.doubleValue() > 0) {
                    mainSplit.widthProperty().removeListener(this);
                    applyMainDivider();
                }
            }
        });
        installDividerPersistence();

        thumbnailPanel = new ThumbnailPanelView(vm, thumbnailVm);
        recentMenu = new Menu("最近開いたファイル");

        // 改修: ステータスバーを廃止し、ページ・ズーム表示をメニューバーの右端へ移す
        MenuBar menuBar = buildMenuBar();
        Region menuSpacer = new Region();
        HBox.setHgrow(menuSpacer, Priority.ALWAYS);
        HBox topBar = new HBox(menuBar, menuSpacer, pageZoom.getNode());
        topBar.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        topBar.getStyleClass().add("menu-bar-row");
        // 改修: 青文字テキストボックスの数を「#」の連なりでアプリ上部バーの中央に表示する。
        // アプリの幅（上部バー全体）に対してセンタリングするため、StackPane で重ねる。
        Label blueCountLabel = new Label();
        blueCountLabel.getStyleClass().add("blue-text-count");
        blueCountLabel.setMouseTransparent(true);
        blueCountLabel.textProperty().bind(Bindings.createStringBinding(() -> {
            int count = vm.getBlueTextCount();
            return count > 0 ? "#".repeat(count) : "";
        }, vm.blueTextCountProperty()));
        StackPane topBarArea = new StackPane(topBar, blueCountLabel);
        StackPane.setAlignment(blueCountLabel, javafx.geometry.Pos.CENTER);
        root.setTop(topBarArea);
        root.setCenter(mainSplit);
        // デフォルトでサムネイル表示はOFF（managed も落として領域をビューアへ譲る）
        thumbnailPanel.getNode().setVisible(false);
        thumbnailPanel.getNode().setManaged(false);
        root.setLeft(thumbnailPanel.getNode());

        // メニュー構築（CheckMenuItem 生成）後の初期パネル構成を反映する
        updateRightPanel();

        bindState();
        installDragAndDrop();
        installEditShortcuts();
        // Xeyes（改修）: Xeyesボタンは他のツールとは連携しない単独のON/OFF。
        // ON/OFFの切り替え（カーソルの隠蔽と2倍矢印の表示）は XeyesCursor が
        // シーンに対して行う（App.start でシーンへ attach する）
        stage.titleProperty().bind(Bindings.createStringBinding(() -> {
            // 改修: AI校正の応答待ち中は、既存のタイトル（ファイル名）の右側に
            // 生成 AI の支援を受けていることを追加表示する（待っている間も通常作業は可能）
            Path file = vm.getCurrentFile();
            String mod = vm.isModified() ? " *" : "";
            String title = file == null ? "PPAP2 - PDF校正・レビュー"
                    : "PPAP2 - " + file.getFileName() + mod;
            return vm.isAiWorking()
                    ? title + " - Notification Aided by Generative Artificial Intelligence"
                    : title;
        }, vm.currentFileProperty(), vm.modifiedProperty(), vm.aiWorkingProperty()));

        // 改修: AI校正の設定不足・実行失敗をエラーダイアログで知らせる
        vm.aiErrorMessageProperty().addListener((o, ov, nv) -> {
            if (nv == null || nv.isBlank()) {
                return;
            }
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.initOwner(stage);
            alert.setTitle("AI校正");
            alert.setHeaderText(null);
            alert.setContentText(nv);
            alert.showAndWait();
            vm.clearAiErrorMessage();
        });

        // 改修: AI校正を実行するターミナルウィンドウを表示する
        // （設定の「ターミナルを表示」が OFF のときは表示しない）
        vm.aiTerminalSessionProperty().addListener((o, ov, session) -> {
            if (session == null) {
                return;
            }
            if (!session.isTerminalVisible()) {
                // 前回の実行で開いていたターミナルも閉じる
                closeAiTerminal();
                return;
            }
            if (aiTerminalWindow != null) {
                aiTerminalWindow.close();
            }
            aiTerminalWindow = new AiTerminalWindow(stage, session);
            aiTerminalWindow.show();
        });

        // 改修: 未保存の変更がある状態で終了しようとしたら確認する
        stage.setOnCloseRequest(e -> {
            if (!confirmCloseOrSave("終了")) {
                e.consume();
                return;
            }
            vm.close();
            closeAiTerminal();
        });
        // 改修: PDF表示領域と右サイドパネルの分割位置、および右サイドパネル内の
        // 各パネルの高さを終了時に永続化する
        // （閉じる確認でキャンセルした場合は WINDOW_HIDING が発火しない）
        stage.addEventHandler(WindowEvent.WINDOW_HIDING, e -> {
            dividerSaveDelay.stop();
            persistDividerSizes();
        });
    }

    public BorderPane getRoot() {
        return root;
    }

    /** AI校正ターミナルを閉じる（改修）。 */
    private void closeAiTerminal() {
        if (aiTerminalWindow != null) {
            aiTerminalWindow.close();
            aiTerminalWindow = null;
        }
    }

    /** アプリ全体のUI基準文字サイズ（px）を適用する（改修）。 */
    private void applyUiFontSize(int size) {
        root.setStyle("-fx-font-size: " + size + "px;");
    }

    // ---------------------------------------------------------------- menus

    private MenuBar buildMenuBar() {
        Menu fileMenu = new Menu("ファイル");

        MenuItem openItem = new MenuItem("開く...");
        openItem.setAccelerator(KeyCombination.keyCombination("Ctrl+O"));
        openItem.setOnAction(e -> showOpenFileChooser());

        // 改修: 赤入れされた別PDFを参照オーバレイとして読み込む。
        // 読み込んだPDFは表示専用で、書き出しは行わない。
        MenuItem loadReferenceOverlayItem = new MenuItem("参照オーバレイにPDFを読み込み...");
        loadReferenceOverlayItem.disableProperty().bind(
                vm.getViewer().documentProperty().isNull());
        loadReferenceOverlayItem.setOnAction(e -> {
            Path file = choosePdfFile("参照オーバレイに読み込むPDFを選択");
            if (file != null) {
                vm.loadReferenceOverlay(file);
            }
        });

        MenuItem saveItem = new MenuItem("上書き保存");
        saveItem.setAccelerator(KeyCombination.keyCombination("Ctrl+S"));
        saveItem.disableProperty().bind(vm.currentFileProperty().isNull());
        // 改修: 保存に失敗したら（他のアプリがファイルを開いている等）エラーダイアログを出す
        saveItem.setOnAction(e -> {
            if (!vm.save()) {
                showSaveErrorAlert(null);
            }
        });

        MenuItem saveAsItem = new MenuItem("名前を付けて保存...");
        saveAsItem.disableProperty().bind(vm.getViewer().documentProperty().isNull());
        saveAsItem.setOnAction(e -> showSaveFileChooser());

        // 開いているPDFを閉じる（アプリは終了しない）。文書が無いときは無効化。
        MenuItem closePdfItem = new MenuItem("PDFを閉じる");
        closePdfItem.setAccelerator(KeyCombination.keyCombination("Ctrl+W"));
        closePdfItem.disableProperty().bind(vm.getViewer().documentProperty().isNull());
        // 改修: 未保存の変更がある状態で閉じようとしたら確認する
        closePdfItem.setOnAction(e -> {
            if (confirmCloseOrSave("閉じる")) {
                vm.closeDocument();
            }
        });

        MenuItem exitItem = new MenuItem("終了");
        exitItem.setOnAction(e -> {
            if (confirmCloseOrSave("終了")) {
                vm.close();
                closeAiTerminal();
                stage.close();
            }
        });

        fileMenu.getItems().addAll(openItem, loadReferenceOverlayItem, recentMenu,
                new SeparatorMenuItem(), saveItem, saveAsItem, closePdfItem,
                new SeparatorMenuItem(), exitItem);

        Menu editMenu = new Menu("編集");

        MenuItem undoItem = new MenuItem("元に戻す");
        undoItem.disableProperty().bind(vm.getUndoRedo().canUndoProperty().not());
        undoItem.setOnAction(e -> vm.getUndoRedo().undo());

        MenuItem redoItem = new MenuItem("やり直し");
        redoItem.disableProperty().bind(vm.getUndoRedo().canRedoProperty().not());
        redoItem.setOnAction(e -> vm.getUndoRedo().redo());

        // アノテーションオブジェクトのコピー／切り取り／貼り付け（改修）
        MenuItem cutItem = new MenuItem("切り取り");
        cutItem.disableProperty().bind(
                Bindings.isEmpty(vm.getAnnotations().getSelection()));
        cutItem.setOnAction(e -> vm.cutAnnotations());

        MenuItem copyItem = new MenuItem("コピー");
        copyItem.disableProperty().bind(
                Bindings.isEmpty(vm.getAnnotations().getSelection()));
        copyItem.setOnAction(e -> vm.copyAnnotations());

        MenuItem pasteItem = new MenuItem("貼り付け");
        pasteItem.disableProperty().bind(
                vm.getViewer().documentProperty().isNull()
                        .or(vm.getAnnotations().clipboardHasContentProperty().not()));
        pasteItem.setOnAction(e -> vm.pasteAnnotations());

        MenuItem deleteItem = new MenuItem("削除");
        // 改修: 編集レイヤに加え、参照オーバレイ・AI校正レイヤの選択も削除できる
        deleteItem.disableProperty().bind(
                Bindings.isEmpty(vm.getAnnotations().getSelection())
                        .and(Bindings.isEmpty(vm.getReferenceSelection()))
                        .and(Bindings.isEmpty(vm.getAiSelection())));
        deleteItem.setOnAction(e -> deleteSelection());

        editMenu.getItems().addAll(undoItem, redoItem,
                new SeparatorMenuItem(), cutItem, copyItem, pasteItem,
                new SeparatorMenuItem(), deleteItem);

        // ページ編集（仕様21: 各操作 = 1 Undo）
        Menu pageMenu = new Menu("ページ");
        pageMenu.disableProperty().bind(vm.getViewer().documentProperty().isNull());

        MenuItem insertBlankItem = new MenuItem("空白ページを挿入");
        insertBlankItem.setOnAction(e -> vm.getPageEditor().insertBlankPageAfterCurrent());

        MenuItem deletePageItem = new MenuItem("現在ページを削除");
        deletePageItem.setOnAction(e -> vm.getPageEditor().deleteCurrentPage());

        MenuItem rotateLeftItem = new MenuItem("左90°回転");
        rotateLeftItem.setOnAction(e -> vm.getPageEditor().rotateCurrentPage(-90));

        MenuItem rotateRightItem = new MenuItem("右90°回転");
        rotateRightItem.setOnAction(e -> vm.getPageEditor().rotateCurrentPage(90));

        MenuItem duplicatePageItem = new MenuItem("現在ページを複製");
        duplicatePageItem.setOnAction(e -> vm.getPageEditor().duplicateCurrentPage());

        Menu insertPdfMenu = new Menu("他PDFを挿入");
        insertPdfMenu.getItems().addAll(
                insertPdfItem("現在ページの前...", PageEditorViewModel.InsertPosition.BEFORE),
                insertPdfItem("現在ページの後...", PageEditorViewModel.InsertPosition.AFTER),
                insertPdfItem("先頭...", PageEditorViewModel.InsertPosition.TOP),
                insertPdfItem("末尾...", PageEditorViewModel.InsertPosition.BOTTOM));

        MenuItem mergeItem = new MenuItem("PDFを結合...");
        mergeItem.setOnAction(e -> {
            Path file = choosePdfFile("結合するPDFを選択");
            if (file != null) {
                vm.getPageEditor().mergePdf(file);
            }
        });

        MenuItem splitPdfItem = new MenuItem("PDFを分割...");
        splitPdfItem.setOnAction(e -> showSplitDialog());

        pageMenu.getItems().addAll(insertBlankItem, deletePageItem,
                new SeparatorMenuItem(), rotateLeftItem, rotateRightItem, duplicatePageItem,
                new SeparatorMenuItem(), insertPdfMenu, new SeparatorMenuItem(),
                mergeItem, splitPdfItem);

        Menu viewMenu = new Menu("表示");
        // 改修: ズームの項目は全て「ズーム」サブメニューにまとめる
        Menu zoomMenu = new Menu("ズーム");
        zoomMenu.getItems().addAll(buildZoomMenuItems());
        viewMenu.getItems().add(zoomMenu);
        viewMenu.getItems().add(new SeparatorMenuItem());

        ToggleGroup layoutGroup = new ToggleGroup();
        for (PdfViewerViewModel.PageLayout layout : PdfViewerViewModel.PageLayout.values()) {
            RadioMenuItem item = new RadioMenuItem(layoutName(layout));
            item.setToggleGroup(layoutGroup);
            // selected を一方向 bind すると、クリック時の ContextMenuContent#doSelect の
            // setSelected(true) が「A bound value cannot be set」で失敗し、
            // onAction まで到達しない（表示方式が切り替えられない）。
            // そのためモデル→UI の同期はリスナーで行う。
            item.setOnAction(e -> vm.getViewer().setPageLayout(layout));
            vm.getViewer().pageLayoutProperty().addListener((o, ov, nv) ->
                    item.setSelected(nv == layout));
            item.setSelected(vm.getViewer().getPageLayout() == layout);
            viewMenu.getItems().add(item);
        }
        viewMenu.getItems().add(new SeparatorMenuItem());

        CheckMenuItem thumbnailItem = new CheckMenuItem("サムネイル");
        thumbnailItem.setSelected(false);
        // managed も落とさないと BorderPane が領域を確保し続け、グレーの空き領域が残る
        thumbnailItem.selectedProperty().addListener((o, ov, nv) -> {
            thumbnailPanel.getNode().setVisible(nv);
            thumbnailPanel.getNode().setManaged(nv);
        });
        viewMenu.getItems().add(thumbnailItem);

        CheckMenuItem splitItem = new CheckMenuItem("分割");
        splitItem.selectedProperty().bindBidirectional(vm.getViewer().splitModeProperty());
        viewMenu.getItems().add(splitItem);

        // 右サイドパネルの表示切替。非表示のパネルは SplitPane の項目から外し、
        // 残りのパネルがその領域を上下に広げて使う。表示状態は永続化する（改修）。
        searchPanelItem = new CheckMenuItem("検索パネル");
        searchPanelItem.setSelected(AppPreferences.loadShowSearchPanel());
        searchPanelItem.selectedProperty().addListener((o, ov, nv) -> {
            updateRightPanel();
            persistPanelVisibility();
        });
        viewMenu.getItems().add(searchPanelItem);

        // コメント一覧を削除し、作業一覧をデフォルト表示する（改修）
        workListItem = new CheckMenuItem("作業一覧");
        workListItem.setSelected(AppPreferences.loadShowWorkList());
        workListItem.selectedProperty().addListener((o, ov, nv) -> {
            updateRightPanel();
            persistPanelVisibility();
        });
        viewMenu.getItems().add(workListItem);

        // 赤入れ一覧（改修）: PDFに追記した全項目の一覧。デフォルトは非表示。
        redlineListItem = new CheckMenuItem("赤入れ一覧");
        redlineListItem.setSelected(AppPreferences.loadShowRedlineList());
        redlineListItem.selectedProperty().addListener((o, ov, nv) -> {
            updateRightPanel();
            persistPanelVisibility();
        });
        viewMenu.getItems().add(redlineListItem);
        // 「赤入れ一覧」と「参照オーバレイ」の間に区切り線を入れる（改修）
        viewMenu.getItems().add(new SeparatorMenuItem());

        // 参照オーバレイ（読み込んだ別PDFの annotation）の表示切替（改修）
        CheckMenuItem referenceOverlayItem = new CheckMenuItem("参照オーバレイ");
        referenceOverlayItem.selectedProperty().bindBidirectional(
                vm.getViewer().referenceOverlayVisibleProperty());
        referenceOverlayItem.selectedProperty().addListener((o, ov, nv) -> {
            // 非表示にしたら、見えない参照オブジェクトの選択は解除する
            if (!nv) {
                vm.getReferenceSelection().clear();
            }
        });
        viewMenu.getItems().add(referenceOverlayItem);

        // AI校正レイヤ（AI校正結果の透過ウィンドウ）の表示切替（改修）
        CheckMenuItem aiReviewOverlayItem = new CheckMenuItem("AI校正レイヤ");
        aiReviewOverlayItem.selectedProperty().bindBidirectional(
                vm.getViewer().aiReviewVisibleProperty());
        aiReviewOverlayItem.selectedProperty().addListener((o, ov, nv) -> {
            // 非表示にしたら、見えないAI校正オブジェクトの選択は解除する
            if (!nv) {
                vm.getAiSelection().clear();
            }
        });
        viewMenu.getItems().add(aiReviewOverlayItem);

        // 設定メニュー（改修: 設定ダイアログを開く）
        Menu settingsMenu = new Menu("設定");
        MenuItem settingsItem = new MenuItem("設定...");
        settingsItem.setOnAction(e -> {
            new SettingsDialog(stage, vm.getToolPanel(), this::applyUiFontSize)
                    .showAndApply();
            // 参照オーバレイのウィンドウ色など、設定の変更を即座に反映する（改修）
            vm.refreshOverlayLayers();
            // 改修: 青色判定範囲の変更をタイトルバーの件数へ反映する
            vm.refreshBlueTextCount();
        });
        settingsMenu.getItems().add(settingsItem);

        // 拡張メニュー（改修: AI校正）
        Menu extensionMenu = new Menu("拡張");
        MenuItem aiProofreadItem = new MenuItem("AI校正");
        aiProofreadItem.setOnAction(e -> vm.startAiProofreading());
        // 応答待ちの間は再実行できないようにする（通常作業は可能）
        aiProofreadItem.disableProperty().bind(vm.aiWorkingProperty());

        extensionMenu.getItems().add(aiProofreadItem);

        // 実行中は項目名を「AI校正実行中」にし、文字色を灰色にする（改修）
        vm.aiWorkingProperty().addListener((o, ov, nv) -> {
            aiProofreadItem.setText(nv ? "AI校正実行中" : "AI校正");
            aiProofreadItem.setStyle(nv ? "-fx-text-fill: #808080;" : "");
        });

        Menu helpMenu = new Menu("ヘルプ");
        // 一般的な校正記号の一覧をポップアップ表示する（改修）
        MenuItem proofreadingMarksItem = new MenuItem("校正記号を表示（α）");
        proofreadingMarksItem.setOnAction(e -> ProofreadingMarksView.show(stage));
        helpMenu.getItems().add(proofreadingMarksItem);

        // ユーザマニュアル（Markdown）をポップアップ表示する（改修）
        MenuItem userManualItem = new MenuItem("ユーザマニュアル（β）");
        userManualItem.setOnAction(e -> UserManualView.show(stage));
        helpMenu.getItems().add(userManualItem);

        MenuItem aboutItem = new MenuItem("バージョン情報");
        aboutItem.setOnAction(e -> {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle("PPAP2");
            alert.setHeaderText("PPAP2");
            alert.setContentText("現在のバージョンは0.1\n\n"
                    + "Java 21 + JavaFX + Apache PDFBox\n\n"
                    + "PPAP2はApache License 2.0で提供されています\n\n"
                    + "https://www.apache.org/licenses/LICENSE-2.0.txt");
            alert.initOwner(stage);
            alert.showAndWait();
        });
        helpMenu.getItems().add(aboutItem);

        // 改修: スプラッシュウィンドウを表示（クリックで閉じる）
        MenuItem splashItem = new MenuItem("スプラッシュウィンドウを表示");
        splashItem.setOnAction(e -> SplashView.showFromMenu());
        helpMenu.getItems().add(splashItem);

        MenuBar menuBar = new MenuBar();
        menuBar.getMenus().addAll(fileMenu, editMenu, pageMenu, viewMenu,
                settingsMenu, extensionMenu, helpMenu);
        return menuBar;
    }

    /** 他PDF挿入のメニュー項目（ファイル選択 → 指定位置へ挿入）。 */
    private MenuItem insertPdfItem(String label, PageEditorViewModel.InsertPosition position) {
        MenuItem item = new MenuItem(label);
        item.setOnAction(e -> {
            Path file = choosePdfFile("挿入するPDFを選択");
            if (file != null) {
                vm.getPageEditor().insertPdf(file, position);
            }
        });
        return item;
    }

    /** PDF選択ダイアログ。キャンセル時は null を返す。 */
    private Path choosePdfFile(String title) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("PDFファイル (*.pdf)", "*.pdf"));
        if (vm.getCurrentFile() != null) {
            Path dir = vm.getCurrentFile().toAbsolutePath().getParent();
            if (dir != null) {
                chooser.setInitialDirectory(dir.toFile());
            }
        }
        File file = chooser.showOpenDialog(stage);
        return file == null ? null : file.toPath();
    }

    /** PDF分割ダイアログ（範囲入力 → 保存先選択 → 分割実行、仕様21）。 */
    private void showSplitDialog() {
        int pageCount = vm.getViewer().getPageCount();
        if (pageCount < 2) {
            showInfoAlert("分割には2ページ以上の文書が必要です。");
            return;
        }
        TextField fromField = new TextField("1");
        TextField toField = new TextField(String.valueOf(pageCount));
        fromField.setPrefWidth(64);
        toField.setPrefWidth(64);
        GridPane grid = new GridPane();
        grid.getStyleClass().add("split-dialog-grid");
        grid.setHgap(8);
        grid.setVgap(8);
        grid.add(new Label("開始ページ (1〜" + pageCount + "):"), 0, 0);
        grid.add(fromField, 1, 0);
        grid.add(new Label("終了ページ:"), 0, 1);
        grid.add(toField, 1, 1);

        Alert dialog = new Alert(Alert.AlertType.CONFIRMATION);
        dialog.setTitle("PDFを分割");
        dialog.setHeaderText("指定範囲を別ファイルへ保存し、現在の文書からは除去します");
        dialog.getDialogPane().setContent(grid);
        dialog.initOwner(stage);
        dialog.showAndWait().ifPresent(button -> {
            if (button != ButtonType.OK) {
                return;
            }
            int from;
            int to;
            try {
                from = Integer.parseInt(fromField.getText());
                to = Integer.parseInt(toField.getText());
            } catch (NumberFormatException ex) {
                showInfoAlert("ページ番号は数値で入力してください。");
                return;
            }
            if (from < 1 || to < from || to > pageCount) {
                showInfoAlert("範囲は 1〜" + pageCount
                        + " 内で 開始≦終了 となるように指定してください。");
                return;
            }
            FileChooser chooser = new FileChooser();
            chooser.setTitle("分割先の保存先");
            chooser.getExtensionFilters().add(
                    new FileChooser.ExtensionFilter("PDFファイル (*.pdf)", "*.pdf"));
            if (vm.getCurrentFile() != null) {
                Path dir = vm.getCurrentFile().toAbsolutePath().getParent();
                if (dir != null) {
                    chooser.setInitialDirectory(dir.toFile());
                }
            }
            File target = chooser.showSaveDialog(stage);
            if (target != null) {
                vm.getPageEditor().splitPdf(from - 1, to - 1, target.toPath());
            }
        });
    }

    private void showInfoAlert(String message) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle("PPAP2");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.initOwner(stage);
        alert.showAndWait();
    }

    /**
     * 未保存の変更がある場合、操作を続行してよいか確認する（改修）。
     *
     * <p>アプリの終了・PDFを閉じる・別のPDFを開く直前に呼ぶ。変更が無ければ
     * 何も表示せず true。変更がある場合は「保存して続行 / 保存せずに続行 /
     * キャンセル」を選ばせ、保存に失敗した場合は操作を中止する。</p>
     *
     * @param action 操作名（「終了」「閉じる」「開く」）
     * @return true = 操作を続行してよい / false = 中止
     */
    private boolean confirmCloseOrSave(String action) {
        if (!vm.isModified()) {
            return true;
        }
        Path file = vm.getCurrentFile();
        String name = file == null ? "このPDF" : file.getFileName().toString();
        ButtonType saveButton = new ButtonType("保存して" + action, ButtonBar.ButtonData.YES);
        ButtonType discardButton = new ButtonType("保存せずに" + action, ButtonBar.ButtonData.NO);
        ButtonType cancelButton = new ButtonType("キャンセル", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.initOwner(stage);
        alert.setTitle("変更が保存されていません");
        alert.setHeaderText("変更が保存されていません");
        alert.setContentText("「" + name + "」に保存されていない変更があります。"
                + action + "前に保存しますか？");
        // 改修: 既定の「？」アイコンを question2.png に置き換える
        // （白い背景は透明にしてダイアログの背景色を見せる）
        Image iconImage = questionIcon();
        if (iconImage != null) {
            ImageView icon = new ImageView(iconImage);
            icon.setFitWidth(64);
            icon.setFitHeight(64);
            icon.setPreserveRatio(true);
            alert.getDialogPane().setGraphic(icon);
        }
        alert.getButtonTypes().setAll(saveButton, discardButton, cancelButton);
        alert.showAndWait();
        ButtonType result = alert.getResult();
        if (result == saveButton) {
            if (vm.save()) {
                return true;
            }
            showSaveErrorAlert("操作を中止しました。");
            return false;
        }
        return result == discardButton;
    }

    /** 「変更が保存されていません」ダイアログ用アイコン（白背景を透明化して1度だけ生成・改修）。 */
    private static Image questionIcon;

    /** ダイアログ用アイコンを返す（見つからなければ null・改修）。 */
    private static Image questionIcon() {
        if (questionIcon == null) {
            var url = MainView.class.getResource("/image/question2.png");
            if (url == null) {
                return null;
            }
            questionIcon = removeWhiteBackground(new Image(url.toExternalForm()));
        }
        return questionIcon;
    }

    /** 背景とみなす白の下限（RGB 各成分・改修）。 */
    private static final int WHITE_BACKGROUND_MIN = 250;

    /**
     * 画像の外周につながっている白い背景を透明にする（改修）。
     *
     * <p>アイコンの白い四角がダイアログの背景色から浮かないよう、画像の縁から
     * 連結している白だけを消す。ペンギンのおなかや目の白など、黒い輪郭に囲まれた
     * 白はそのまま残る。</p>
     */
    static Image removeWhiteBackground(Image source) {
        int width = (int) Math.round(source.getWidth());
        int height = (int) Math.round(source.getHeight());
        PixelReader reader = source.getPixelReader();
        if (reader == null || width <= 0 || height <= 0) {
            return source;
        }
        WritableImage result = new WritableImage(width, height);
        PixelWriter writer = result.getPixelWriter();
        writer.setPixels(0, 0, width, height, reader, 0, 0);

        boolean[] background = new boolean[width * height];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int x = 0; x < width; x++) {
            enqueueBackgroundPixel(reader, width, height, background, queue, x, 0);
            enqueueBackgroundPixel(reader, width, height, background, queue, x, height - 1);
        }
        for (int y = 0; y < height; y++) {
            enqueueBackgroundPixel(reader, width, height, background, queue, 0, y);
            enqueueBackgroundPixel(reader, width, height, background, queue, width - 1, y);
        }
        while (!queue.isEmpty()) {
            int index = queue.removeFirst();
            int x = index % width;
            int y = index / width;
            writer.setArgb(x, y, 0);
            enqueueBackgroundPixel(reader, width, height, background, queue, x - 1, y);
            enqueueBackgroundPixel(reader, width, height, background, queue, x + 1, y);
            enqueueBackgroundPixel(reader, width, height, background, queue, x, y - 1);
            enqueueBackgroundPixel(reader, width, height, background, queue, x, y + 1);
        }
        return result;
    }

    /** 白い背景の画素なら透明化対象としてキューへ入れる（重複しない・改修）。 */
    private static void enqueueBackgroundPixel(PixelReader reader, int width, int height,
            boolean[] background, ArrayDeque<Integer> queue, int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return;
        }
        int index = y * width + x;
        if (background[index]) {
            return;
        }
        int argb = reader.getArgb(x, y);
        int red = (argb >> 16) & 0xFF;
        int green = (argb >> 8) & 0xFF;
        int blue = argb & 0xFF;
        if (red >= WHITE_BACKGROUND_MIN && green >= WHITE_BACKGROUND_MIN
                && blue >= WHITE_BACKGROUND_MIN) {
            background[index] = true;
            queue.addLast(index);
        }
    }

    /** 保存失敗のエラーダイアログ（改修）。suffix は操作中止の補足（無ければ null）。 */
    private void showSaveErrorAlert(String suffix) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(stage);
        alert.setTitle("保存エラー");
        alert.setHeaderText("PDFを保存できませんでした");
        String message = vm.getLastSaveError();
        if (suffix != null && !suffix.isBlank()) {
            message = message + "\n\n" + suffix;
        }
        alert.setContentText(message);
        alert.showAndWait();
    }

    /**
     * 選択中のオブジェクトを削除する（改修）。
     *
     * <p>編集レイヤの annotation が選択されていればそれを削除する。無ければ
     * 参照オーバレイ、AI校正レイヤの選択を削除する。参照・AI校正レイヤの削除は
     * 表示上だけの操作で、PDF・作業一覧・赤入れ一覧とは連携しない。</p>
     */
    private void deleteSelection() {
        if (!vm.getAnnotations().getSelection().isEmpty()) {
            vm.getAnnotations().delete(List.copyOf(vm.getAnnotations().getSelection()));
            return;
        }
        if (!vm.getReferenceSelection().isEmpty()) {
            vm.deleteReferenceSelection();
            return;
        }
        if (!vm.getAiSelection().isEmpty()) {
            vm.deleteAiSelection();
        }
    }

    /**
     * Undo/Redo/削除のショートカット（Ctrl+Z / Ctrl+Y / Ctrl+Shift+Z / Delete）。
     * テキスト入力中は適用しない（仕様24：テキスト編集は確定時に1 Undo）。
     */
    private void installEditShortcuts() {
        root.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getTarget() instanceof TextInputControl) {
                return;
            }
            if (e.isControlDown() && e.getCode() == KeyCode.Z && !e.isShiftDown()) {
                if (vm.getUndoRedo().canUndoProperty().get()) {
                    vm.getUndoRedo().undo();
                    e.consume();
                }
            } else if (e.isControlDown()
                    && (e.getCode() == KeyCode.Y
                        || (e.getCode() == KeyCode.Z && e.isShiftDown()))) {
                if (vm.getUndoRedo().canRedoProperty().get()) {
                    vm.getUndoRedo().redo();
                    e.consume();
                }
            } else if (e.isControlDown() && e.getCode() == KeyCode.X) {
                if (!vm.getAnnotations().getSelection().isEmpty()) {
                    vm.cutAnnotations();
                    e.consume();
                }
            } else if (e.isControlDown() && e.getCode() == KeyCode.C) {
                if (!vm.getAnnotations().getSelection().isEmpty()) {
                    vm.copyAnnotations();
                    e.consume();
                }
            } else if (e.isControlDown() && e.getCode() == KeyCode.V) {
                if (vm.getViewer().getDocument() != null
                        && vm.getAnnotations().clipboardHasContentProperty().get()) {
                    vm.pasteAnnotations();
                    e.consume();
                }
            } else if (e.getCode() == KeyCode.DELETE) {
                if (!vm.getAnnotations().getSelection().isEmpty()
                        || !vm.getReferenceSelection().isEmpty()
                        || !vm.getAiSelection().isEmpty()) {
                    deleteSelection();
                    e.consume();
                }
            }
        });
    }

    private String layoutName(PdfViewerViewModel.PageLayout layout) {
        return switch (layout) {
            case SINGLE -> "単ページ";
            case CONTINUOUS -> "連続";
            case FACING -> "見開き";
        };
    }

    private MenuItem[] buildZoomMenuItems() {
        MenuItem[] items = new MenuItem[ZOOM_PRESETS.length];
        for (int i = 0; i < ZOOM_PRESETS.length; i++) {
            double preset = ZOOM_PRESETS[i];
            items[i] = new MenuItem(MessageFormat.format("ズーム {0,number,percent}", preset));
            items[i].setOnAction(e -> vm.getViewer()
                    .setZoom(preset, vm.getViewer().getActiveState()));
        }
        return items;
    }

    private void rebuildRecentMenu(List<Path> files) {
        recentMenu.getItems().clear();
        if (files.isEmpty()) {
            MenuItem empty = new MenuItem("（履歴なし）");
            empty.setDisable(true);
            recentMenu.getItems().add(empty);
            return;
        }
        for (Path file : files) {
            MenuItem item = new MenuItem(file.toString());
            // 改修: 別のPDFを開く前に未保存の変更を確認する
            item.setOnAction(e -> {
                if (confirmCloseOrSave("開く")) {
                    vm.loadFile(file);
                }
            });
            recentMenu.getItems().add(item);
        }
    }

    // ------------------------------------------------------- split control

    /** 分割表示制御バー（同期コンボ / Swap / 分割解除）。分割ON時のみ表示。 */
    private HBox buildSplitControlBar() {
        HBox bar = new HBox(6);
        bar.getStyleClass().add("split-control-bar");
        bar.setManaged(false);
        bar.setVisible(false);

        Label syncLabel = new Label("同期:");
        syncLabel.getStyleClass().add("split-label");

        ComboBox<String> syncCombo = new ComboBox<>();
        syncCombo.getStyleClass().add("sync-combo");
        syncCombo.getItems().addAll("OFF", "ミラー");
        syncCombo.getSelectionModel().selectFirst();
        syncCombo.getSelectionModel().selectedItemProperty().addListener((o, ov, nv) ->
                vm.getViewer().mirrorModeProperty().set("ミラー".equals(nv)));

        Button swapButton = new Button("Swap");
        swapButton.getStyleClass().add("split-button");
        swapButton.setOnAction(e -> vm.getViewer().swapViews());

        Button unsplitButton = new Button("分割解除");
        unsplitButton.getStyleClass().add("split-button");
        unsplitButton.setOnAction(e -> vm.getViewer().splitModeProperty().set(false));

        bar.getChildren().addAll(syncLabel, syncCombo, swapButton, unsplitButton);

        vm.getViewer().splitModeProperty().addListener((o, ov, nv) -> {
            boolean wasInSplit = splitPane.getItems().size() > 1;
            if (nv && !wasInSplit) {
                splitPane.getItems().add(viewerB.getNode());
                splitPane.setDividerPosition(0, 0.5);
            } else if (!nv && wasInSplit) {
                splitPane.getItems().remove(viewerB.getNode());
            }
            bar.setManaged(nv);
            bar.setVisible(nv);
        });
        return bar;
    }

    // ------------------------------------------------------------- bindings

    /**
     * 表示中の右サイドパネル（検索/作業一覧/赤入れ一覧）だけを SplitPane へ配置する。
     * 非表示パネルは SplitPane の項目から外れるため、残りのパネルが上下に広がって解放
     * された領域を使う。全パネル非表示時は右領域自体を畳む。
     */
    private void updateRightPanel() {
        // 改修: 表示を切り替える前に、現在の各パネルの高さ比率を控える
        // （非表示にしたパネルの比率も次回のために保持する）
        rememberRightPanelWeights();
        rightPanel.getItems().clear();
        addIfVisible(searchPanelItem, searchPanel.getNode());
        addIfVisible(workListItem, workList.getNode());
        addIfVisible(redlineListItem, redlineList.getNode());
        int count = rightPanel.getItems().size();
        if (count >= 2) {
            // 改修: 均等配分ではなく、前回の高さ比率を復元する
            double[] positions = SplitPaneDividerLayout
                    .positionsFromWeights(visibleRightPanelWeights());
            runWithoutDividerPersistence(
                    () -> rightPanel.setDividerPositions(positions));
        }
        // 全パネル非表示のときは右領域自体を畳んでビューアへ譲る
        boolean anyVisible = count > 0;
        rightPanel.setVisible(anyVisible);
        rightPanel.setManaged(anyVisible);
        // 横方向 SplitPane の項目も更新する（全パネル非表示なら右領域を外す）
        boolean inMainSplit = mainSplit.getItems().contains(rightPanel);
        if (anyVisible && !inMainSplit) {
            runWithoutDividerPersistence(() -> {
                mainSplit.getItems().add(rightPanel);
                applyMainDivider();
            });
        } else if (!anyVisible && inMainSplit) {
            // 畳む前の分割位置を控え、次に表示したときに復元する
            captureMainDivider();
            runWithoutDividerPersistence(() -> mainSplit.getItems().remove(rightPanel));
        }
    }

    /** 現在表示中の右サイドパネルの高さ比率（表示順・改修）。 */
    private double[] visibleRightPanelWeights() {
        List<Node> items = rightPanel.getItems();
        double[] weights = new double[items.size()];
        for (int i = 0; i < items.size(); i++) {
            String id = panelIdOf(items.get(i));
            Double weight = id == null ? null : rightPanelWeights.get(id);
            weights[i] = weight == null ? 1.0 : weight;
        }
        return weights;
    }

    /** 現在のディバイダー位置から、表示中パネルの高さ比率を控える（改修）。 */
    private void rememberRightPanelWeights() {
        int count = rightPanel.getItems().size();
        double[] shares = SplitPaneDividerLayout.weightsFromPositions(
                rightPanel.getDividerPositions(), count);
        if (shares.length == 0) {
            return;
        }
        for (int i = 0; i < count; i++) {
            String id = panelIdOf(rightPanel.getItems().get(i));
            if (id != null) {
                rightPanelWeights.put(id, shares[i]);
            }
        }
    }

    /** 右サイドパネルの Node から永続化用の識別子を求める（改修）。 */
    private String panelIdOf(Node node) {
        if (node == searchPanel.getNode()) {
            return PANEL_SEARCH;
        }
        if (node == workList.getNode()) {
            return PANEL_WORK_LIST;
        }
        if (node == redlineList.getNode()) {
            return PANEL_REDLINE_LIST;
        }
        return null;
    }

    /**
     * ディバイダーの操作を監視し、ユーザーによるサイズ調整を永続化する（改修）。
     *
     * <p>SplitPane の Divider はスキン生成時に作られるため、Dividers リストの
     * 変更を監視して position プロパティにリスナを付ける。ドラッグ中は位置が
     * 連続で変わるので、最後の変更から少し待ってから保存する。</p>
     */
    private void installDividerPersistence() {
        dividerSaveDelay.setOnFinished(e -> persistDividerSizes());
        observeDividerPositions(rightPanel);
        observeDividerPositions(mainSplit);
    }

    private void observeDividerPositions(SplitPane splitPane) {
        splitPane.getDividers().addListener(
                (ListChangeListener<SplitPane.Divider>) change -> {
                    while (change.next()) {
                        for (SplitPane.Divider divider : change.getAddedSubList()) {
                            divider.positionProperty().addListener(
                                    (o, ov, nv) -> onDividerMoved());
                        }
                    }
                });
    }

    private void onDividerMoved() {
        if (updatingDividerPositions) {
            return;
        }
        dividerSaveDelay.playFromStart();
    }

    /** プログラム側で分割位置を変更している間、保存を抑止する（改修）。 */
    private void runWithoutDividerPersistence(Runnable action) {
        boolean previous = updatingDividerPositions;
        updatingDividerPositions = true;
        try {
            action.run();
        } finally {
            updatingDividerPositions = previous;
        }
    }

    /** 現在の分割位置（右パネルの幅比率・右パネル内の高さ）を永続化する（改修）。 */
    private void persistDividerSizes() {
        rememberRightPanelWeights();
        AppPreferences.saveRightPanelWeights(rightPanelWeights);
        saveMainDividerPosition();
    }

    /** メイン領域（PDF表示と右サイドパネル）の分割位置を適用する（改修）。 */
    private void applyMainDivider() {
        if (mainSplit.getItems().size() < 2 || mainSplit.getWidth() <= 0) {
            return;
        }
        double position = mainDividerPosition;
        if (position <= 0 || position >= 1) {
            // 未設定なら右パネルの推奨幅から決める（広すぎ・狭すぎを抑える）
            double preferred = rightPanel.prefWidth(-1);
            if (!Double.isFinite(preferred) || preferred <= 0) {
                preferred = MIN_RIGHT_PANEL_WIDTH;
            }
            double rightWidth = Math.max(MIN_RIGHT_PANEL_WIDTH,
                    Math.min(MAX_RIGHT_PANEL_WIDTH, preferred));
            position = 1 - rightWidth / mainSplit.getWidth();
            position = Math.max(0.55, Math.min(0.9, position));
        }
        double dividerPosition = position;
        runWithoutDividerPersistence(
                () -> mainSplit.setDividerPositions(dividerPosition));
    }

    /** 現在の分割位置を控える（右パネルを畳む前・終了時に使う）。 */
    private void captureMainDivider() {
        if (mainSplit.getItems().size() == 2) {
            double[] positions = mainSplit.getDividerPositions();
            if (positions.length > 0 && positions[0] > 0 && positions[0] < 1) {
                mainDividerPosition = positions[0];
            }
        }
    }

    /** 分割位置を永続化する（改修）。 */
    private void saveMainDividerPosition() {
        captureMainDivider();
        if (mainDividerPosition > 0 && mainDividerPosition < 1) {
            AppPreferences.saveMainDividerPosition(mainDividerPosition);
        }
    }

    /** 右サイドパネル（検索・作業一覧・赤入れ一覧）の表示状態を永続化する（改修）。 */
    private void persistPanelVisibility() {
        AppPreferences.savePanelVisibility(
                searchPanelItem != null && searchPanelItem.isSelected(),
                workListItem != null && workListItem.isSelected(),
                redlineListItem != null && redlineListItem.isSelected());
    }

    /** メニューが選択中のパネルだけを SplitPane へ追加し、非選択パネルは非表示にする。 */
    private void addIfVisible(CheckMenuItem item, Node node) {
        boolean visible = item.isSelected();
        node.setVisible(visible);
        node.setManaged(visible);
        if (visible) {
            rightPanel.getItems().add(node);
        }
    }

    private void bindState() {
        ViewerState state = vm.getViewer().getState();

        vm.getViewer().pageCountProperty().addListener((o, ov, nv) ->
                updatePageZoomInfo());
        state.pageProperty().addListener((o, ov, nv) -> {
            thumbnailVm.setCurrentPage(nv.intValue());
            updatePageZoomInfo();
        });
        // メニューバー右端のページ・ズーム表示を更新する（改修）
        PdfViewerViewModel viewer = vm.getViewer();
        viewer.getViewA().zoomProperty().addListener((o, ov, nv) ->
                updatePageZoomInfo());
        viewer.getViewB().zoomProperty().addListener((o, ov, nv) ->
                updatePageZoomInfo());
        thumbnailVm.setCurrentPage(state.getPage());
        updatePageZoomInfo();

        vm.getRecentFiles().addListener((ListChangeListener<Path>) change ->
                rebuildRecentMenu(vm.getRecentFiles()));
        rebuildRecentMenu(vm.getRecentFiles());

        // 文書変更 → サムネイル再構築
        vm.getViewer().documentProperty().addListener((o, ov, nv) ->
                thumbnailVm.rebuild(nv));
        // ページ編集（挿入・削除・回転・複製・並べ替え・結合・分割）→ サムネイル再構築
        vm.structureVersionProperty().addListener((o, ov, nv) ->
                thumbnailVm.rebuild(vm.getViewer().getDocument()));
        thumbnailVm.rebuild(vm.getViewer().getDocument());
    }

    /** メニューバー右端のページ・ズーム表示を更新する（改修）。 */
    private void updatePageZoomInfo() {
        ViewerState state = vm.getViewer().getState();
        pageZoom.setInfo(state.getPage(), vm.getViewer().getPageCount(),
                state.getZoom());
    }

    // ------------------------------------------------------------- file I/O

    private void showOpenFileChooser() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("PDFを開く");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("PDFファイル (*.pdf)", "*.pdf"));
        if (vm.getCurrentFile() != null) {
            Path dir = vm.getCurrentFile().toAbsolutePath().getParent();
            if (dir != null) {
                chooser.setInitialDirectory(dir.toFile());
            }
        }
        File file = chooser.showOpenDialog(stage);
        // 改修: 別のPDFを開く前に未保存の変更を確認する
        if (file != null && confirmCloseOrSave("開く")) {
            vm.loadFile(file.toPath());
        }
    }

    private void showSaveFileChooser() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("名前を付けて保存");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("PDFファイル (*.pdf)", "*.pdf"));
        Path current = vm.getCurrentFile();
        if (current != null) {
            chooser.setInitialDirectory(current.toAbsolutePath().getParent().toFile());
            chooser.setInitialFileName(current.getFileName().toString());
        }
        File file = chooser.showSaveDialog(stage);
        // 改修: 保存に失敗したらエラーダイアログを出す
        if (file != null && !vm.saveAs(file.toPath())) {
            showSaveErrorAlert(null);
        }
    }

    // ------------------------------------------------------------ drag&drop

    private void installDragAndDrop() {
        root.setOnDragOver(e -> {
            Dragboard board = e.getDragboard();
            if (board.hasFiles() && board.getFiles().stream()
                    .anyMatch(f -> f.getName().toLowerCase().endsWith(".pdf"))) {
                e.acceptTransferModes(TransferMode.COPY);
            }
            e.consume();
        });
        root.setOnDragDropped(e -> {
            Dragboard board = e.getDragboard();
            boolean done = false;
            if (board.hasFiles()) {
                List<File> pdfs = board.getFiles().stream()
                        .filter(f -> f.getName().toLowerCase().endsWith(".pdf"))
                        .toList();
                if (!pdfs.isEmpty()) {
                    // 改修: 別のPDFを開く前に未保存の変更を確認する
                    if (confirmCloseOrSave("開く")) {
                        vm.loadFile(pdfs.get(0).toPath());
                    }
                    done = true;
                }
            }
            e.setDropCompleted(done);
            e.consume();
        });
    }
}
