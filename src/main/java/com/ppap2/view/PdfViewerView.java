package com.ppap2.view;

import java.util.List;

import com.ppap2.adapter.PageRenderCache;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SearchHit;
import com.ppap2.service.PageCoordinateMapper;
import com.ppap2.viewmodel.MainViewModel;
import com.ppap2.viewmodel.PdfViewerViewModel;
import com.ppap2.viewmodel.TextSelectionViewModel;
import com.ppap2.viewmodel.ViewerState;

import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.input.ZoomEvent;
import javafx.scene.layout.StackPane;

/**
 * PDFページ表示ビュー（単一・連続・見開き対応、仮想化）。
 *
 * <p>1インスタンスが1つの {@link ViewerState} を表示する。
 * 分割表示では2インスタンスを上下に並べ、ミラー同期は ViewModel が担う。</p>
 */
public final class PdfViewerView {

    private static final double ZOOM_WHEEL_FACTOR = 1.1;

    private final MainViewModel mainVm;
    private final PdfViewerViewModel vm;
    private final ViewerState state;
    private final boolean primary;
    private final ScrollPane scrollPane;
    private final StackPane content;
    private final Label emptyLabel;
    private final PageLayoutEngine engine;
    /** コメントのミニウィンドウ（1ビューアに1つ）。 */
    private final CommentPopupView commentPopup;
    /** Text Select の選択状態（1ビューアに1つ、仕様10）。 */
    private final TextSelectionViewModel textSelection;
    /** スクロール追跡由来のページ変更で、ページ先頭へ再スクロールしないためのガード。 */
    private boolean pageChangeFromScroll;
    /** モデル由来のスクロール設定で、状態を書き戻さないためのガード。 */
    private boolean scrollChangeFromState;
    /** ピンチジェスチャ開始時のズーム中心（ズーム補正用）。 */
    private Point2D gestureContentAnchor;
    private double gestureStartZoom;
    private double gestureViewportAnchorX;
    private double gestureViewportAnchorY;

    public PdfViewerView(MainViewModel mainVm, ViewerState state, boolean primary) {
        this.mainVm = mainVm;
        this.vm = mainVm.getViewer();
        this.state = state;
        this.primary = primary;

        engine = new PageLayoutEngine(this::renderSlot);
        // リスナーは変更時のみ発火するため、初期表示方式（デフォルト: 連続）を反映しておく
        engine.setMode(vm.getPageLayout());
        content = new StackPane(engine);
        content.getStyleClass().add("pdf-content-holder");

        emptyLabel = new Label("PDFをドラッグ＆ドロップ または ファイル→開く");
        emptyLabel.getStyleClass().add("empty-label");
        content.getChildren().add(emptyLabel);

        scrollPane = new ScrollPane(content);
        scrollPane.getStyleClass().add("pdf-scroll");
        scrollPane.setFitToWidth(false);
        scrollPane.setFitToHeight(false);
        scrollPane.setPannable(false);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);

        commentPopup = new CommentPopupView(mainVm.getAnnotations());
        textSelection = new TextSelectionViewModel(mainVm.getTextExtractor());

