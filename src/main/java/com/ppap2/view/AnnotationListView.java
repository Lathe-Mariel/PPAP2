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

import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.viewmodel.MainViewModel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.CustomMenuItem;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.SVGPath;

/**
 * annotation の一覧パネル（改修）。赤入れ一覧と作業一覧で共用する。
 *
 * <p>行を選択すると対象ページへジャンプし、該当 annotation を選択状態にする。
 * 逆に、PDF上で annotation を選択すると、一覧の該当アイテムも選択
 * （ハイライト）される。</p>
 *
 * <p>赤入れ一覧は「編集」「参照」「AI校正」のタブを持つ。タブごとに管理対象が
 * 異なり、「編集」は現在のPDFの追記、「参照」は参照オーバレイに読み込んだ
 * 別PDFの annotation、「AI校正」は AI校正結果である。ポップアップノート表示と
 * 作成者絞り込みのアイコンはタブと同じ行に置き、表示中のタブに作用する。</p>
 */
public final class AnnotationListView {

    /** 赤入れ一覧のタブ（改修）。 */
    private enum Tab {
        EDIT,
        REFERENCE,
        AI
    }

    /**
     * 一覧の1行。作業一覧・赤入れ一覧（編集タブ）は annotationEntry のみ、
     * 参照・AI校正タブは overlay=true として反映・削除ボタンを持つ（改修）。
     */
    private record Row(MainViewModel.AnnotationEntry entry, boolean overlay,
            boolean ai, boolean applied) {

        int pageIndex() {
            return entry.pageIndex();
        }

        PdfAnnotationObject annotation() {
            return entry.annotation();
        }

        String typeLabel() {
            return entry.typeLabel();
        }

        String summary() {
            return entry.summary();
        }

        boolean deleted() {
            return entry.deleted();
        }

        List<PdfAnnotationObject> members() {
            return entry.members();
        }
    }

    private final MainViewModel vm;
    /** 編集タブ（または作業一覧）の元データ。 */
    private final ObservableList<MainViewModel.AnnotationEntry> editEntries;
    private final VBox root = new VBox();
    private final ListView<Row> list;
    /** 表示中のタブの行（作成者絞り込みの元）。 */
    private final ObservableList<Row> rows = FXCollections.observableArrayList();
    /** 作成者名で絞り込んだ表示用リスト（改修）。 */
    private final FilteredList<Row> filtered;
    /** 作成者絞り込みのコンボボックス（赤入れ一覧・改修）。 */
    private final ComboBox<String> authorCombo = new ComboBox<>();
    /** 作成者／色の絞り込みコンボボックスと「表示リンク」アイコンを並べる行（改修）。 */
    private final HBox authorFilterRow = new HBox(4);
    /** 作成者絞り込みがONか（改修）。 */
    private final BooleanProperty authorSearchOn = new SimpleBooleanProperty(false);
    /** コンボボックスの項目を再構築中か（選択変更でフィルタを二重適用しない）。 */
    private boolean updatingAuthorChoices;
    /** 色で検索のコンボボックス（チェック可能な複数選択メニュー・改修）。 */
    private final MenuButton colorCombo = new MenuButton("色で検索");
    /** 色で検索がONか（改修）。 */
    private final BooleanProperty colorSearchOn = new SimpleBooleanProperty(false);
    /** 選択中の色（#RRGGBB キー・改修）。 */
    private final Set<String> selectedColorKeys = new LinkedHashSet<>();
    /** 色コンボボックスの項目を再構築中か（チェック変更でフィルタを二重適用しない）。 */
    private boolean updatingColorChoices;
    /** ヘッダの作成者検索トグル（色で検索との排他制御用・改修）。 */
    private ToggleButton authorSearchToggle;
    /** ヘッダの色で検索トグル（作成者検索との排他制御用・改修）。 */
    private ToggleButton colorSearchToggle;
    /** 「すべての作成者」を表す項目。 */
    private static final String ALL_EDITORS = "（すべて）";
    /** 作業一覧として表示するか（右クリックの「取り消し」を出す・改修）。 */
    private final boolean workListMode;
    /** 赤入れ一覧のタブ表示か（改修）。 */
    private final boolean tabbedMode;
    /** ポップアップノートを一覧に表示するか（赤入れ一覧の右上トグル）。 */
    private final BooleanProperty showNotes = new SimpleBooleanProperty(false);
    /** 一覧側から選択 → ジャンプの再入を防ぐフラグ。 */
    private boolean syncing;
    /** 一覧再構築後の選択復元を1回にまとめるフラグ。 */
    private boolean syncScheduled;
    /** 一覧のクリック起点のジャンプ中は、この一覧をスクロールしない（改修）。 */
    private boolean suppressScroll;
    /** 複数アイテムを選択できる一覧か（赤入れ一覧・改修）。 */
    private final boolean multiSelect;

    /** 赤入れ一覧の現在のタブ（改修）。 */
    private Tab activeTab = Tab.EDIT;
    private final Label titleLabel = new Label();
    private final Label emptyLabel = new Label();
    /** タブごとの空表示文言（改修）。 */
    private final String editEmptyHint;

    public AnnotationListView(MainViewModel vm,
            ObservableList<MainViewModel.AnnotationEntry> entries,
            String title, String emptyHint, Runnable onClose) {
        // 5引数版は作業一覧（右クリック「取り消し」あり）
        this(vm, entries, title, emptyHint, onClose, false, true);
    }

    /**
     * @param vm        MainViewModel
     * @param entries   表示する一覧（赤入れ一覧の編集タブ、または作業一覧）
     * @param title     パネルタイトル（件数を自動付加する）
     * @param emptyHint 一覧が空のときに表示する文言（編集タブ）
     * @param onClose   右上の「×」で呼ぶ処理
     * @param withCommentToggle 赤入れ一覧（タブ表示・右上のアイコン）か
     */
    public AnnotationListView(MainViewModel vm,
            ObservableList<MainViewModel.AnnotationEntry> entries,
            String title, String emptyHint, Runnable onClose,
            boolean withCommentToggle) {
        this(vm, entries, title, emptyHint, onClose, withCommentToggle, false);
    }

