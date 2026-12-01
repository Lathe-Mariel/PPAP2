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
import java.util.List;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ToggleButton;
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

/**
 * annotation の一覧パネル（改修）。赤入れ一覧と作業一覧で共用する。
 *
 * <p>行を選択すると対象ページへジャンプし、該当 annotation を選択状態にする。
 * 逆に、PDF上で annotation を選択すると、一覧の該当アイテムも選択
 * （ハイライト）される。</p>
 *
 * <p>赤入れ一覧では右上のコメント表示アイコンでポップアップノート
 * （他ツールが付けた /Contents）の表示を切り替えられる。ポップアップノートを
 * 持つ行を選択すると、内容をクリップボードへコピーするアイコンを表示する。</p>
 */
public final class AnnotationListView {

    private final MainViewModel vm;
    private final ObservableList<MainViewModel.AnnotationEntry> entries;
    private final VBox root = new VBox();
    private final ListView<MainViewModel.AnnotationEntry> list;
    /** 作成者名で絞り込んだ表示用リスト（改修）。 */
    private final FilteredList<MainViewModel.AnnotationEntry> filtered;
    /** 作成者絞り込みのコンボボックス（赤入れ一覧・改修）。 */
    private final ComboBox<String> authorCombo = new ComboBox<>();
    /** 作成者絞り込みがONか（改修）。 */
    private final BooleanProperty authorSearchOn = new SimpleBooleanProperty(false);
    /** コンボボックスの項目を再構築中か（選択変更でフィルタを二重適用しない）。 */
    private boolean updatingAuthorChoices;
    /** 「すべての作成者」を表す項目。 */
    private static final String ALL_EDITORS = "（すべて）";
    /** 作業一覧として表示するか（右クリックの「取り消し」を出す・改修）。 */
    private final boolean workListMode;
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

    public AnnotationListView(MainViewModel vm,
            ObservableList<MainViewModel.AnnotationEntry> entries,
            String title, String emptyHint, Runnable onClose) {
        // 5引数版は作業一覧（右クリック「取り消し」あり）
        this(vm, entries, title, emptyHint, onClose, false, true);
    }