        installListeners();
        installInputHandlers();
    }

    public Node getNode() {
        return scrollPane;
    }

    public ScrollPane getScrollPane() {
        return scrollPane;
    }

    // --------------------------------------------- annotation overlay wiring

    MainViewModel getMainVm() {
        return mainVm;
    }

    ViewerState getState() {
        return state;
    }

    /** このビューアの Text Select 選択状態（仕様10）。 */
    TextSelectionViewModel getTextSelection() {
        return textSelection;
    }

    /** コメントのミニウィンドウを開く（仕様12）。 */
    void showCommentPopup(CommentAnnotation comment, AnnotationNode node) {
        commentPopup.show(comment, node);
    }

    void hideCommentPopup() {
        commentPopup.hide();
    }

    /** annotation 操作後、矢印キー移動等を受け付けるためフォーカスを戻す。 */
    void requestFocusForViewer() {
        scrollPane.requestFocus();
    }

    // -------------------------------------------------------------- wiring

    private void installListeners() {
        vm.documentProperty().addListener((o, ov, nv) -> {
            emptyLabel.setVisible(nv == null);
            emptyLabel.setManaged(nv == null);
            engine.setDocument(nv);
            Platform.runLater(this::updateVisibleAndTrack);
        });
        // ページ編集（挿入・削除・回転・複製・並べ替え・結合・分割）後の再構築
        mainVm.structureVersionProperty().addListener((o, ov, nv) -> {
            PdfDocument doc = vm.getDocument();
            if (doc != null) {
                engine.setDocument(doc);
                Platform.runLater(this::updateVisibleAndTrack);
            }
        });
        vm.pageLayoutProperty().addListener((o, ov, nv) -> {
            engine.setMode(nv);
            if (nv == PdfViewerViewModel.PageLayout.SINGLE) {
                engine.setCurrentPageIndex(state.getPage() - 1);
            }
            Platform.runLater(() -> {
                scrollToPageTop(state.getPage() - 1);
                updateVisibleAndTrack();
            });
        });
        state.pageProperty().addListener((o, ov, nv) -> handlePageChange(nv.intValue()));
        state.zoomProperty().addListener((o, ov, nv) -> {
            engine.setZoom(nv.doubleValue());
            Platform.runLater(this::updateVisible);
        });
        state.scrollPositionProperty().addListener((o, ov, nv) -> {
            if (!scrollChangeFromState) {
                scrollPane.setVvalue(nv.doubleValue());
            }
        });

        // ビューアがフォーカスを得たら、ズム等の
        // ツールバー操作の対象（アクティブビュー）にする
        scrollPane.focusedProperty().addListener((o, ov, nv) -> {
            if (nv) {
                vm.setActiveState(state);
            }
        });
        scrollPane.vvalueProperty().addListener((o, ov, nv) -> {
            if (!scrollChangeFromState) {
                state.setScrollPosition(nv.doubleValue());
            }
            updateVisibleAndTrack();
        });
        scrollPane.hvalueProperty().addListener((o, ov, nv) -> updateVisible());
        scrollPane.widthProperty().addListener((o, ov, nv) -> updateVisible());
        scrollPane.heightProperty().addListener((o, ov, nv) -> updateVisible());
        engine.layoutBoundsProperty().addListener((o, ov, nv) -> updateVisible());
        mainVm.getSearch().currentHitProperty().addListener((o, ov, nv) ->
                Platform.runLater(() -> Platform.runLater(
                        () -> ensureSearchHitVisible(nv))));
    }

    private void handlePageChange(int page1based) {
        int index = page1based - 1;
        if (vm.getPageLayout() == PdfViewerViewModel.PageLayout.SINGLE) {
            engine.setCurrentPageIndex(index);
            Platform.runLater(this::updateVisibleAndTrack);
            return;
        }
        if (pageChangeFromScroll) {
            // スクロール結果としてのページ変化 → スクロール位置はそのまま
            Platform.runLater(this::updateVisible);
            return;
        }
        scrollToPageTop(index);
        updateVisibleAndTrack();
    }

    /** 指定ページのスロット上端がビューポート上端に来るようスクロールする。 */
    private void scrollToPageTop(int index) {
        PdfDocument doc = vm.getDocument();
        if (doc == null || index < 0 || index >= doc.getPageCount()) {
            return;
        }
        Bounds engineBounds = engine.getBoundsInParent();
        double slotY = engineBounds.getMinY() + engine.slotTopY(index);
        double viewportH = scrollPane.getHeight();
        double maxScroll = Math.max(0, content.getHeight() - viewportH);
        scrollChangeFromState = true;
        try {
            scrollPane.setVvalue(maxScroll <= 0 ? 0 : Math.min(1, slotY / maxScroll));
        } finally {
            scrollChangeFromState = false;
        }
    }

    // ----------------------------------------------------------- visibility

    /** 可視矩形を更新し、必要なら現在ページ・スキャン状態を追跡する。 */
    private void updateVisibleAndTrack() {
        updateVisible();
        int top = engine.getTopVisiblePage();
        if (top >= 0) {
            int topPage = top + 1;
            if (topPage != state.getPage()) {
                pageChangeFromScroll = true;
                try {
                    state.setPage(topPage);
                } finally {
                    pageChangeFromScroll = false;
                }
            }
            if (primary) {
                mainVm.notifyActivePageChanged(top);
            }
        }
    }

    private void updateVisible() {
        PdfDocument doc = vm.getDocument();
        if (doc == null) {
            engine.updateVisibleRect(new Rectangle2D(0, 0, 0, 0));
            return;
        }
        Bounds engineBounds = engine.getBoundsInParent();
        double viewportW = scrollPane.getWidth();
        double viewportH = scrollPane.getHeight();
        double contentW = content.getWidth();
        double contentH = content.getHeight();
        double scrollX = scrollPane.getHvalue() * Math.max(0, contentW - viewportW);
        double scrollY = scrollPane.getVvalue() * Math.max(0, contentH - viewportH);
        Rectangle2D visible = new Rectangle2D(
                scrollX - engineBounds.getMinX(),
                scrollY - engineBounds.getMinY(),
                viewportW,
                viewportH);
        engine.updateVisibleRect(visible);
    }

    // -------------------------------------------------------------- render

    private void renderSlot(PageLayoutEngine.Slot slot) {
        PdfDocument doc = vm.getDocument();
        PageNode node = slot.node;
        if (doc == null || node == null) {
            return;
        }
        // annotation オーバーレイの管理コントローラを実体化する
        if (node.getOverlayController() == null) {
            node.setOverlayController(new AnnotationOverlayController(this, node));
        }
        int pageIndex = slot.pageIndex;
        float scale = PageRenderCache.renderScaleFor(state.getZoom());
        mainVm.getRenderCache().requestRender(doc, pageIndex, scale, img -> {
            if (slot.node == node) {
                node.setImage(img);
            }
        });
    }

    // --------------------------------------------------------------- input

    private void installInputHandlers() {
        // 矢印キーで選択中 annotation を移動（1回 = 1 Undo、Shiftで10pt）
        scrollPane.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.isControlDown() || e.isAltDown() || e.isShortcutDown()
                    || e.getTarget() instanceof javafx.scene.control.TextInputControl) {
                return;
            }
            List<PdfAnnotationObject> selection =
                    List.copyOf(mainVm.getAnnotations().getSelection());
            if (selection.isEmpty()) {
                return;
            }
            double dx;
            double dy;
            switch (e.getCode()) {
                case LEFT -> {
                    dx = -1;
                    dy = 0;
                }
                case RIGHT -> {
                    dx = 1;
                    dy = 0;
                }
                case UP -> {
                    dx = 0;
                    dy = -1;
                }
                case DOWN -> {
                    dx = 0;
                    dy = 1;
                }
                default -> {
                    return;
                }
            }
            e.consume();
            double step = e.isShiftDown() ? 10 : 1;
            PdfPage page = mainVm.getAnnotations().selectionPageProperty().get();
            if (page == null) {
                return;
            }
            Point2D user = displayDeltaToUser(dx * step, dy * step, page);
            mainVm.getAnnotations().move(selection, user.getX(), user.getY());
        });
        // Ctrl+ホイール: 上回転で拡大・下回転で縮小。マウス位置をズームの中心とする
        scrollPane.addEventFilter(ScrollEvent.SCROLL, e -> {
            if (!e.isControlDown()) {
                return;
            }
            e.consume();
            double current = state.getZoom();
            double next = e.getDeltaY() > 0 ? current * ZOOM_WHEEL_FACTOR
                    : current / ZOOM_WHEEL_FACTOR;
            Point2D contentAnchor = content.sceneToLocal(e.getSceneX(), e.getSceneY());
            Point2D viewportAnchor = viewportAnchor(e.getSceneX(), e.getSceneY());
            vm.setZoom(next, state);
            queueZoomAnchor(contentAnchor, current,
                    viewportAnchor.getX(), viewportAnchor.getY());
        });
        // ピンチズーム: ジェスチャ開始位置をズームの中心とする
        scrollPane.addEventFilter(ZoomEvent.ZOOM_STARTED, e -> {
            gestureStartZoom = state.getZoom();
            gestureContentAnchor = content.sceneToLocal(e.getSceneX(), e.getSceneY());
            Point2D viewportAnchor = viewportAnchor(e.getSceneX(), e.getSceneY());
            gestureViewportAnchorX = viewportAnchor.getX();
            gestureViewportAnchorY = viewportAnchor.getY();
        });
        scrollPane.addEventFilter(ZoomEvent.ZOOM, e -> {
            e.consume();
            vm.setZoom(state.getZoom() * e.getZoomFactor(), state);
            if (gestureContentAnchor != null) {
                queueZoomAnchor(gestureContentAnchor, gestureStartZoom,
                        gestureViewportAnchorX, gestureViewportAnchorY);
            }
        });
        scrollPane.setOnKeyPressed(e -> {
            if (e.isControlDown()) {
                return;
            }
            switch (e.getCode()) {
                case PAGE_DOWN -> {
                    vm.nextPage(state);
                    e.consume();
                }
                case PAGE_UP -> {
                    vm.previousPage(state);
                    e.consume();
                }
                case HOME -> {
                    vm.goToPage(1, state);
                    e.consume();
                }
                case END -> {
                    vm.goToPage(vm.getPageCount(), state);
                    e.consume();
                }
                default -> {
                }
            }
        });
    }

    /**
     * ズーム後、アンカー（マウス位置・ピンチ中心）が同じ画面位置に留まるよう
     * スクロール位置を補正する。
     *
     * <p>2つ目の {@link Platform#runLater}（次パルス先頭）で適用することで
     * ズーム後のレイアウト確定後のコンテンツ寸法を用いる。補正は適用時点の
     * ズーム比率から毎回計算するため、連続ジェスチャ中の複数投入でも冪等。</p>
     *
     * @param contentAnchor ズーム前のコンテンツ座標系でのアンカー位置
     * @param zoomAtCapture アンカー取得時のズーム
     */
    private void queueZoomAnchor(Point2D contentAnchor, double zoomAtCapture,
            double viewportAnchorX, double viewportAnchorY) {
        Platform.runLater(() -> Platform.runLater(() -> {
            if (contentAnchor == null) {
                return;
            }
            // ズームによりコンテンツ上の同じ位置は比率倍へ写るため、アンカーも同率で写す
            double ratio = state.getZoom() / zoomAtCapture;
            Bounds viewport = scrollPane.getViewportBounds();
            double viewW = viewport == null ? scrollPane.getWidth() : viewport.getWidth();
            double viewH = viewport == null ? scrollPane.getHeight() : viewport.getHeight();
            double maxW = Math.max(0, content.getWidth() - viewW);
            double maxH = Math.max(0, content.getHeight() - viewH);
            double targetX = contentAnchor.getX() * ratio - viewportAnchorX;
            double targetY = contentAnchor.getY() * ratio - viewportAnchorY;
            scrollChangeFromState = true;
            try {
                scrollPane.setHvalue(maxW <= 0 ? 0 : clamp01(targetX / maxW));
                scrollPane.setVvalue(maxH <= 0 ? 0 : clamp01(targetY / maxH));
            } finally {
                scrollChangeFromState = false;
            }
            updateVisible();
        }));
    }

    /** 検索フォーカスを画面端からどれだけ離すか（コンテンツpx）。 */
    private static final double SEARCH_FOCUS_MARGIN = 24;

    /**
     * 検索フォーカス（改修）: ズーム100%超のとき、検索対象がビューポートから
     * はみ出していれば最小限だけスクロールして画面に表示する。
     *
     * <p>次候補/前候補の移動はまずページ先頭へのスクロールとして反映されるため、
     * 2つ目の {@link Platform#runLater}（次パルス先頭）でレイアウト確定後の
     * 座標系を用いて判定する。画面内に既にある場合はスクロールしない。</p>
     */
    private void ensureSearchHitVisible(SearchHit hit) {
        PdfDocument doc = vm.getDocument();
        if (hit == null || doc == null || state.getZoom() <= 1.0) {
            return;
        }
        if (hit.getPageIndex() < 0 || hit.getPageIndex() >= doc.getPageCount()) {
            return;
        }
        PageLayoutEngine.Slot slot = engine.findSlot(hit.getPageIndex());
        if (slot == null) {
            return;
        }
        // 検索対象矩形（コンテンツ座標）= スロット位置 + 対象の表示空間矩形 × ズーム
        Bounds engineBounds = engine.getBoundsInParent();
        double zoom = state.getZoom();
        Rectangle2D hitBounds = hit.getBounds();
        double minX = engineBounds.getMinX() + slot.x + hitBounds.getMinX() * zoom;
        double minY = engineBounds.getMinY() + slot.y + hitBounds.getMinY() * zoom;
        double maxX = engineBounds.getMinX() + slot.x + hitBounds.getMaxX() * zoom;
        double maxY = engineBounds.getMinY() + slot.y + hitBounds.getMaxY() * zoom;
        // 現在の可視矩形（コンテンツ座標）
        Bounds viewport = scrollPane.getViewportBounds();
        double viewW = viewport == null ? scrollPane.getWidth() : viewport.getWidth();
        double viewH = viewport == null ? scrollPane.getHeight() : viewport.getHeight();
        double maxW = Math.max(0, content.getWidth() - viewW);
        double maxH = Math.max(0, content.getHeight() - viewH);
        double scrollX = scrollPane.getHvalue() * maxW;
        double scrollY = scrollPane.getVvalue() * maxH;
        boolean outLeft = minX - SEARCH_FOCUS_MARGIN < scrollX;
        boolean outRight = maxX + SEARCH_FOCUS_MARGIN > scrollX + viewW;
        boolean outTop = minY - SEARCH_FOCUS_MARGIN < scrollY;
        boolean outBottom = maxY + SEARCH_FOCUS_MARGIN > scrollY + viewH;
        if (!(outLeft || outRight || outTop || outBottom)) {
            return; // 画面内 → スクロールしない
        }
        // 最小限のスクロール量で対象を画面に入れる
        double newScrollX = scrollX;
        if (outLeft) {
            newScrollX = minX - SEARCH_FOCUS_MARGIN;
        } else if (outRight) {
            newScrollX = maxX + SEARCH_FOCUS_MARGIN - viewW;
        }
        double newScrollY = scrollY;
        if (outTop) {
            newScrollY = minY - SEARCH_FOCUS_MARGIN;
        } else if (outBottom) {
            newScrollY = maxY + SEARCH_FOCUS_MARGIN - viewH;
        }
        scrollChangeFromState = true;
        try {
            if (newScrollX != scrollX) {
                scrollPane.setHvalue(maxW <= 0 ? 0 : clamp01(newScrollX / maxW));
            }
            if (newScrollY != scrollY) {
                scrollPane.setVvalue(maxH <= 0 ? 0 : clamp01(newScrollY / maxH));
            }
        } finally {
            scrollChangeFromState = false;
        }
        updateVisible();
    }

    /** シーン座標の点をビューポート内の位置へ変換する（スクロール補正の基準点）。 */
    private Point2D viewportAnchor(double sceneX, double sceneY) {
        Point2D local = scrollPane.sceneToLocal(sceneX, sceneY);
        Bounds viewport = scrollPane.getViewportBounds();
        return new Point2D(local.getX() - (viewport == null ? 0 : viewport.getMinX()),
                local.getY() - (viewport == null ? 0 : viewport.getMinY()));
    }

    private static double clamp01(double v) {
        return Math.max(0, Math.min(1, v));
    }

    /** 表示空間の移動デルタをユーザー空間のデルタへ変換する（ページ回転を考慮）。 */
    private static Point2D displayDeltaToUser(double dx, double dy, PdfPage page) {
        Point2D origin = PageCoordinateMapper.toUser(0, 0, page);
        Point2D moved = PageCoordinateMapper.toUser(dx, dy, page);
        return new Point2D(moved.getX() - origin.getX(), moved.getY() - origin.getY());
    }
}
