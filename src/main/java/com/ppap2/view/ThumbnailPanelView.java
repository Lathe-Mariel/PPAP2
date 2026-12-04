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
import java.util.List;

import com.ppap2.model.PdfDocument;
import com.ppap2.viewmodel.MainViewModel;
import com.ppap2.viewmodel.PageThumbnail;
import com.ppap2.viewmodel.ThumbnailViewModel;

import javafx.beans.InvalidationListener;
import javafx.beans.WeakInvalidationListener;
import javafx.collections.ListChangeListener;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SelectionMode;
import javafx.scene.Node;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.DataFormat;
import javafx.scene.input.Dragboard;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

/**
 * サムネイル一覧パネル。クリックで対象ページへ移動でき、
 * ドラッグ＆ドロップでページの並べ替えができる（仕様21: 並べ替え）。
 * 右クリックでページ編集のコンテキストメニュー（ページ削除・空白ページ挿入・別PDF挿入）。
 * Ctrl/Shift クリックで複数ページを選択でき、複数選択時のメニューは「ページ削除」のみ（改修）。
 * ListViewの仮想化に合わせ、表示されたセルのみサムネイルをレンダリングする。
 */
public final class ThumbnailPanelView {

    private static final double THUMB_WIDTH = 116;

    /** ドラッグ中セルの識別用データ形式。 */
    private static final DataFormat DRAGGED_PAGE = new DataFormat("ppap2/dragged-page");

    /** ドロップ先セルの強調表示用スタイルクラス。 */
    private static final String DROP_TARGET_STYLE = "thumbnail-drop-target";

    private final BorderPane node;
    private final ListView<PageThumbnail> list;
    private final ThumbnailViewModel thumbnailVm;
    private final MainViewModel mainVm;
    /** モデル由来の選択変更で、選択→移動フィードバックループを防ぐガード。 */
    private boolean selectingFromModel;
    /** サムネイル一覧内の操作でページ移動した際、一覧自体のスクロールを防ぐガード（改修）。 */
    private boolean navigatingFromList;
    /** 右クリック直前の複数選択（ListView の既定操作で崩れた場合の復元用・改修）。 */
    private List<Integer> selectionBeforeRightClick = List.of();
    /** WeakInvalidationListener に渡すための強参照（GCによる動作停止を防ぐ）。 */
    @SuppressWarnings("unused")
    private final InvalidationListener pageSyncListener;

