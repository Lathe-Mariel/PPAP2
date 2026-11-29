package com.ppap2.view;

import java.io.File;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.List;
import java.util.function.UnaryOperator;

import com.ppap2.adapter.AppPreferences;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.viewmodel.MainViewModel;
import com.ppap2.viewmodel.PageEditorViewModel;
import com.ppap2.viewmodel.PdfViewerViewModel;
import com.ppap2.viewmodel.ThumbnailViewModel;
import com.ppap2.viewmodel.ViewerState;

import javafx.beans.binding.Bindings;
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
import javafx.scene.control.TextFormatter;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.Dragboard;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.TransferMode;
import javafx.scene.Node;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.StringConverter;

/**
 * アプリケーションのメインウィンドウ。
 * メニューバー・ツールバー・サムネイル・PDFビューア（分割対応）・ステータスバーで構成する。
 */
public class MainView {

    private static final double[] ZOOM_PRESETS = {0.25, 0.5, 1.0, 1.5, 2.0, 4.0};

    private final Stage stage;
    private final MainViewModel vm;
    private final BorderPane root;
    private final StatusBarView statusBar;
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
    /** 右サイドのパネルを束ねる SplitPane（表示切替で項目を増減）。 */
    private final SplitPane rightPanel;
    private CheckMenuItem searchPanelItem;
    private CheckMenuItem workListItem;
    private CheckMenuItem redlineListItem;
    private final Menu recentMenu;
    private final ComboBox<Double> zoomCombo;
    private final TextField pageField;
    private final Label pageCountLabel;
    /** ページ戻り・進みボタン（改修: フローティングパネル内に配置）。 */
    private final Button prevButton;
    private final Button nextButton;
    /** PDF表示領域下部のフローティングパネル（ズーム・ページ設定・改修）。 */
    private final FloatingPanelView floatingPanel;
    private final ThumbnailViewModel thumbnailVm = new ThumbnailViewModel();