    /**
     * @param vm        MainViewModel
     * @param entries   表示する一覧（赤入れ一覧または作業一覧）
     * @param title     パネルタイトル（件数を自動付加する）
     * @param emptyHint 一覧が空のときに表示する文言
     * @param onClose   右上の「×」で呼ぶ処理
     * @param withCommentToggle 右上にコメント表示トグルを置くか（赤入れ一覧のみ true）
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
        this.entries = entries;
        this.workListMode = workListMode;
        // 赤入れ一覧（コメント表示トグルあり）は複数アイテムを選択できる（改修）
        this.multiSelect = withCommentToggle;
        root.getStyleClass().add("annotation-list-panel");

        filtered = new FilteredList<>(entries, entry -> true);
        list = new ListView<>(filtered);
        list.getStyleClass().add("annotation-list");
        if (withCommentToggle) {
            // 赤入れ一覧は横スクロールバーを出さず、長い文字列を折り返して表示する
            list.getStyleClass().add("annotation-list-redline");
        }
        list.setCellFactory(lv -> new EntryCell());
        // 赤入れ一覧は Ctrl/Shift クリックで複数選択できる（改修）
        list.getSelectionModel().setSelectionMode(multiSelect
                ? SelectionMode.MULTIPLE : SelectionMode.SINGLE);
        Label empty = new Label(emptyHint);
        empty.getStyleClass().add("annotation-list-empty");
        list.setPlaceholder(empty);
        VBox.setVgrow(list, Priority.ALWAYS);
        // 一覧側の選択（単体・複数）を PDF 側の選択へ反映する。
        // プログラム選択（PDF側からの同期）ではジャンプしない。
        list.getSelectionModel().getSelectedItems().addListener(
                (ListChangeListener<MainViewModel.AnnotationEntry>) c -> {
                    // 一覧再構築・絞り込みで選択が一時的に空になることがあるため、
                    // 空選択では PDF 側の選択を解除しない（改修）
                    if (!syncing && !c.getList().isEmpty()) {
                        jumpFromList();
                    }
                });
        // 既に選択中の行を再クリックしてもジャンプできるようにする
        list.setOnMouseClicked(e -> {
            MainViewModel.AnnotationEntry selected = list.getSelectionModel().getSelectedItem();
            // 右クリックはコンテキストメニュー（取り消し）用なのでジャンプしない（改修）
            // 複数選択中は選択を崩さないよう、1件だけのときのみ再クリックジャンプする
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY
                    && e.getClickCount() == 1 && selected != null
                    && (!multiSelect
                            || list.getSelectionModel().getSelectedItems().size() == 1)) {
                jumpFromList(selected);
            }
        });

        // タイトル行（件数表示 + コメント表示トグル + 右上の「×」閉じボタン）
        HBox header = PanelHeader.closeRow(onClose);
        Label titleLabel = new Label();
        titleLabel.getStyleClass().add("panel-title");
        titleLabel.textProperty().bind(Bindings.createStringBinding(
                () -> title + " (" + filtered.size() + ")", filtered));
        if (workListMode) {
            // 作業一覧のタイトルに説明をツールチップ表示する（改修）
            titleLabel.setTooltip(new Tooltip("現在のPDFファイルを開いてから行った作業"));
        } else if (withCommentToggle) {
            // 赤入れ一覧のタイトルに説明をツールチップ表示する（改修）
            titleLabel.setTooltip(new Tooltip("PDFファイル全体の追記・修正（累積）"));
        }
        header.getChildren().add(0, titleLabel);
        if (withCommentToggle) {
            // 検索ボタン（虫眼鏡）はコメント表示アイコンの左隣に置く
            header.getChildren().add(header.getChildren().size() - 1,
                    buildAuthorSearchToggle());
            header.getChildren().add(header.getChildren().size() - 1,
                    buildCommentToggle());
        }
        // 作成者絞り込みのコンボボックス（検索ONのときだけ表示・改修）
        authorCombo.getStyleClass().add("annotation-author-combo");
        authorCombo.setMaxWidth(Double.MAX_VALUE);
        // キーボード入力でも作成者名を指定できる（改修）
        authorCombo.setEditable(true);
        authorCombo.setPromptText("作成者名を入力または選択");
        authorCombo.setVisible(false);
        authorCombo.setManaged(false);
        authorCombo.getEditor().textProperty().addListener((o, ov, nv) -> {
            if (!updatingAuthorChoices) {
                applyAuthorFilter();
            }
        });
        root.getChildren().addAll(header, authorCombo, list);
        refreshAuthorChoices();

        // PDF上で annotation を選択したら、一覧の該当アイテムをハイライトする
        vm.getAnnotations().getSelection().addListener(
                (ListChangeListener<PdfAnnotationObject>) c -> syncSelectionToList());
        // 一覧はコマンド実行のたびに作り直されるため、作成者候補と選択を更新する
        entries.addListener((ListChangeListener<MainViewModel.AnnotationEntry>) c -> {
            refreshAuthorChoices();
            scheduleSyncSelection();
        });
        syncSelectionToList();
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
        toggle.selectedProperty().addListener((o, ov, nv) -> setAuthorSearchActive(nv));
        return toggle;
    }

    /** 作成者絞り込みのON/OFFを反映する（改修）。 */
    private void setAuthorSearchActive(boolean active) {
        authorSearchOn.set(active);
        authorCombo.setVisible(active);
        authorCombo.setManaged(active);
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
            applyAuthorFilter();
        }
    }

    /**
     * PDF内のオブジェクトから作成者名を収集し、コンボボックスへ並べる（改修）。
     * 現在の選択が残っていれば維持し、無ければ「すべて」を選ぶ。
     */
    private void refreshAuthorChoices() {
        String selected = authorCombo.getEditor().getText();
        List<String> authors = new ArrayList<>();
        for (MainViewModel.AnnotationEntry entry : entries) {
            String author = MainViewModel.entryAuthor(entry.annotation()).strip();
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
        applyAuthorFilter();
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

    /** コンボボックスの入力・選択で赤入れ一覧を絞り込む（改修）。 */
    private void applyAuthorFilter() {
        String query = authorCombo.getEditor().getText();
        String normalized = query == null ? "" : query.strip();
        boolean active = authorSearchOn.get() && !normalized.isEmpty()
                && !ALL_EDITORS.equals(normalized);
        // 絞り込みで非表示になった行の選択解除を「一覧からの選択変更」として
        // PDF 側へ反映しない（PDF の選択はそのまま維持し、後段で表示行のみ同期する）
        syncing = true;
        try {
            if (!active) {
                filtered.setPredicate(entry -> true);
            } else {
                String lower = normalized.toLowerCase(java.util.Locale.ROOT);
                filtered.setPredicate(entry -> MainViewModel.entryAuthor(entry.annotation())
                        .strip().toLowerCase(java.util.Locale.ROOT).contains(lower));
            }
        } finally {
            syncing = false;
        }
        scheduleSyncSelection();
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
        if (multiSelect) {
            syncMultipleSelectionToList();
            return;
        }
        MainViewModel.AnnotationEntry current = list.getSelectionModel().getSelectedItem();
        MainViewModel.AnnotationEntry target = MainViewModel.findEntryForSelection(
                list.getItems(), vm.getAnnotations().getSelection(), current);
        if (target == current) {
            // 既に選択中の行はスクロールしない（クリック時に一覧が動くのを防ぐ）
            return;
        }
        setListSelection(target);
    }

    /**
     * PDF上で複数選択されている annotation に対応する行をすべて選択する（改修）。
     * 現在のフォーカス行が選択対象に残っていれば維持し、一覧のスクロール位置を
     * 大きく動かさない。
     */
    private void syncMultipleSelectionToList() {
        List<MainViewModel.AnnotationEntry> matches = MainViewModel.findEntriesForSelection(
                list.getItems(), vm.getAnnotations().getSelection());
        javafx.scene.control.MultipleSelectionModel<MainViewModel.AnnotationEntry> selection =
                list.getSelectionModel();
        if (sameEntries(selection.getSelectedItems(), matches)) {
            return;
        }
        MainViewModel.AnnotationEntry current = selection.getSelectedItem();
        MainViewModel.AnnotationEntry anchor = current != null && matches.contains(current)
                ? current : (matches.isEmpty() ? null : matches.get(0));
        syncing = true;
        try {
            selection.clearSelection();
            for (MainViewModel.AnnotationEntry entry : matches) {
                if (entry != anchor) {
                    selection.select(entry);
                }
            }
            if (anchor != null) {
                // 最後に選択してフォーカス行にする（選択枠・スクロール基準）
                selection.select(anchor);
            }
            // 一覧クリック起点のジャンプではスクロールしない（改修）
            if (!suppressScroll && anchor != null) {
                list.scrollTo(anchor);
            }
        } finally {
            syncing = false;
        }
    }

    /** 2つの選択リストが同じ内容（順序不同）か。 */
    private static boolean sameEntries(List<?> a, List<?> b) {
        return a.size() == b.size() && a.containsAll(b) && b.containsAll(a);
    }

    /** 一覧の選択をプログラム的に切り替える（ジャンプの再入を抑止する）。 */
    private void setListSelection(MainViewModel.AnnotationEntry target) {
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
    private void jumpFromList(MainViewModel.AnnotationEntry entry) {
        jumpFromList(List.of(entry), entry);
    }

    private void jumpFromList(List<MainViewModel.AnnotationEntry> selectedEntries,
            MainViewModel.AnnotationEntry anchor) {
        MainViewModel.AnnotationEntry effectiveAnchor = anchor;
        if (effectiveAnchor == null && !selectedEntries.isEmpty()) {
            effectiveAnchor = selectedEntries.get(selectedEntries.size() - 1);
        }
        suppressScroll = true;
        try {
            vm.jumpToEntries(selectedEntries, effectiveAnchor);
        } finally {
            suppressScroll = false;
        }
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

    private final class EntryCell extends ListCell<MainViewModel.AnnotationEntry> {

        private final Region swatch = new Region();
        private final Label meta = new Label();
        /** 編集済み（作業一覧にも表示される）項目の目印（メタ情報の右側・改修）。 */
        private final Label editedMark = new Label("＊");
        private final HBox metaRow = new HBox(4);
        private final Label summary = new Label();
        private final Label note = new Label();
        private final Button copy = new Button();
        private final VBox box = new VBox(2);
        private final HBox row = new HBox(6);
        private String currentNote = "";

        EntryCell() {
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
            box.getChildren().addAll(metaRow, summary, note);
            HBox.setHgrow(box, Priority.ALWAYS);
            box.setMaxWidth(Double.MAX_VALUE);
            meta.setMaxWidth(Double.MAX_VALUE);
            // セルの幅に合わせて行を折り返す（長い文字列で横スクロールバーを出さない）
            row.prefWidthProperty().bind(Bindings.createDoubleBinding(
                    () -> Math.max(0, getWidth() - 12), widthProperty()));
            row.setAlignment(Pos.TOP_LEFT);
            row.getStyleClass().add("annotation-cell-row");
            row.getChildren().addAll(swatch, box, copy);
            // コピーアイコンは一覧の右端に寄りすぎないよう、少し内側に置く（改修）
            HBox.setMargin(copy, new Insets(0, 10, 0, 4));
            selectedProperty().addListener((o, ov, nv) -> updateCopyVisibility());
            // 作業一覧: 右クリックで「取り消し」メニューを表示する（改修）
            if (workListMode) {
                setOnContextMenuRequested(e -> {
                    MainViewModel.AnnotationEntry entry = getItem();
                    if (entry == null) {
                        return;
                    }
                    MenuItem cancel = new MenuItem("取り消し");
                    cancel.setOnAction(ev -> vm.cancelWorkItem(entry));
                    ContextMenu menu = new ContextMenu(cancel);
                    ContextMenuTracker.show(menu, this, e.getScreenX(), e.getScreenY());
                    e.consume();
                });
            }
        }

        @Override
        protected void updateItem(MainViewModel.AnnotationEntry entry, boolean empty) {
            super.updateItem(entry, empty);
            if (empty || entry == null) {
                currentNote = "";
                setGraphic(null);
                setText(null);
                return;
            }
            String typeLabel = entry.deleted()
                    ? "削除（" + entry.typeLabel() + "）" : entry.typeLabel();
            meta.setText("p." + (entry.pageIndex() + 1) + "  •  " + typeLabel);
            String summaryText = entry.summary();
            summary.setText(summaryText);
            summary.setVisible(!summaryText.isEmpty());
            summary.setManaged(!summaryText.isEmpty());
            // 削除済みの項目は少し薄く表示する
            summary.setOpacity(entry.deleted() ? 0.6 : 1.0);
            // 赤入れ一覧: 作業一覧にも表示される項目（編集・生成したもの）は、
            // メタ情報の右側に「＊」を付けて編集済みであることを示す（改修）。
            boolean editedWorkItem = !workListMode && vm.isWorkListItem(entry.annotation());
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
            updateCopyVisibility();
            setGraphic(row);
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

        /** JavaFX Color（透明度含む）を CSS の #RRGGBB 表記へ変換する。 */
        private static String toCssColor(Color c) {
            return String.format("#%02X%02X%02X",
                    (int) Math.round(c.getRed() * 255),
                    (int) Math.round(c.getGreen() * 255),
                    (int) Math.round(c.getBlue() * 255));
        }
    }
}