    private AnnotationListView(MainViewModel vm,
            ObservableList<MainViewModel.AnnotationEntry> entries,
            String title, String emptyHint, Runnable onClose,
            boolean withCommentToggle, boolean workListMode) {
        this.vm = vm;
        this.editEntries = entries;
        this.workListMode = workListMode;
        this.tabbedMode = withCommentToggle;
        // 赤入れ一覧（タブ表示）は複数アイテムを選択できる（改修）
        this.multiSelect = withCommentToggle;
        this.editEmptyHint = emptyHint;
        root.getStyleClass().add("annotation-list-panel");

        filtered = new FilteredList<>(rows, entry -> true);
        list = new ListView<>(filtered);
        list.getStyleClass().add("annotation-list");
        if (tabbedMode) {
            // 赤入れ一覧は横スクロールバーを出さず、長い文字列を折り返して表示する
            list.getStyleClass().add("annotation-list-redline");
        }
        list.setCellFactory(lv -> new EntryCell());
        // 赤入れ一覧は Ctrl/Shift クリックで複数選択できる（改修）
        list.getSelectionModel().setSelectionMode(multiSelect
                ? SelectionMode.MULTIPLE : SelectionMode.SINGLE);
        emptyLabel.getStyleClass().add("annotation-list-empty");
        list.setPlaceholder(emptyLabel);
        VBox.setVgrow(list, Priority.ALWAYS);
        // 一覧側の選択（単体・複数）を PDF 側の選択へ反映する。
        // プログラム選択（PDF側からの同期）ではジャンプしない。
        list.getSelectionModel().getSelectedItems().addListener(
                (ListChangeListener<Row>) c -> {
                    // 一覧再構築・絞り込みで選択が一時的に空になることがあるため、
                    // 空選択では PDF 側の選択を解除しない（改修）
                    if (!syncing && !c.getList().isEmpty()) {
                        jumpFromList();
                    }
                });
        // 既に選択中の行を再クリックしてもジャンプできるようにする
        list.setOnMouseClicked(e -> {
            Row selected = list.getSelectionModel().getSelectedItem();
            // 右クリックはコンテキストメニュー（取り消し・反映・削除）用
            // 複数選択中は選択を崩さないよう、1件だけのときのみ再クリックジャンプする
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY
                    && e.getClickCount() == 1 && selected != null
                    && (!multiSelect
                            || list.getSelectionModel().getSelectedItems().size() == 1)) {
                jumpFromList(selected);
            }
        });

        // タイトル（件数表示）
        titleLabel.getStyleClass().add("panel-title");
        titleLabel.textProperty().bind(Bindings.createStringBinding(
                () -> title + " (" + filtered.size() + ")", filtered));
        if (workListMode) {
            // 作業一覧のタイトルに説明をツールチップ表示する（改修）
            titleLabel.setTooltip(new Tooltip("現在のPDFファイルを開いてから行った作業"));
        } else if (tabbedMode) {
            // 赤入れ一覧のタイトルに説明をツールチップ表示する（改修）
            titleLabel.setTooltip(new Tooltip("PDFファイル全体の追記・修正（累積）"));
        }
        Node headerArea;
        if (tabbedMode) {
            // 改修: 「×」閉じボタンはタイトル（赤入れ一覧）と同じ行の右端へ置き、
            // 「色で検索」「作成者で絞り込み」「ポップアップノートを表示」のアイコンは
            // その左に並べる。その下の行にはタブを置く。
            // （ポップアップノート表示・各検索は表示中のタブに作用する）
            VBox area = new VBox(2);
            HBox titleRow = PanelHeader.titleRow(titleLabel, onClose);
            int closeIndex = titleRow.getChildren().size() - 1;
            colorSearchToggle = buildColorSearchToggle();
            authorSearchToggle = buildAuthorSearchToggle();
            titleRow.getChildren().add(closeIndex, colorSearchToggle);
            titleRow.getChildren().add(closeIndex + 1, authorSearchToggle);
            titleRow.getChildren().add(closeIndex + 2, buildCommentToggle());
            area.getChildren().add(titleRow);
            HBox controls = new HBox(4);
            controls.setAlignment(Pos.CENTER_LEFT);
            controls.getChildren().add(buildTabs());
            area.getChildren().add(controls);
            headerArea = area;
        } else {
            HBox header = PanelHeader.closeRow(onClose);
            header.getChildren().add(0, titleLabel);
            headerArea = header;
        }
        // 作成者絞り込みのコンボボックス（検索ONのときだけ表示・改修）
        authorCombo.getStyleClass().add("annotation-author-combo");
        authorCombo.setMaxWidth(Double.MAX_VALUE);
        // キーボード入力でも作成者名を指定できる（改修）
        authorCombo.setEditable(true);
        authorCombo.setPromptText("作成者名を入力または選択");
        HBox.setHgrow(authorCombo, Priority.ALWAYS);
        authorCombo.getEditor().textProperty().addListener((o, ov, nv) -> {
            if (!updatingAuthorChoices) {
                applyFilters();
            }
        });
        // 改修: 色で検索のコンボボックス（作成者検索とは排他的に表示する）
        colorCombo.getStyleClass().add("annotation-color-combo");
        colorCombo.setMaxWidth(Double.MAX_VALUE);
        colorCombo.setTooltip(new Tooltip("色で検索（複数選択できます）"));
        colorCombo.setVisible(false);
        colorCombo.setManaged(false);
        HBox.setHgrow(colorCombo, Priority.ALWAYS);
        // 改修: 表示リンクのアイコンは、作成者／色のコンボボックスの右に置く
        authorFilterRow.setAlignment(Pos.CENTER_LEFT);
        authorFilterRow.getChildren().addAll(authorCombo, colorCombo,
                buildViewLinkToggle());
        authorFilterRow.setVisible(false);
        authorFilterRow.setManaged(false);
        root.getChildren().add(headerArea);
        if (tabbedMode) {
            root.getChildren().add(authorFilterRow);
        }
        root.getChildren().add(list);