    public MainView(Stage stage) {
        this.stage = stage;
        this.vm = new MainViewModel();

        root = new BorderPane();
        root.getStyleClass().add("main-view");

        statusBar = new StatusBarView();

        viewerA = new PdfViewerView(vm, vm.getViewer().getViewA(), true);
        viewerB = new PdfViewerView(vm, vm.getViewer().getViewB(), false);

        splitPane = new SplitPane();
        splitPane.getStyleClass().add("pdf-split");
        splitPane.setOrientation(javafx.geometry.Orientation.VERTICAL);
        splitPane.getItems().add(viewerA.getNode());

        splitControlBar = buildSplitControlBar();

        // 改修: ページ移動・ズーム設定コントロールは下部のフローティングパネルへ移動
        prevButton = new Button("‹");
        prevButton.getStyleClass().add("page-nav");
        prevButton.setOnAction(e -> vm.getViewer().previousPage());
        nextButton = new Button("›");
        nextButton.getStyleClass().add("page-nav");
        nextButton.setOnAction(e -> vm.getViewer().nextPage());

        zoomCombo = buildZoomCombo();
        pageField = new TextField("1");
        pageCountLabel = new Label("/ 0");
        stylePageControls();
        floatingPanel = new FloatingPanelView(
                prevButton, pageField, pageCountLabel, nextButton,
                buildFloatingSeparator(), zoomCombo);
        installFloatingTriggers();

        // PDF表示領域（分割ビューア）の上にフローティングパネルを重ねる
        // 改修: パネルは表示エリアの最下部・幅は表示エリアの80%・高さは30px程度
        StackPane viewerStack = new StackPane(splitPane, floatingPanel.getNode());
        StackPane.setAlignment(floatingPanel.getNode(), Pos.BOTTOM_CENTER);
        javafx.scene.layout.Region panelRegion =
                (javafx.scene.layout.Region) floatingPanel.getNode();
        panelRegion.prefWidthProperty().bind(
                viewerStack.widthProperty().multiply(0.8));
        panelRegion.setPrefHeight(30);
        panelRegion.setMinHeight(30);
        panelRegion.setMaxHeight(30);

        VBox centerBox = new VBox();
        centerBox.getStyleClass().add("viewer-center");
        centerBox.getChildren().addAll(splitControlBar, viewerStack);
        VBox.setVgrow(viewerStack, Priority.ALWAYS);

        toolPanel = new ToolPanelView(vm.getToolPanel(), vm.getUndoRedo());
        // 「×」閉じボタン → メニュー項目を非選択に（updateRightPanel 経由で非表示）
        searchPanel = new SearchPanelView(vm, () -> searchPanelItem.setSelected(false));
        // コメント一覧に代えて作業一覧を常時表示する（改修）
        workList = new AnnotationListView(vm, vm.getWorkItems(), "作業一覧",
                "（まだ編集した項目はありません）", () -> workListItem.setSelected(false));
        redlineList = new AnnotationListView(vm, vm.getRedlines(), "赤入れ一覧",
                "（追記された項目はありません）", () -> redlineListItem.setSelected(false));
        // 右サイドパネルは境界線（ディバイダー）をドラッグして
        // 検索パネル・作業一覧・赤入れ一覧の大きさを調整できるよう SplitPane にする。
        // パネルの表示/非表示は updateRightPanel() で SplitPane の項目を増減して反映する。
        rightPanel = new SplitPane();
        rightPanel.getStyleClass().add("right-side-panel");
        rightPanel.setOrientation(javafx.geometry.Orientation.VERTICAL);
        ((javafx.scene.layout.Region) searchPanel.getNode()).setMinHeight(120);
        ((javafx.scene.layout.Region) workList.getNode()).setMinHeight(100);
        ((javafx.scene.layout.Region) redlineList.getNode()).setMinHeight(100);
        HBox centerHolder = new HBox(toolPanel.getNode(), centerBox);
        centerHolder.getStyleClass().add("center-holder");
        HBox.setHgrow(centerBox, Priority.ALWAYS);

        thumbnailPanel = new ThumbnailPanelView(vm, thumbnailVm);
        recentMenu = new Menu("最近開いたファイル");

        root.setTop(new VBox(buildMenuBar()));
        root.setCenter(centerHolder);
        root.setBottom(statusBar.getNode());
        // デフォルトでサムネイル表示はOFF（managed も落として領域をビューアへ譲る）
        thumbnailPanel.getNode().setVisible(false);
        thumbnailPanel.getNode().setManaged(false);
        root.setLeft(thumbnailPanel.getNode());
        root.setRight(rightPanel);

        // メニュー構築（CheckMenuItem 生成）後の初期パネル構成を反映する
        updateRightPanel();

        bindState();
        installDragAndDrop();
        installEditShortcuts();
        // Xeyes（改修）: Xeyesボタンは他のツールとは連携しない単独のON/OFF。
        // ON/OFFの切り替え（カーソルの隠蔽と2倍矢印の表示）は XeyesCursor が
        // シーンに対して行う（App.start でシーンへ attach する）
        stage.titleProperty().bind(Bindings.createStringBinding(() -> {
            Path file = vm.getCurrentFile();
            String mod = vm.isModified() ? " *" : "";
            return file == null ? "PPAP2 - PDF校正・レビュー"
                    : "PPAP2 - " + file.getFileName() + mod;
        }, vm.currentFileProperty(), vm.modifiedProperty()));

        // 改修: 未保存の変更がある状態で終了しようとしたら確認する
        stage.setOnCloseRequest(e -> {
            if (!confirmCloseOrSave("終了")) {
                e.consume();
                return;
            }
            vm.close();
        });
    }

    public BorderPane getRoot() {
        return root;
    }

    public StatusBarView getStatusBar() {
        return statusBar;
    }

    // ---------------------------------------------------------------- menus

