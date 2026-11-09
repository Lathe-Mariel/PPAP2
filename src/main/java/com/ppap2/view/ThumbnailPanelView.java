package com.ppap2.view;

import com.ppap2.model.PdfDocument;
import com.ppap2.viewmodel.MainViewModel;
import com.ppap2.viewmodel.PageThumbnail;
import com.ppap2.viewmodel.ThumbnailViewModel;

import javafx.beans.InvalidationListener;
import javafx.beans.WeakInvalidationListener;
import javafx.collections.ListChangeListener;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.Node;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.DataFormat;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * サムネイル一覧パネル。クリックで対象ページへ移動でき、
 * ドラッグ＆ドロップでページの並べ替えができる（仕様21: 並べ替え）。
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
        list.setCellFactory(v -> new ThumbnailCell());
        list.setItems(thumbnailVm.getThumbnails());

        // サムネイル選択 → 対象ページへ移動
        list.getSelectionModel().selectedIndexProperty().addListener((o, ov, nv) -> {
            if (selectingFromModel || nv.intValue() < 0) {
                return;
            }
            mainVm.getViewer().goToPage(nv.intValue() + 1);
        });

        // ビューアの現在ページ → サムネイル選択を同期
        pageSyncListener = obs -> {
            syncSelectionToCurrentPage();
            int page = thumbnailVm.getCurrentPage();
            if (page > 0 && page <= list.getItems().size()) {
                list.scrollTo(page - 1);
            }
        };
        thumbnailVm.currentPageProperty().addListener(new WeakInvalidationListener(pageSyncListener));

        // ページ編集後の一覧再構築でも現在ページの選択を維持する
        thumbnailVm.getThumbnails().addListener((ListChangeListener<PageThumbnail>) c ->
                syncSelectionToCurrentPage());

        node.setCenter(list);
    }

    public Node getNode() {
        return node;
    }

    /** 現在ページに対応するセルを選択する（選択→移動のフィードバックループをガードで防ぐ）。 */
    private void syncSelectionToCurrentPage() {
        int page = thumbnailVm.getCurrentPage();
        if (page <= 0 || page > list.getItems().size()) {
            return;
        }
        selectingFromModel = true;
        try {
            list.getSelectionModel().select(page - 1);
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