        // PDF上で annotation を選択したら、一覧の該当アイテムをハイライトする
        vm.getAnnotations().getSelection().addListener(
                (ListChangeListener<PdfAnnotationObject>) c -> {
                    if (!tabbedMode || activeTab == Tab.EDIT) {
                        syncSelectionToList();
                    }
                });
        // 一覧はコマンド実行のたびに作り直されるため、作成者候補と選択を更新する
        editEntries.addListener(
                (ListChangeListener<MainViewModel.AnnotationEntry>) c -> {
                    if (!tabbedMode || activeTab == Tab.EDIT) {
                        refreshActiveList();
                    }
                });
        if (tabbedMode) {
            // 参照・AI校正タブの元データ（改修）
            vm.getReferenceItems().addListener(
                    (ListChangeListener<MainViewModel.AnnotationEntry>) c -> {
                        if (activeTab == Tab.REFERENCE) {
                            refreshActiveList();
                        }
                    });
            vm.getAiItems().addListener(
                    (ListChangeListener<MainViewModel.AnnotationEntry>) c -> {
                        if (activeTab == Tab.AI) {
                            refreshActiveList();
                        }
                    });
            vm.getReferenceSelection().addListener(
                    (ListChangeListener<PdfAnnotationObject>) c -> {
                        if (activeTab == Tab.REFERENCE) {
                            syncSelectionToList();
                        }
                    });
            vm.getAiSelection().addListener(
                    (ListChangeListener<PdfAnnotationObject>) c -> {
                        if (activeTab == Tab.AI) {
                            syncSelectionToList();
                        }
                    });
            // 反映済み状態などの変更を表示へ反映する（改修）
            vm.overlayRevisionProperty().addListener((o, ov, nv) -> {
                if (activeTab != Tab.EDIT) {
                    refreshActiveList();
                }
            });
        }
        rebuildRows();
        updateEmptyHint();
        refreshAuthorChoices();
        syncSelectionToList();
    }

    /** 赤入れ一覧のタブ（編集・参照・AI校正）を生成する（改修）。 */
    private HBox buildTabs() {
        ToggleGroup group = new ToggleGroup();
        HBox tabs = new HBox(2);
        tabs.getStyleClass().add("annotation-tabs");
        ToggleButton edit = tabButton("編集", Tab.EDIT, group);
        ToggleButton reference = tabButton("参照", Tab.REFERENCE, group);
        ToggleButton ai = tabButton("AI校正", Tab.AI, group);
        edit.setSelected(true);
        tabs.getChildren().addAll(edit, reference, ai);
        return tabs;
    }

    private ToggleButton tabButton(String text, Tab tab, ToggleGroup group) {
        ToggleButton button = new ToggleButton(text);
        button.getStyleClass().add("annotation-tab");
        button.setToggleGroup(group);
        button.setFocusTraversable(false);
        button.selectedProperty().addListener((o, ov, nv) -> {
            if (nv) {
                switchTab(tab);
            }
        });
        return button;
    }

    /** 表示中のタブを切り替える（改修）。 */
    private void switchTab(Tab tab) {
        if (activeTab == tab) {
            return;
        }
        activeTab = tab;
        // 作成者絞り込みの入力はタブを切り替えても保持する（改修）。
        // 候補はタブごとに作り直し、入力が候補にあればその表記へ寄せる。
        rebuildRows();
        updateEmptyHint();
        refreshAuthorChoices();
        syncSelectionToList();
    }

    /** 表示中のタブの行を元データから作り直す（改修）。 */
    private void rebuildRows() {
        syncing = true;
        try {
            List<Row> built = new ArrayList<>();
            if (!tabbedMode) {
                for (MainViewModel.AnnotationEntry entry : editEntries) {
                    built.add(new Row(entry, false, false, false));
                }
            } else {
                switch (activeTab) {
                    case EDIT -> {
                        for (MainViewModel.AnnotationEntry entry : editEntries) {
                            built.add(new Row(entry, false, false, false));
                        }
                    }
                    case REFERENCE -> {
                        for (MainViewModel.AnnotationEntry entry : vm.getReferenceItems()) {
                            built.add(new Row(entry, true, false,
                                    vm.isReferenceApplied(entry.annotation())));
                        }
                    }
                    case AI -> {
                        for (MainViewModel.AnnotationEntry entry : vm.getAiItems()) {
                            built.add(new Row(entry, true, true,
                                    vm.isAiApplied(entry.annotation())));
                        }
                    }
                }
            }
            rows.setAll(built);
        } finally {
            syncing = false;
        }
    }

    /** 表示中のタブの一覧・作成者候補・選択を更新する（改修）。 */
    private void refreshActiveList() {
        rebuildRows();
        updateEmptyHint();
        refreshAuthorChoices();
        scheduleSyncSelection();
    }

    /** タブごとの空表示文言を設定する（改修）。 */
    private void updateEmptyHint() {
        emptyLabel.setText(switch (tabbedMode ? activeTab : Tab.EDIT) {
            case EDIT -> editEmptyHint;
            case REFERENCE -> "（参照オーバレイに読み込んだPDFの項目はありません）";
            case AI -> "（AI校正の結果はありません）";
        });
    }

    /** 右上のコメント表示トグル（ポップアップノートの表示 On/Off）。 */
    private ToggleButton buildCommentToggle() {
        ImageView icon = new ImageView(new Image(
                AnnotationListView.class.getResourceAsStream("/image/comment_icon.png")));
        icon.setFitWidth(16);
        icon.setFitHeight(16);
        icon.setPreserveRatio(true);
        ToggleButton toggle = new ToggleButton();
        toggle.setGraphic(icon);
        toggle.getStyleClass().add("panel-icon-button");
        toggle.setTooltip(new Tooltip("ポップアップノートを表示"));
        toggle.selectedProperty().addListener((o, ov, nv) -> {
            showNotes.set(nv);
            list.refresh();
            // ノート表示でセルの高さが変わると、ListView が未実体化セルの高さを
            // 過小評価して最下部までスクロールできなくなることがある。レイアウト後
            // に末尾まで一度スクロールして高さを確定させ、元の位置へ戻す。
            Platform.runLater(() -> Platform.runLater(this::primeCellHeights));
        });
        return toggle;
    }

    /** 作成者名で絞り込む検索トグル（虫眼鏡・改修）。 */
    private ToggleButton buildAuthorSearchToggle() {
        Circle lens = new Circle(6, 6, 4);
        lens.setFill(Color.TRANSPARENT);
        lens.setStroke(Color.web("#dddddd"));
        lens.setStrokeWidth(1.3);
        Line handle = new Line(9, 9, 12.5, 12.5);
        handle.setStroke(Color.web("#dddddd"));
        handle.setStrokeWidth(1.6);
        Group icon = new Group(lens, handle);
        icon.setMouseTransparent(true);
        ToggleButton toggle = new ToggleButton();
        toggle.setGraphic(icon);
        toggle.getStyleClass().add("panel-icon-button");
        toggle.setTooltip(new Tooltip("作成者で絞り込む"));
        toggle.selectedProperty().addListener((o, ov, nv) -> {
            // 色で検索とは排他的（片方をONにしたら他方はOFFにする・改修）
            if (nv && colorSearchToggle != null) {
                colorSearchToggle.setSelected(false);
            }
            setAuthorSearchActive(nv);
        });
        return toggle;
    }

    /** 色で検索のトグル（パレットアイコン・改修）。 */
    private ToggleButton buildColorSearchToggle() {
        // 三色の丸で「色」を表す（フォント依存の文字を使わない）
        Group icon = new Group(
                new Circle(4, 4, 3, Color.web("#e05252")),
                new Circle(10, 4, 3, Color.web("#52b552")),
                new Circle(7, 9, 3, Color.web("#5272e0")));
        icon.setMouseTransparent(true);
        ToggleButton toggle = new ToggleButton();
        toggle.setGraphic(icon);
        toggle.getStyleClass().add("panel-icon-button");
        toggle.setFocusTraversable(false);
        toggle.setTooltip(new Tooltip("色で検索"));
        toggle.selectedProperty().addListener((o, ov, nv) -> {
            // 作成者で絞り込みとは排他的（片方をONにしたら他方はOFFにする・改修）
            if (nv && authorSearchToggle != null) {
                authorSearchToggle.setSelected(false);
            }
            setColorSearchActive(nv);
        });
        return toggle;
    }

    /** 作成者絞り込みのON/OFFを反映する（改修）。 */
    private void setAuthorSearchActive(boolean active) {
        authorSearchOn.set(active);
        updateFilterRowVisibility();
        if (active) {
            refreshAuthorChoices();
            Platform.runLater(authorCombo::requestFocus);
        } else {
            // OFF時は「すべて」に戻して絞り込みを解除する
            updatingAuthorChoices = true;
            try {
                authorCombo.setValue(ALL_EDITORS);
            } finally {
                updatingAuthorChoices = false;
            }
            applyFilters();
        }
    }

    /** 色で検索のON/OFFを反映する（改修）。 */
    private void setColorSearchActive(boolean active) {
        colorSearchOn.set(active);
        updateFilterRowVisibility();
        if (!active) {
            // OFF時は色の選択を解除して絞り込みを解除する
            selectedColorKeys.clear();
        }
        refreshColorChoices();
        applyFilters();
    }

    /** 作成者／色のどちらかの検索がONのときだけ、コンボボックスの行を表示する。 */
    private void updateFilterRowVisibility() {
        boolean show = authorSearchOn.get() || colorSearchOn.get();
        authorFilterRow.setVisible(show);
        authorFilterRow.setManaged(show);
        authorCombo.setVisible(authorSearchOn.get());
        authorCombo.setManaged(authorSearchOn.get());
        colorCombo.setVisible(colorSearchOn.get());
        colorCombo.setManaged(colorSearchOn.get());
    }

    /**
     * 表示中のタブのオブジェクトから作成者名を収集し、コンボボックスへ並べる（改修）。
     * 現在の選択が残っていれば維持し、無ければ「すべて」を選ぶ。
     */
    private void refreshAuthorChoices() {
        String selected = authorCombo.getEditor().getText();
        List<String> authors = new ArrayList<>();
        for (Row row : rows) {
            String author = MainViewModel.entryAuthor(row.annotation()).strip();
            if (!author.isEmpty()
                    && authors.stream().noneMatch(a -> a.equalsIgnoreCase(author))) {
                authors.add(author);
            }
        }
        authors.sort(String.CASE_INSENSITIVE_ORDER);
        updatingAuthorChoices = true;
        try {
            authorCombo.getItems().setAll(ALL_EDITORS);
            authorCombo.getItems().addAll(authors);
            authorCombo.setValue(matchingAuthor(authors, selected));
        } finally {
            updatingAuthorChoices = false;
        }
        refreshColorChoices();
        applyFilters();
    }

    /**
     * 入力中／選択中の作成者名が候補にあればその表記を、無ければ入力を保持する。
     * 空なら「すべて」を返す。
     */
    private static String matchingAuthor(List<String> authors, String selected) {
        if (selected == null || selected.isBlank() || ALL_EDITORS.equals(selected)) {
            return ALL_EDITORS;
        }
        for (String author : authors) {
            if (author.equalsIgnoreCase(selected.strip())) {
                return author;
            }
        }
        // キーボード入力中の検索語は候補外でも維持する
        return selected;
    }

    /** 作成者名の絞り込みが実際に効いているか（改修）。 */
    private boolean isAuthorFilterActive() {
        String query = authorCombo.getEditor().getText();
        return authorSearchOn.get() && query != null && !query.strip().isEmpty()
                && !ALL_EDITORS.equals(query.strip());
    }

    /** 色の絞り込みが実際に効いているか（改修）。 */
    private boolean isColorFilterActive() {
        return colorSearchOn.get() && !selectedColorKeys.isEmpty();
    }

    /** 作成者・色のどちらかの絞り込みが効いているか（表示リンク用・改修）。 */
    private boolean isFilterActive() {
        return isAuthorFilterActive() || isColorFilterActive();
    }

    /**
     * コンボボックスの入力・選択と色の選択で表示中のタブを絞り込む（改修）。
     */
    private void applyFilters() {
        boolean authorActive = isAuthorFilterActive();
        boolean colorActive = isColorFilterActive();
        // 絞り込みで非表示になった行の選択解除を「一覧からの選択変更」として
        // PDF 側へ反映しない（PDF の選択はそのまま維持し、後段で表示行のみ同期する）
        syncing = true;
        try {
            if (!authorActive && !colorActive) {
                filtered.setPredicate(entry -> true);
            } else {
                String lower = authorActive
                        ? authorCombo.getEditor().getText().strip()
                                .toLowerCase(java.util.Locale.ROOT)
                        : null;
                filtered.setPredicate(row -> {
                    if (authorActive
                            && !MainViewModel.entryAuthor(row.annotation()).strip()
                                    .toLowerCase(java.util.Locale.ROOT).contains(lower)) {
                        return false;
                    }
                    if (colorActive && !matchesColor(row)) {
                        return false;
                    }
                    return true;
                });
            }
        } finally {
            syncing = false;
        }
        updateViewLinkVisibility();
        scheduleSyncSelection();
    }

    /** 行のアノテーション（グループは全メンバー）に選択中の色が含まれるか（改修）。 */
    private boolean matchesColor(Row row) {
        for (PdfAnnotationObject member : row.members()) {
            Color color = member.getColor();
            if (color != null && selectedColorKeys.contains(toCssColor(color))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 表示中のタブのアノテーションから色を収集し、色で検索コンボボックスへ並べる（改修）。
     * 選択中の色が候補から消えた場合は選択を解除する。
     */
    private void refreshColorChoices() {
        // 見た目が同じ色（8bit RGB）は1項目にまとめる
        Map<String, Color> available = new LinkedHashMap<>();
        for (Row row : rows) {
            for (PdfAnnotationObject member : row.members()) {
                Color color = member.getColor();
                if (color != null) {
                    available.putIfAbsent(toCssColor(color), color);
                }
            }
        }
        List<String> keys = new ArrayList<>(available.keySet());
        keys.sort(String::compareTo);
        selectedColorKeys.retainAll(keys);
        updatingColorChoices = true;
        try {
            colorCombo.getItems().clear();
            if (keys.isEmpty()) {
                MenuItem none = new MenuItem("（色なし）");
                none.setDisable(true);
                colorCombo.getItems().add(none);
            } else {
                for (String key : keys) {
                    colorCombo.getItems().add(buildColorMenuItem(key, available.get(key)));
                }
            }
        } finally {
            updatingColorChoices = false;
        }
        updateColorComboText();
    }

    /** 色コンボボックスの1項目（色見本＋チェックボックス・複数選択可・改修）。 */
    private CustomMenuItem buildColorMenuItem(String key, Color color) {
        Region swatch = new Region();
        swatch.setPrefSize(12, 12);
        swatch.setMinSize(12, 12);
        swatch.setStyle("-fx-background-color: " + key
                + "; -fx-border-color: #888888;");
        CheckBox check = new CheckBox(key);
        check.setGraphic(swatch);
        check.setSelected(selectedColorKeys.contains(key));
        check.getStyleClass().add("annotation-color-check");
        check.selectedProperty().addListener((o, ov, nv) -> {
            if (updatingColorChoices) {
                return;
            }
            if (nv) {
                selectedColorKeys.add(key);
            } else {
                selectedColorKeys.remove(key);
            }
            updateColorComboText();
            applyFilters();
        });
        // メニューを閉じずに複数の色を選べるようにする（改修）
        CustomMenuItem item = new CustomMenuItem(check, false);
        item.getStyleClass().add("annotation-color-menu-item");
        return item;
    }

    /** 色コンボボックスの表示文字列を選択状態に合わせる（改修）。 */
    private void updateColorComboText() {
        if (selectedColorKeys.isEmpty()) {
            colorCombo.setText("色で検索");
        } else if (selectedColorKeys.size() == 1) {
            colorCombo.setText(selectedColorKeys.iterator().next());
        } else {
            colorCombo.setText(selectedColorKeys.size() + "色を選択");
        }
    }

    /**
     * 「表示リンク」の状態を PDF ビューワへ反映する（改修）。
     *
     * <p>ON かつ作成者または色で絞り込んでいる場合、PDF ビューワには表示中の行に
     * 含まれるアノテーションだけを表示する。OFF・絞り込みなしのときは
     * すべて表示する。対象は表示中のタブのレイヤ（編集／参照／AI校正）。</p>
     */
    private void updateViewLinkVisibility() {
        if (!tabbedMode || !vm.isRedlineViewLink() || !isFilterActive()) {
            vm.clearRedlineVisibleAnnotations();
            return;
        }
        List<PdfAnnotationObject> visible = new ArrayList<>();
        for (Row row : filtered) {
            visible.addAll(row.members());
        }
        // 表示中のタブのレイヤだけを制限し、他のレイヤは全表示に戻す
        vm.clearRedlineVisibleAnnotations();
        switch (activeTab) {
            case EDIT -> vm.setEditVisibleAnnotations(visible);
            case REFERENCE -> vm.setReferenceVisibleAnnotations(visible);
            case AI -> vm.setAiVisibleAnnotations(visible);
        }
    }

    /**
     * 「表示リンク」トグルアイコン（改修）。
     * 赤入れ一覧の絞り込み結果だけを PDF ビューワに表示するかを切り替える。
     */
    private ToggleButton buildViewLinkToggle() {
        SVGPath icon = new SVGPath();
        icon.setContent("M3.9 12c0-1.71 1.39-3.1 3.1-3.1h4V7H7c-2.76 0-5 2.24-5 5"
                + "s2.24 5 5 5h4v-1.9H7c-1.71 0-3.1-1.39-3.1-3.1z"
                + "M8 13h8v-2H8v2z"
                + "M17 7h-4v1.9h4c1.71 0 3.1 1.39 3.1 3.1s-1.39 3.1-3.1 3.1h-4V17h4"
                + "c2.76 0 5-2.24 5-5s-2.24-5-5-5z");
        icon.getStyleClass().add("annotation-view-link-icon");
        icon.setScaleX(0.66);
        icon.setScaleY(0.66);
        icon.setMouseTransparent(true);
        ToggleButton toggle = new ToggleButton();
        toggle.setGraphic(icon);
        toggle.getStyleClass().add("panel-icon-button");
        toggle.setFocusTraversable(false);
        toggle.setTooltip(new Tooltip(
                "表示リンク：絞り込んだ項目だけをPDFビューワに表示"));
        toggle.setSelected(vm.isRedlineViewLink());
        toggle.selectedProperty().addListener((o, ov, nv) -> {
            vm.setRedlineViewLink(nv);
            // ON/OFF を即座に反映する（OFF のときは全表示へ戻る）
            applyFilters();
        });
        return toggle;
    }

    /** 可変高さセルの再計算のため、末尾までスクロールして先頭（元の位置）へ戻す。 */
    private void primeCellHeights() {
        int count = list.getItems().size();
        if (count <= 1) {
            return;
        }
        int anchor = firstVisibleCellIndex();
        list.scrollTo(count - 1);
        list.scrollTo(anchor);
    }

    /** 表示中のセルのうち最も小さいインデックス（無ければ 0）。 */
    private int firstVisibleCellIndex() {
        int first = -1;
        for (Node node : list.lookupAll(".list-cell")) {
            if (node instanceof ListCell<?> cell && cell.isVisible()
                    && cell.getItem() != null && cell.getIndex() >= 0) {
                if (first < 0 || cell.getIndex() < first) {
                    first = cell.getIndex();
                }
            }
        }
        return Math.max(0, first);
    }

    /**
     * PDF上で選択されている annotation に対応する一覧の行を選択
     * （ハイライト）する。対応する行が無ければ一覧の選択を解除する。
     * 赤入れ一覧（複数選択）では、対応する行をすべて選択する（改修）。
     */
    private void syncSelectionToList() {
        List<PdfAnnotationObject> selection = selectionForActiveTab();
        if (multiSelect) {
            syncMultipleSelectionToList(selection);
            return;
        }
        Row current = list.getSelectionModel().getSelectedItem();
        Row target = findRowForSelection(list.getItems(), selection, current);
        if (target == current) {
            // 既に選択中の行はスクロールしない（クリック時に一覧が動くのを防ぐ）
            return;
        }
        setListSelection(target);
    }

    /** 表示中のタブに対応する PDF 側／レイヤの選択を返す（改修）。 */
    private List<PdfAnnotationObject> selectionForActiveTab() {
        if (!tabbedMode) {
            return vm.getAnnotations().getSelection();
        }
        return switch (activeTab) {
            case EDIT -> vm.getAnnotations().getSelection();
            case REFERENCE -> vm.getReferenceSelection();
            case AI -> vm.getAiSelection();
        };
    }

    /**
     * 選択中のオブジェクトに対応する行をすべて選択する（改修）。
     * 現在のフォーカス行が選択対象に残っていれば維持し、一覧のスクロール位置を
     * 大きく動かさない。
     */
    private void syncMultipleSelectionToList(List<PdfAnnotationObject> selection) {
        List<Row> matches = findRowsForSelection(list.getItems(), selection);
        javafx.scene.control.MultipleSelectionModel<Row> model =
                list.getSelectionModel();
        if (sameRows(model.getSelectedItems(), matches)) {
            return;
        }
        Row current = model.getSelectedItem();
        Row anchor = current != null && matches.contains(current)
                ? current : (matches.isEmpty() ? null : matches.get(0));
        syncing = true;
        try {
            model.clearSelection();
            for (Row row : matches) {
                if (row != anchor) {
                    model.select(row);
                }
            }
            if (anchor != null) {
                // 最後に選択してフォーカス行にする（選択枠・スクロール基準）
                model.select(anchor);
            }
            // 一覧クリック起点のジャンプではスクロールしない（改修）
            if (!suppressScroll && anchor != null) {
                list.scrollTo(anchor);
            }
        } finally {
            syncing = false;
        }
    }

    /** 選択中の annotation に対応する行（単体選択用）。 */
    private static Row findRowForSelection(List<Row> rows,
            List<PdfAnnotationObject> selection, Row current) {
        if (selection == null || selection.isEmpty()) {
            return null;
        }
        // グループ選択では複数行が該当するため、既に選ばれている行を優先して維持する
        if (current != null && current.members().stream().anyMatch(selection::contains)) {
            return current;
        }
        for (Row row : rows) {
            if (row.members().stream().anyMatch(selection::contains)) {
                return row;
            }
        }
        return null;
    }

    /** 選択中の annotation に対応する行（複数選択用・表示順）。 */
    private static List<Row> findRowsForSelection(List<Row> rows,
            List<PdfAnnotationObject> selection) {
        List<Row> result = new ArrayList<>();
        if (selection == null || selection.isEmpty()) {
            return result;
        }
        for (Row row : rows) {
            if (row.members().stream().anyMatch(selection::contains)) {
                result.add(row);
            }
        }
        return result;
    }

    /** 2つの選択リストが同じ内容（順序不同）か。 */
    private static boolean sameRows(List<?> a, List<?> b) {
        return a.size() == b.size() && a.containsAll(b) && b.containsAll(a);
    }

    /** 一覧の選択をプログラム的に切り替える（ジャンプの再入を抑止する）。 */
    private void setListSelection(Row target) {
        syncing = true;
        try {
            if (target == null || !list.getItems().contains(target)) {
                list.getSelectionModel().clearSelection();
            } else {
                list.getSelectionModel().select(target);
                // 一覧をクリックした起点のジャンプではスクロールしない（改修）
                if (!suppressScroll) {
                    list.scrollTo(target);
                }
            }
        } finally {
            syncing = false;
        }
    }

    /** 現在の一覧の選択（複数可）を PDF 側へ反映してジャンプする（改修）。 */
    private void jumpFromList() {
        jumpFromList(List.copyOf(list.getSelectionModel().getSelectedItems()),
                list.getSelectionModel().getSelectedItem());
    }

    /**
     * 一覧の行クリックによるジャンプ（改修）。
     * ジャンプ中に発生する選択同期では、この一覧をスクロールしない。
     */
    private void jumpFromList(Row row) {
        jumpFromList(List.of(row), row);
    }

    private void jumpFromList(List<Row> selectedRows, Row anchor) {
        Row effectiveAnchor = anchor;
        if (effectiveAnchor == null && !selectedRows.isEmpty()) {
            effectiveAnchor = selectedRows.get(selectedRows.size() - 1);
        }
        List<MainViewModel.AnnotationEntry> entries = new ArrayList<>();
        for (Row row : selectedRows) {
            entries.add(row.entry());
        }
        MainViewModel.AnnotationEntry anchorEntry =
                effectiveAnchor == null ? null : effectiveAnchor.entry();
        suppressScroll = true;
        try {
            if (!tabbedMode || activeTab == Tab.EDIT) {
                vm.jumpToEntries(entries, anchorEntry);
            } else if (activeTab == Tab.REFERENCE) {
                vm.selectReferenceEntries(entries, anchorEntry);
            } else {
                vm.selectAiEntries(entries, anchorEntry);
            }
        } finally {
            suppressScroll = false;
        }
    }

    /**
     * 赤入れ一覧「編集」タブの右クリック「削除」。
     * 対象の annotation を削除し、一覧のリストボックスを未選択状態にする。
     * グループ化された annotation は {@link com.ppap2.viewmodel.AnnotationViewModel#delete}
     * が構成メンバー全体をまとめて削除する（1 Undo）。
     */
    private void deleteEditEntry(MainViewModel.AnnotationEntry entry) {
        if (entry == null) {
            return;
        }
        vm.getAnnotations().delete(List.of(entry.annotation()));
        // 他の annotation の選択が残っていると同期で行が再選択されるため、
        // PDF 側の選択も解除してから一覧の選択を空にする。
        vm.getAnnotations().select(null, null);
        list.getSelectionModel().clearSelection();
    }

    /** 一覧の再構築中は複数回通知されるため、選択復元を1回にまとめる。 */
    private void scheduleSyncSelection() {
        if (syncScheduled) {
            return;
        }
        syncScheduled = true;
        Platform.runLater(() -> {
            syncScheduled = false;
            syncSelectionToList();
        });
    }

    public Node getNode() {
        return root;
    }

    /** JavaFX Color（透明度含む）を CSS の #RRGGBB 表記へ変換する。 */
    private static String toCssColor(Color c) {
        return String.format("#%02X%02X%02X",
                (int) Math.round(c.getRed() * 255),
                (int) Math.round(c.getGreen() * 255),
                (int) Math.round(c.getBlue() * 255));
    }

    private final class EntryCell extends ListCell<Row> {

        private final Region swatch = new Region();
        private final Label meta = new Label();
        /** 編集済み（作業一覧にも表示される）項目の目印（メタ情報の右側・改修）。 */
        private final Label editedMark = new Label("＊");
        private final HBox metaRow = new HBox(4);
        private final Label summary = new Label();
        private final Label note = new Label();
        private final Button copy = new Button();
        /** 参照・AI校正タブ: 現在のPDFへ反映するボタン（改修）。 */
        private final Button apply = new Button("反映");
        /** 参照・AI校正タブ: レイヤから削除するボタン（改修）。 */
        private final Button delete = new Button("×");
        private final VBox overlayButtons = new VBox(2);
        private final VBox box = new VBox(2);
        private final HBox row = new HBox(6);
        private String currentNote = "";

        EntryCell() {
            // 右パディングを持たせないセル用スタイル（右端のボタンが
            // スクロールバーに隠れないようにする・改修）
            getStyleClass().add("annotation-list-cell");
            swatch.getStyleClass().add("annotation-color-swatch");
            meta.getStyleClass().add("annotation-cell-meta");
            // 編集済みの目印「＊」: メタ情報の右側に表示する
            editedMark.getStyleClass().add("annotation-edited-mark");
            Tooltip.install(editedMark, new Tooltip("編集済み"));
            metaRow.setAlignment(Pos.CENTER_LEFT);
            metaRow.getChildren().addAll(meta, editedMark);
            summary.getStyleClass().add("annotation-cell-text");
            summary.setWrapText(true);
            summary.setMaxWidth(Double.MAX_VALUE);
            note.getStyleClass().add("annotation-note");
            note.setWrapText(true);
            note.setMaxWidth(Double.MAX_VALUE);
            copy.getStyleClass().add("annotation-copy-button");
            // コピーアイコンはフォント依存の文字ではなくベクターで描く（環境による
            // 文字化け・欠けを防ぐ）。20x22 のパスを約12x14へ縮小する。
            javafx.scene.shape.SVGPath copyIcon = new javafx.scene.shape.SVGPath();
            copyIcon.setContent("M16 1H4C2.9 1 2 1.9 2 3V17H4V3H16V1Z"
                    + "M19 5H8C6.9 5 6 5.9 6 7V21C6 22.1 6.9 23 8 23H19"
                    + "C20.1 23 21 22.1 21 21V7C21 5.9 20.1 5 19 5ZM19 21H8V7H19V21Z");
            copyIcon.getStyleClass().add("annotation-copy-icon");
            copyIcon.setScaleX(0.62);
            copyIcon.setScaleY(0.62);
            copy.setGraphic(copyIcon);
            copy.setFocusTraversable(false);
            copy.setMinSize(18, 18);
            copy.setPrefSize(18, 18);
            copy.setMaxSize(18, 18);
            copy.setPadding(Insets.EMPTY);
            copy.setTooltip(new Tooltip("ポップアップノートをコピー"));
            copy.setOnAction(e -> copyCurrentNote());
            // 参照・AI校正タブの反映／削除ボタン（改修）
            apply.getStyleClass().add("annotation-apply-button");
            apply.setFocusTraversable(false);
            apply.setMinWidth(Region.USE_PREF_SIZE);
            delete.getStyleClass().add("annotation-delete-button");
            delete.setFocusTraversable(false);
            delete.setMinSize(18, 18);
            delete.setPrefSize(18, 18);
            delete.setMaxSize(18, 18);
            delete.setPadding(Insets.EMPTY);
            overlayButtons.getChildren().addAll(apply, delete);
            overlayButtons.setAlignment(Pos.TOP_RIGHT);
            box.getChildren().addAll(metaRow, summary, note);
            HBox.setHgrow(box, Priority.ALWAYS);
            box.setMaxWidth(Double.MAX_VALUE);
            // 中央の本文列を縮められるようにして、右端の反映／削除ボタンが
            // 縦スクロールバーに隠れないよう行内に収める（改修）
            box.setMinWidth(0);
            metaRow.setMinWidth(0);
            meta.setMinWidth(0);
            meta.setMaxWidth(Double.MAX_VALUE);
            summary.setMinWidth(0);
            note.setMinWidth(0);
            // セルの幅に合わせて行を折り返す（長い文字列で横スクロールバーを出さない）
            row.prefWidthProperty().bind(Bindings.createDoubleBinding(
                    () -> Math.max(0, getWidth() - 12), widthProperty()));
            row.setAlignment(Pos.TOP_LEFT);
            row.getStyleClass().add("annotation-cell-row");
            row.getChildren().addAll(swatch, box, overlayButtons, copy);
            // コピーアイコンは一覧の右端に寄りすぎないよう、少し内側に置く（改修）
            HBox.setMargin(copy, new Insets(0, 10, 0, 4));
            selectedProperty().addListener((o, ov, nv) -> updateCopyVisibility());
        }

        @Override
        protected void updateItem(Row rowItem, boolean empty) {
            super.updateItem(rowItem, empty);
            if (empty || rowItem == null) {
                currentNote = "";
                setGraphic(null);
                setText(null);
                setOnContextMenuRequested(null);
                return;
            }
            MainViewModel.AnnotationEntry entry = rowItem.entry();
            String typeLabel = entry.deleted()
                    ? "削除（" + entry.typeLabel() + "）" : entry.typeLabel();
            meta.setText("p." + (entry.pageIndex() + 1) + "  •  " + typeLabel);
            String summaryText = entry.summary();
            summary.setText(summaryText);
            summary.setVisible(!summaryText.isEmpty());
            summary.setManaged(!summaryText.isEmpty());
            // 削除済みの項目は少し薄く表示する
            summary.setOpacity(entry.deleted() ? 0.6 : 1.0);
            // 赤入れ一覧（編集タブ）: 作業一覧にも表示される項目（編集・生成したもの）は、
            // メタ情報の右側に「＊」を付けて編集済みであることを示す（改修）。
            boolean editedWorkItem = !workListMode && !rowItem.overlay()
                    && vm.isWorkListItem(entry.annotation());
            editedMark.setVisible(editedWorkItem);
            editedMark.setManaged(editedWorkItem);

            currentNote = MainViewModel.entryPopupNote(entry.annotation());
            note.setText(currentNote);
            boolean showNote = showNotes.get() && !currentNote.isEmpty();
            note.setVisible(showNote);
            note.setManaged(showNote);

            PdfAnnotationObject annotation = entry.annotation();
            Color color = annotation.getColor();
            boolean hasColor = color != null;
            swatch.setVisible(hasColor);
            swatch.setManaged(hasColor);
            if (hasColor) {
                swatch.setStyle("-fx-background-color: " + toCssColor(color) + ";");
            }

            // 参照・AI校正タブの行だけ「反映」「削除」を表示する（改修）
            boolean overlay = rowItem.overlay();
            apply.setVisible(overlay);
            apply.setManaged(overlay);
            delete.setVisible(overlay);
            delete.setManaged(overlay);
            overlayButtons.setVisible(overlay);
            overlayButtons.setManaged(overlay);
            if (overlay) {
                apply.setText(rowItem.applied() ? "反映済み" : "反映");
                apply.setDisable(rowItem.applied());
                apply.setOnAction(e -> {
                    if (rowItem.ai()) {
                        vm.applyAiEntry(entry);
                    } else {
                        vm.applyReferenceEntry(entry);
                    }
                    e.consume();
                });
                delete.setOnAction(e -> {
                    if (rowItem.ai()) {
                        vm.deleteAiEntries(List.of(entry));
                    } else {
                        vm.deleteReferenceEntries(List.of(entry));
                    }
                    e.consume();
                });
                setOnContextMenuRequested(e -> {
                    MenuItem applyItem = new MenuItem(
                            rowItem.applied() ? "反映済み" : "反映");
                    applyItem.setDisable(rowItem.applied());
                    applyItem.setOnAction(ev -> {
                        if (rowItem.ai()) {
                            vm.applyAiEntry(entry);
                        } else {
                            vm.applyReferenceEntry(entry);
                        }
                        ev.consume();
                    });
                    MenuItem deleteItem = new MenuItem("削除");
                    deleteItem.setOnAction(ev -> {
                        if (rowItem.ai()) {
                            vm.deleteAiEntries(List.of(entry));
                        } else {
                            vm.deleteReferenceEntries(List.of(entry));
                        }
                        ev.consume();
                    });
                    ContextMenu menu = new ContextMenu(applyItem, deleteItem);
                    ContextMenuTracker.show(menu, this,
                            e.getScreenX(), e.getScreenY());
                    e.consume();
                });
            } else if (workListMode) {
                // 作業一覧: 右クリックで「取り消し」メニューを表示する（改修）
                setOnContextMenuRequested(e -> {
                    MenuItem cancel = new MenuItem("取り消し");
                    cancel.setOnAction(ev -> vm.cancelWorkItem(entry));
                    ContextMenu menu = new ContextMenu(cancel);
                    ContextMenuTracker.show(menu, this, e.getScreenX(), e.getScreenY());
                    e.consume();
                });
            } else {
                // 赤入れ一覧「編集」タブ: 右クリックで「削除」メニューを表示する
                setOnContextMenuRequested(e -> {
                    MenuItem deleteItem = new MenuItem("削除");
                    deleteItem.setOnAction(ev -> {
                        deleteEditEntry(entry);
                        ev.consume();
                    });
                    ContextMenu menu = new ContextMenu(deleteItem);
                    ContextMenuTracker.show(menu, this, e.getScreenX(), e.getScreenY());
                    e.consume();
                });
            }

            updateCopyVisibility();
            setGraphic(this.row);
            setText(null);
        }

        /** コメント表示On・選択中・ポップアップノートありの行だけコピーアイコンを表示する。 */
        private void updateCopyVisibility() {
            boolean show = showNotes.get() && !currentNote.isEmpty() && isSelected();
            copy.setVisible(show);
            copy.setManaged(show);
        }

        /** ポップアップノートの内容をクリップボードへコピーする。 */
        private void copyCurrentNote() {
            if (currentNote.isEmpty()) {
                return;
            }
            ClipboardContent content = new ClipboardContent();
            content.putString(currentNote);
            Clipboard.getSystemClipboard().setContent(content);
        }

    }
}