    public ThumbnailPanelView(MainViewModel mainVm, ThumbnailViewModel thumbnailVm) {
        this.mainVm = mainVm;
        this.thumbnailVm = thumbnailVm;
        this.node = new BorderPane();
        node.getStyleClass().add("thumbnail-panel");

        Label header = new Label("サムネイル");
        header.getStyleClass().add("panel-header");
        BorderPane.setAlignment(header, javafx.geometry.Pos.CENTER);
        node.setTop(header);

        list = new ListView<>();
        list.getStyleClass().add("thumbnail-list");
        // 改修: Ctrl/Shift クリックで複数ページを選択できるようにする
        list.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        // 改修: 右クリックで ListView が選択を単一に変えても、直前の複数選択を
        // 復元できるよう、プレス時点の選択を控える（キャプチャ段階で実行）
        list.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (e.getButton() == MouseButton.SECONDARY) {
                selectionBeforeRightClick =
                        List.copyOf(list.getSelectionModel().getSelectedIndices());
            } else {
                // 通常クリックで選択が変わったら、古い右クリック時の記憶は捨てる
                selectionBeforeRightClick = List.of();
            }
        });
        list.setCellFactory(v -> new ThumbnailCell());
        list.setItems(thumbnailVm.getThumbnails());

        // サムネイル選択 → 対象ページへ移動
        // 改修: クリック起点の移動では、移動後の同期処理で一覧自体をスクロールさせない
        // （クリックしたセルの位置が動くと操作感が悪いため）。
        list.getSelectionModel().selectedIndexProperty().addListener((o, ov, nv) -> {
            if (selectingFromModel || nv.intValue() < 0) {
                return;
            }
            navigatingFromList = true;
            try {
                mainVm.getViewer().goToPage(nv.intValue() + 1);
            } finally {
                navigatingFromList = false;
            }
        });

        // ビューアの現在ページ → サムネイル選択を同期
        pageSyncListener = obs -> {
            syncSelectionToCurrentPage();
            if (navigatingFromList) {
                return;
            }
            int page = thumbnailVm.getCurrentPage();
            if (page > 0 && page <= list.getItems().size()) {
                list.scrollTo(page - 1);
            }
        };
        thumbnailVm.currentPageProperty().addListener(new WeakInvalidationListener(pageSyncListener));

        // ページ編集後の一覧再構築でも現在ページの選択を維持する
        // （構成が変わった古い複数選択は解除する・改修）
        thumbnailVm.getThumbnails().addListener((ListChangeListener<PageThumbnail>) c -> {
            list.getSelectionModel().clearSelection();
            syncSelectionToCurrentPage();
        });

        node.setCenter(list);
    }

    public Node getNode() {
        return node;
    }

    /**
     * 右クリック時点の複数選択を返す（右クリックしたページが選択に含まれる場合のみ・改修）。
     * 含まれない場合や単一選択の場合は null。
     */
    private List<Integer> multiSelectionForRightClick(PdfDocument doc, int pageIndex) {
        List<Integer> before = validIndices(selectionBeforeRightClick, doc);
        if (before.size() > 1 && before.contains(pageIndex)) {
            return before;
        }
        List<Integer> current = validIndices(
                list.getSelectionModel().getSelectedIndices(), doc);
        return current.size() > 1 && current.contains(pageIndex) ? current : null;
    }

    /** 文書の範囲内のページインデックスだけを昇順で返す（改修）。 */
    private static List<Integer> validIndices(List<Integer> indices, PdfDocument doc) {
        if (indices == null) {
            return List.of();
        }
        return indices.stream()
                .filter(index -> index != null && index >= 0
                        && index < doc.getPageCount())
                .sorted()
                .toList();
    }

    /** 複数選択を復元する（選択変更によるページ移動は抑止する・改修）。 */
    private void restoreSelection(List<Integer> indices) {
        if (indices.isEmpty()) {
            return;
        }
        selectingFromModel = true;
        try {
            list.getSelectionModel().clearSelection();
            list.getSelectionModel().selectIndices(indices.get(0),
                    indices.subList(1, indices.size()).stream()
                            .mapToInt(Integer::intValue).toArray());
        } finally {
            selectingFromModel = false;
        }
    }

    /** 現在ページに対応するセルを選択する（選択→移動のフィードバックループをガードで防ぐ）。 */
    private void syncSelectionToCurrentPage() {
        int page = thumbnailVm.getCurrentPage();
        if (page <= 0 || page > list.getItems().size()) {
            return;
        }
        // 改修: 現在ページが複数選択の1つなら、その選択を維持する
        // （サムネイルクリックによるページ移動で複数選択が解除されるのを防ぐ）
        if (list.getSelectionModel().getSelectedIndices().contains(page - 1)) {
            return;
        }
        selectingFromModel = true;
        try {
            list.getSelectionModel().clearAndSelect(page - 1);
        } finally {
            selectingFromModel = false;
        }
    }

    /** サムネイルの生成・破棄をセルの生成に合わせて行うセル。 */
    private final class ThumbnailCell extends ListCell<PageThumbnail> {

        private final VBox box;
        private final StackPane imageHolder;
        private final ImageView imageView;
        private final Label pageLabel;
        private PageThumbnail boundItem;

        ThumbnailCell() {
            getStyleClass().add("thumbnail-cell");
            box = new VBox(4);
            box.getStyleClass().add("thumbnail-box");
            imageHolder = new StackPane();
            imageHolder.getStyleClass().add("thumbnail-image-holder");
            imageView = new ImageView();
            imageView.setPreserveRatio(true);
            imageView.setFitWidth(THUMB_WIDTH);
            imageView.setSmooth(true);
            imageHolder.getChildren().add(imageView);
            pageLabel = new Label();
            pageLabel.getStyleClass().add("thumbnail-page-label");
            box.getChildren().addAll(imageHolder, pageLabel);
            setGraphic(box);
            setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
            installDragHandlers();
            installContextMenu();
        }

        /** ドラッグ＆ドロップによる並べ替え（仕様21: 1回の移動 = 1 Undo）。 */
        private void installDragHandlers() {
            setOnDragDetected(e -> {
                PageThumbnail item = getItem();
                if (item == null) {
                    return;
                }
                Dragboard board = startDragAndDrop(TransferMode.MOVE);
                ClipboardContent content = new ClipboardContent();
                content.put(DRAGGED_PAGE, item.getPageIndex());
                board.setContent(content);
                e.consume();
            });
            setOnDragOver(e -> {
                if (e.getGestureSource() != this
                        && e.getDragboard().hasContent(DRAGGED_PAGE)) {
                    e.acceptTransferModes(TransferMode.MOVE);
                }
                e.consume();
            });
            setOnDragEntered(e -> {
                if (e.getGestureSource() != this
                        && e.getDragboard().hasContent(DRAGGED_PAGE)
                        && !getStyleClass().contains(DROP_TARGET_STYLE)) {
                    getStyleClass().add(DROP_TARGET_STYLE);
                }
            });
            setOnDragExited(e -> getStyleClass().remove(DROP_TARGET_STYLE));
            setOnDragDropped(e -> {
                boolean done = false;
                if (e.getDragboard().hasContent(DRAGGED_PAGE) && getItem() != null) {
                    int from = (Integer) e.getDragboard().getContent(DRAGGED_PAGE);
                    // to = 除去後の挿入位置 ≒ ドロップ先セルの位置へ移動する
                    mainVm.getPageEditor().movePage(from, getItem().getPageIndex());
                    done = true;
                }
                getStyleClass().remove(DROP_TARGET_STYLE);
                e.setDropCompleted(done);
                e.consume();
            });
        }

        /** サムネイル右クリックのコンテキストメニュー（ページ削除・空白ページ挿入・別PDF挿入）。 */
        private void installContextMenu() {
            setOnContextMenuRequested(e -> {
                PageThumbnail item = getItem();
                PdfDocument doc = mainVm.getViewer().getDocument();
                if (item == null || doc == null
                        || item.getPageIndex() < 0
                        || item.getPageIndex() >= doc.getPageCount()) {
                    return;
                }
                int pageIndex = item.getPageIndex();
                // 改修: 複数選択中にその選択内を右クリックした場合は、
                // 選択を復元して維持し、メニューは「ページ削除」だけにする
                List<Integer> multi = multiSelectionForRightClick(doc, pageIndex);
                if (multi != null) {
                    restoreSelection(multi);
                    MenuItem delete = new MenuItem("ページ削除");
                    delete.setOnAction(ev ->
                            mainVm.getPageEditor().deletePages(multi));
                    ContextMenu menu = new ContextMenu(delete);
                    ContextMenuTracker.show(menu, this, e.getScreenX(), e.getScreenY());
                    e.consume();
                    return;
                }
                // 右クリックしたページを選択し、操作対象を示す（単一選択）
                list.getSelectionModel().clearAndSelect(pageIndex);
                MenuItem delete = new MenuItem("ページ削除");
                delete.setOnAction(ev -> mainVm.getPageEditor().deletePage(pageIndex));
                MenuItem blank = new MenuItem("空白ページを挿入");
                blank.setOnAction(ev ->
                        mainVm.getPageEditor().insertBlankPageAt(pageIndex + 1));
                MenuItem otherPdf = new MenuItem("別PDFを後ろに挿入");
                otherPdf.setOnAction(ev -> insertOtherPdfAfter(pageIndex));
                ContextMenu menu = new ContextMenu(delete, blank, otherPdf);
                ContextMenuTracker.show(menu, this, e.getScreenX(), e.getScreenY());
                e.consume();
            });
        }

        /** 挿入するPDFファイルを選び、指定ページの直後に挿入する。 */
        private void insertOtherPdfAfter(int pageIndex) {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("挿入するPDFファイルを選択");
            chooser.getExtensionFilters().add(
                    new FileChooser.ExtensionFilter("PDFファイル (*.pdf)", "*.pdf"));
            File file = chooser.showOpenDialog(
                    getScene() == null ? null : getScene().getWindow());
            if (file != null) {
                mainVm.getPageEditor().insertPdf(file.toPath(), pageIndex + 1, "他PDF挿入");
            }
        }

        @Override
        protected void updateItem(PageThumbnail item, boolean empty) {
            super.updateItem(item, empty);
            if (boundItem != null) {
                imageView.imageProperty().unbind();
                boundItem = null;
            }
            if (empty || item == null) {
                box.setVisible(false);
                return;
            }
            box.setVisible(true);
            boundItem = item;
            pageLabel.setText(String.valueOf(item.getPageIndex() + 1));
            // プレースホルダのサイズをアスペクト比に合わせる
            double h = THUMB_WIDTH / Math.max(0.2, item.getAspectRatio());
            imageHolder.setPrefSize(THUMB_WIDTH, h);
            imageView.setFitWidth(THUMB_WIDTH);
            imageView.imageProperty().bind(item.imageProperty());
            requestThumbnail(item);
        }

        private void requestThumbnail(PageThumbnail item) {
            PdfDocument doc = mainVm.getViewer().getDocument();
            if (doc == null || item.getPageIndex() >= doc.getPageCount()) {
                return;
            }
            int pageIndex = item.getPageIndex();
            double displayWidth = doc.getPage(pageIndex).getDisplayWidth();
            if (displayWidth <= 0) {
                return;
            }
            float scale = (float) (THUMB_WIDTH / displayWidth);
            mainVm.getRenderCache().requestRender(doc, pageIndex, scale, img -> {
                if (getItem() == item) {
                    item.imageProperty().set(img);
                }
            });
        }
    }
}