    private MenuBar buildMenuBar() {
        Menu fileMenu = new Menu("ファイル");

        MenuItem openItem = new MenuItem("開く...");
        openItem.setAccelerator(KeyCombination.keyCombination("Ctrl+O"));
        openItem.setOnAction(e -> showOpenFileChooser());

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
                stage.close();
            }
        });

        fileMenu.getItems().addAll(openItem, recentMenu, new SeparatorMenuItem(),
                saveItem, saveAsItem, closePdfItem, new SeparatorMenuItem(), exitItem);

        Menu editMenu = new Menu("編集");

        MenuItem undoItem = new MenuItem("元に戻す");
        undoItem.disableProperty().bind(vm.getUndoRedo().canUndoProperty().not());
        undoItem.setOnAction(e -> vm.getUndoRedo().undo());

        MenuItem redoItem = new MenuItem("やり直し");
        redoItem.disableProperty().bind(vm.getUndoRedo().canRedoProperty().not());
        redoItem.setOnAction(e -> vm.getUndoRedo().redo());

        MenuItem deleteItem = new MenuItem("削除");
        deleteItem.disableProperty().bind(Bindings.isEmpty(vm.getAnnotations().getSelection()));
        deleteItem.setOnAction(e -> deleteSelection());

        editMenu.getItems().addAll(undoItem, redoItem,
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

        CheckMenuItem thumbnailItem = new CheckMenuItem("サムネイル表示");
        thumbnailItem.setSelected(false);
        // managed も落とさないと BorderPane が領域を確保し続け、グレーの空き領域が残る
        thumbnailItem.selectedProperty().addListener((o, ov, nv) -> {
            thumbnailPanel.getNode().setVisible(nv);
            thumbnailPanel.getNode().setManaged(nv);
        });
        viewMenu.getItems().add(thumbnailItem);

        CheckMenuItem splitItem = new CheckMenuItem("分割表示");
        splitItem.selectedProperty().bindBidirectional(vm.getViewer().splitModeProperty());
        viewMenu.getItems().add(splitItem);

        // 右サイドパネルの表示切替。非表示のパネルは SplitPane の項目から外し、
        // 残りのパネルがその領域を上下に広げて使う。表示状態は永続化する（改修）。
        searchPanelItem = new CheckMenuItem("検索パネル表示");
        searchPanelItem.setSelected(AppPreferences.loadShowSearchPanel());
        searchPanelItem.selectedProperty().addListener((o, ov, nv) -> {
            updateRightPanel();
            persistPanelVisibility();
        });
        viewMenu.getItems().add(searchPanelItem);

        // コメント一覧を削除し、作業一覧をデフォルト表示する（改修）
        workListItem = new CheckMenuItem("作業一覧表示");
        workListItem.setSelected(AppPreferences.loadShowWorkList());
        workListItem.selectedProperty().addListener((o, ov, nv) -> {
            updateRightPanel();
            persistPanelVisibility();
        });
        viewMenu.getItems().add(workListItem);

        // 赤入れ一覧（改修）: PDFに追記した全項目の一覧。デフォルトは非表示。
        redlineListItem = new CheckMenuItem("赤入れ一覧表示");
        redlineListItem.setSelected(AppPreferences.loadShowRedlineList());
        redlineListItem.selectedProperty().addListener((o, ov, nv) -> {
            updateRightPanel();
            persistPanelVisibility();
        });
        viewMenu.getItems().add(redlineListItem);

        // 設定メニュー（改修: 設定ダイアログを開く）
        Menu settingsMenu = new Menu("設定");
        MenuItem settingsItem = new MenuItem("設定...");
        settingsItem.setOnAction(e ->
                new SettingsDialog(stage, vm.getToolPanel()).showAndApply());
        settingsMenu.getItems().add(settingsItem);

        Menu helpMenu = new Menu("ヘルプ");
        MenuItem aboutItem = new MenuItem("バージョン情報");
        aboutItem.setOnAction(e -> {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle("PPAP2");
            alert.setHeaderText("PPAP2 PDF校正・レビューシステム");
            alert.setContentText("Java 21 + JavaFX + Apache PDFBox");
            alert.initOwner(stage);
            alert.showAndWait();
        });
        helpMenu.getItems().add(aboutItem);

        // 改修: スプラッシュウィンドウを表示（クリックで閉じる）
        MenuItem splashItem = new MenuItem("スプラッシュウィンドウを表示");
        splashItem.setOnAction(e -> SplashView.showFromMenu());
        helpMenu.getItems().add(splashItem);

        MenuBar menuBar = new MenuBar();
        menuBar.getMenus().addAll(fileMenu, editMenu, pageMenu, viewMenu, settingsMenu, helpMenu);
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

    /** 選択中の annotation を全て削除する。 */
    private void deleteSelection() {
        vm.getAnnotations().delete(List.copyOf(vm.getAnnotations().getSelection()));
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
            } else if (e.getCode() == KeyCode.DELETE) {
                if (!vm.getAnnotations().getSelection().isEmpty()) {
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

    // -------------------------------------------------------------- toolbar

    private ComboBox<Double> buildZoomCombo() {
        ComboBox<Double> combo = new ComboBox<Double>();
        combo.getStyleClass().add("zoom-combo");
        combo.setEditable(true);
        combo.setPrefWidth(84);
        for (double preset : ZOOM_PRESETS) {
            combo.getItems().add(preset);
        }
        StringConverter<Double> converter = new StringConverter<>() {
            @Override
            public String toString(Double value) {
                if (value == null) {
                    return "";
                }
                return MessageFormat.format("{0,number,percent}", value);
            }

            @Override
            public Double fromString(String text) {
                if (text == null || text.isBlank()) {
                    return null;
                }
                try {
                    String t = text.replace("%", "").trim();
                    double v = Double.parseDouble(t);
                    // "0.5" や "1" は倍率、"150"（"150%"）は百分率として 1/100 に変換する
                    return t.contains(".") || v <= 1 ? v : v / 100.0;
                } catch (NumberFormatException e) {
                    return null;
                }
            }
        };
        combo.setConverter(converter);
        // ドロップダウン選択でも Enter 確定でも、JavaFX 21 では ActionEvent の発火時に
        // コンボボックスの value へは確定値が反映済み（エディタテキストの更新はそれより後）。
        // そのためテキストではなく value を参照する。
        combo.setOnAction(e -> {
            Double value = combo.getValue();
            if (value != null) {
                // 分割表示ではフォーカス中のビュー（拡大率はビューごとに独立）
                vm.getViewer().setZoom(value, vm.getViewer().getActiveState());
            } else {
                // 解釈できない入力の場合は現在のズーム表示へ戻す
                syncZoomEditor(vm.getViewer().getActiveState().getZoom());
            }
        });
        return combo;
    }

    /** ページ移動・ページ数表示コントロールのスタイルと入力規則（改修: フローティング
     * パネルへ移動したため、生成箇所から分離）。 */
    private void stylePageControls() {
        pageField.getStyleClass().add("page-field");
        pageField.setPrefWidth(48);
        TextFormatter<String> formatter = new TextFormatter<>((UnaryOperator<TextFormatter.Change>) change ->
                change.getControlNewText().matches("\\d*") ? change : null);
        pageField.setTextFormatter(formatter);
        pageField.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER) {
                try {
                    vm.getViewer().goToPage(Integer.parseInt(pageField.getText()));
                } catch (NumberFormatException ignore) {
                    // 不正入力は無視
                }
                e.consume();
            }
        });

        pageCountLabel.getStyleClass().add("page-count");
    }

    /** フローティングパネル内のセパレーター。 */
    private Region buildFloatingSeparator() {
        Region separator = new Region();
        separator.getStyleClass().add("toolbar-separator");
        separator.setPrefWidth(2);
        separator.setPrefHeight(22);
        return separator;
    }

    /**
     * フローティングパネルの表示トリガー（改修）。
     * 画面スクロール（縦横）とズーム変更で表示し、4秒後に自動で隠れる。
     */
    private void installFloatingTriggers() {
        // パネル外クリックで非表示にする検出はシーン確定後に付け外す
        root.sceneProperty().addListener((o, ov, scene) -> floatingPanel.attach(scene));
        // スクロール: 各ビューアのスクロール位置（縦・横）の変化で表示
        for (PdfViewerView view : new PdfViewerView[]{viewerA, viewerB}) {
            javafx.scene.control.ScrollPane sp = view.getScrollPane();
            sp.vvalueProperty().addListener((o, ov, nv) -> floatingPanel.showTransient());
            sp.hvalueProperty().addListener((o, ov, nv) -> floatingPanel.showTransient());
        }
    }

    // ------------------------------------------------------------- bindings

    /**
     * 表示中の右サイドパネル（検索/作業一覧/赤入れ一覧）だけを SplitPane へ配置する。
     * 非表示パネルは SplitPane の項目から外れるため、残りのパネルが上下に広がって解放
     * された領域を使う。全パネル非表示時は右領域自体を畳む。
     */
    private void updateRightPanel() {
        rightPanel.getItems().clear();
        addIfVisible(searchPanelItem, searchPanel.getNode());
        addIfVisible(workListItem, workList.getNode());
        addIfVisible(redlineListItem, redlineList.getNode());
        int count = rightPanel.getItems().size();
        if (count >= 2) {
            // 残りパネルで均等に配分する
            double[] positions = new double[count - 1];
            for (int i = 0; i < positions.length; i++) {
                positions[i] = (i + 1.0) / count;
            }
            rightPanel.setDividerPositions(positions);
        }
        // 全パネル非表示のときは BorderPane の右領域自体を畳んでビューアへ譲る
        boolean anyVisible = count > 0;
        rightPanel.setVisible(anyVisible);
        rightPanel.setManaged(anyVisible);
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

        statusBar.messageProperty().bind(vm.statusMessageProperty());
        statusBar.textInfoStatusProperty().bind(vm.textInfoStatusProperty());

        vm.getViewer().pageCountProperty().addListener((o, ov, nv) -> {
            pageCountLabel.setText("/ " + nv.intValue());
            updateStatusBarPage();
        });
        state.pageProperty().addListener((o, ov, nv) -> {
            if (!pageField.isFocused()) {
                pageField.setText(String.valueOf(nv.intValue()));
            }
            thumbnailVm.setCurrentPage(nv.intValue());
            updateStatusBarPage();
        });
        // ズームエディタはアクティブビュー（フォーカス中）の拡大率を表示する
        PdfViewerViewModel viewer = vm.getViewer();
        viewer.getViewA().zoomProperty().addListener((o, ov, nv) -> {
            if (viewer.getActiveState() == viewer.getViewA()) {
                syncZoomEditor(nv.doubleValue());
            }
            updateStatusBarPage();
            // 改修: ズーム変更でフローティングパネルを表示
            floatingPanel.showTransient();
        });
        viewer.getViewB().zoomProperty().addListener((o, ov, nv) -> {
            if (viewer.getActiveState() == viewer.getViewB()) {
                syncZoomEditor(nv.doubleValue());
            }
            // 改修: ズーム変更でフローティングパネルを表示
            floatingPanel.showTransient();
        });
        viewer.activeStateProperty().addListener((o, ov, nv) ->
                syncZoomEditor(nv == null ? 1.0 : nv.getZoom()));
        syncZoomEditor(viewer.getActiveState().getZoom());
        pageCountLabel.setText("/ " + vm.getViewer().getPageCount());
        thumbnailVm.setCurrentPage(state.getPage());
        updateStatusBarPage();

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

    private void syncZoomEditor(double zoom) {
        // ホイールやメニューでズームが変わった場合も combo の value を同期しておく。
        // 同期しないと、同一プリセットを再選択したときに value が変化せず
        // ActionEvent が発火しない（ズームが変わらない）ことがある。
        zoomCombo.setValue(zoom);
        zoomCombo.getEditor().setText(MessageFormat.format("{0,number,percent}", zoom));
    }

    private void updateStatusBarPage() {
        ViewerState state = vm.getViewer().getState();
        int page = state.getPage();
        int count = vm.getViewer().getPageCount();
        double zoom = state.getZoom();
        statusBar.pageInfoProperty().set(MessageFormat.format(
                "{0} / {1} ページ  •  ズーム {2,number,percent}", page, count, zoom));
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
