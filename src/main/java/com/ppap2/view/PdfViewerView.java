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

import java.text.MessageFormat;
import java.util.List;
import java.util.function.UnaryOperator;

import com.ppap2.adapter.PageRenderCache;
import com.ppap2.ai.AiReviewItem;
import com.ppap2.ai.AiReviewMark;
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

import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.geometry.Bounds;
import javafx.geometry.Orientation;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.input.ZoomEvent;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.Rectangle;
import javafx.util.StringConverter;

/**
 * PDFページ表示ビュー（単一・連続・見開き対応、仮想化）。
 *
 * <p>1インスタンスが1つの {@link ViewerState} を表示する。
 * 分割表示では2インスタンスを上下に並べ、ミラー同期は ViewModel が担う。</p>
 */
public final class PdfViewerView {

    /** ホイール1ノッチあたりのズーム倍率。 */
    private static final double ZOOM_WHEEL_FACTOR = 1.1;
    /** ホイール1ノッチ分の deltaY（Windows）。トラックパッドの微小デルタを比例配分する。 */
    private static final double ZOOM_WHEEL_DELTA_UNIT = 40.0;
    /** 1イベントで適用する最大ノッチ数（加速付きホイールの大ジャンプを抑える）。 */
    private static final double ZOOM_WHEEL_MAX_NOTCHES = 2.0;
    /**
     * ホイールズームの平滑化時定数（秒）。フレームごとに目標値へ指数的に近づける。
     * 小さすぎるとカクつき、大きすぎると追従が遅れる。
     */
    private static final double ZOOM_SMOOTH_TAU = 0.07;
    /** 平滑化を終了するズーム比の差（目標に対する相対値）。 */
    private static final double ZOOM_SMOOTH_EPSILON = 0.0015;
    /** ズームのプリセット倍率。 */
    private static final double[] ZOOM_PRESETS = {0.25, 0.5, 1.0, 1.5, 2.0, 4.0};
    /** フローティングパネルの高さ（px）。 */
    private static final double PANEL_HEIGHT = 30;
    /** フローティングパネルと横スクロールバーの間隔（px・改修）。 */
    private static final double PANEL_BOTTOM_GAP = 4;
    /** フローティングパネルの幅（ビューア幅に対する比率）。 */
    private static final double PANEL_WIDTH_RATIO = 0.8;
    /** 文書未読込（背景画像を表示する）状態を表す疑似クラス（改修）。 */
    private static final PseudoClass NO_DOCUMENT = PseudoClass.getPseudoClass("nodocument");
    /** 未読込時の背景画像の表示倍率（ビューア寸法に対する比率・改修）。 */
    private static final double EMPTY_IMAGE_RATIO = 0.7;
    /** 未読込時の背景画像の不透明度（改修）。 */
    private static final double EMPTY_IMAGE_OPACITY = 0.5;

    private final MainViewModel mainVm;
    private final PdfViewerViewModel vm;
    private final ViewerState state;
    private final boolean primary;
    /** スクロールペインとフローティングパネルを重ねたビューア全体。 */
    private final StackPane root;
    private final ScrollPane scrollPane;
    private final StackPane content;
    private final Label emptyLabel;
    /** 文書未読込時にビューア背景として表示する画像レイヤー（改修）。 */
    private final Region emptyBackground;
    /** 背景画像そのもの（表示倍率・不透明度を個別に制御する・改修）。 */
    private final ImageView emptyImage;
    private final PageLayoutEngine engine;
    /** このビューア専用のページ選択・ズームのフローティングパネル。 */
    private final FloatingPanelView floatingPanel;
    /** 位置調整のため高さを監視している横スクロールバー（改修）。 */
    private ScrollBar observedHorizontalBar;
    private final ComboBox<Double> zoomCombo;
    private final TextField pageField;
    private final Label pageCountLabel;
    private final Button prevButton;
    private final Button nextButton;
    /** フローティングパネルの「参照オーバレイ」表示切替ラベル（改修）。 */
    private final Label referenceOverlayToggle;
    /** コメントのミニウィンドウ（1ビューアに1つ）。 */
    private final CommentPopupView commentPopup;
    /** Text Select の選択状態（1ビューアに1つ、仕様10）。 */
    private final TextSelectionViewModel textSelection;
    /** スクロール追跡由来のページ変更で、ページ先頭へ再スクロールしないためのガード。 */
    private boolean pageChangeFromScroll;
    /** モデル由来のスクロール設定で、状態を書き戻さないためのガード。 */
    private boolean scrollChangeFromState;
    /** ピンチジェスチャ開始時に取得したズームアンカー（ズーム補正用）。 */
    private ZoomAnchor gestureAnchor;
    /** Ctrl+ホイール・ピンチなど、明示的なアンカー付きのズーム変更であることを示すフラグ。 */
    private boolean anchoredZoomChange;
    /** ズーム補正中にスクロール追跡による現在ページ更新を抑止するフラグ。 */
    private boolean pageTrackSuppressed;
    /** ズーム変更の通し番号（追跡抑止の解除判定用）。 */
    private long zoomSequence;
    /** ホイールズームの目標倍率（アニメーション中は現在値より先を行く）。 */
    private double smoothZoomTarget = 1.0;
    /** ホイールズームで固定するマウス位置のアンカー（最新のイベント位置）。 */
    private ZoomAnchor smoothZoomAnchor;
    /** 前フレームで適用したズームのアンカー補正待ち（次フレーム先頭で適用）。 */
    private ZoomAnchor pendingZoomAnchor;
    /** アンカー補正待ちを登録した時点のスクロール通し番号（取消判定用）。 */
    private long pendingZoomScrollStamp;
    /** ホイールズームの平滑化アニメーション中か。 */
    private boolean smoothZoomAnimating;
    /** 平滑化アニメーション中はラスタ再生成を抑止する（最後にまとめて要求）。 */
    private boolean zoomRasterSuppressed;
    /** アニメーションのフレーム時刻（ナノ秒）。 */
    private long smoothZoomFrameNanos;
    /** AnimationTimer が起動中か（start の多重呼び出し防止）。 */
    private boolean smoothZoomTimerRunning;
    private final AnimationTimer smoothZoomTimer = new AnimationTimer() {
        @Override
        public void handle(long now) {
            handleSmoothZoomFrame(now);
        }
    };
    /** プログラムによるページスクロール直後の追跡抑止（改修）。 */
    private boolean pageScrollSettling;
    private long pageScrollSeq;
    /** モデル由来のスクロール設定（読込・Swap・ミラー同期等）の通し番号（補正の取消判定用）。 */
    private long stateScrollStamp;
    /** vvalue→state 書き戻し由来の scrollPosition 変化であることを示すフラグ。 */
    private boolean scrollPositionFromVvalue;
    /** PDFのない余白ドラッグによるスクロール（パン）中か（改修）。 */
    private boolean panning;
    private double panStartSceneX;
    private double panStartSceneY;
    private double panStartHvalue;
    private double panStartVvalue;
    /** パン開始前のカーソル（解放時に戻す）。 */
    private Cursor panPreviousCursor;
    /** PDFのない余白を押下したか（クリックで選択解除するため・改修）。 */
    private boolean emptyAreaPressed;
    /** 余白押下後にクリック判定の許容を超えて動いたか（ドラッグでは解除しない）。 */
    private boolean emptyAreaDragged;
    private double emptyAreaPressSceneX;
    private double emptyAreaPressSceneY;
    /** 余白のクリックとみなす移動許容（画面ピクセル・改修）。 */
    private static final double EMPTY_AREA_CLICK_TOLERANCE = 4;

    public PdfViewerView(MainViewModel mainVm, ViewerState state, boolean primary) {
        this.mainVm = mainVm;
        this.vm = mainVm.getViewer();
        this.state = state;
        this.primary = primary;

        engine = new PageLayoutEngine(this::renderSlot);
        // リスナーは変更時のみ発火するため、初期表示方式（デフォルト: 連続）を反映しておく
        engine.setMode(vm.getPageLayout());
        // 改修: 見開き表示の開始ページ位置設定を反映し、変更に追従する
        engine.setFirstPageOnLeft(mainVm.getToolPanel().isFirstPageOnLeft());
        mainVm.getToolPanel().firstPageOnLeftProperty().addListener(
                (o, ov, nv) -> engine.setFirstPageOnLeft(nv));
        content = new StackPane(engine);
        content.getStyleClass().add("pdf-content-holder");

        emptyLabel = new Label("PDFをドラッグ＆ドロップ または ファイル→開く");
        emptyLabel.getStyleClass().add("empty-label");
        content.getChildren().add(emptyLabel);

        // 文書未読込時の背景（改修）。ルート直下でスクロールペインの背面に敷き、
        // 未読込の間だけスクロールペインを透明にする（app.css 参照）。
        // 画像は暗い背景の上に 50% の不透明度・70% の大きさ（アスペクト比維持）で置く。
        emptyBackground = new Region();
        emptyBackground.getStyleClass().add("pdf-empty-background");
        emptyBackground.setMouseTransparent(true);
        emptyImage = new ImageView(new Image(
                PdfViewerView.class.getResourceAsStream("/image/petalinux_1C.png")));
        emptyImage.setPreserveRatio(true);
        emptyImage.setSmooth(true);
        emptyImage.setOpacity(EMPTY_IMAGE_OPACITY);
        emptyImage.setMouseTransparent(true);

        scrollPane = new ScrollPane(content);
        scrollPane.getStyleClass().add("pdf-scroll");
        scrollPane.setFitToWidth(false);
        scrollPane.setFitToHeight(false);
        scrollPane.setPannable(false);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);

        // このビューア専用のページ選択・ズームパネル（分割時は各ビューに1つ表示する）
        prevButton = new Button("‹");
        prevButton.getStyleClass().add("page-nav");
        prevButton.setOnAction(e -> vm.previousPage(state));
        nextButton = new Button("›");
        nextButton.getStyleClass().add("page-nav");
        nextButton.setOnAction(e -> vm.nextPage(state));
        zoomCombo = buildZoomCombo();
        pageField = new TextField(String.valueOf(state.getPage()));
        pageCountLabel = new Label("/ " + vm.getPageCount());
        // 参照オーバレイの表示/非表示を切り替えるラベル（改修）
        referenceOverlayToggle = new Label("参照オーバレイ");
        referenceOverlayToggle.getStyleClass().add("floating-overlay-toggle");
        referenceOverlayToggle.setFocusTraversable(true);
        referenceOverlayToggle.setTooltip(
                new Tooltip("参照オーバレイの表示/非表示を切り替える"));
        referenceOverlayToggle.setOnMouseClicked(e -> {
            vm.setReferenceOverlayVisible(!vm.isReferenceOverlayVisible());
            // パネル内コントロール操作としてフォーカスし、自動非表示を止める
            referenceOverlayToggle.requestFocus();
            e.consume();
        });
        vm.referenceOverlayVisibleProperty().addListener(
                (o, ov, nv) -> updateReferenceOverlayToggle());
        updateReferenceOverlayToggle();
        stylePageControls();
        floatingPanel = new FloatingPanelView(prevButton, pageField, pageCountLabel,
                nextButton, buildFloatingSeparator(), zoomCombo,
                buildFloatingSeparator(), referenceOverlayToggle);
        // 改修: 設定ダイアログの「ページフローティングパネルを常時表示」に連動する
        floatingPanel.alwaysShowProperty().bind(
                mainVm.getToolPanel().alwaysShowPagePanelProperty());
        Region panelRegion = (Region) floatingPanel.getNode();
        panelRegion.setPrefHeight(PANEL_HEIGHT);
        panelRegion.setMinHeight(PANEL_HEIGHT);
        panelRegion.setMaxHeight(PANEL_HEIGHT);

        root = new StackPane(emptyBackground, emptyImage, scrollPane,
                floatingPanel.getNode());
        // 背景画像はビューアの 70% の枠に収まるよう（アスペクト比維持）縮尺する
        emptyImage.fitWidthProperty().bind(
                root.widthProperty().multiply(EMPTY_IMAGE_RATIO));
        emptyImage.fitHeightProperty().bind(
                root.heightProperty().multiply(EMPTY_IMAGE_RATIO));
        StackPane.setAlignment(floatingPanel.getNode(), Pos.BOTTOM_CENTER);
        panelRegion.setMaxWidth(Region.USE_PREF_SIZE);
        panelRegion.prefWidthProperty().bind(
                root.widthProperty().multiply(PANEL_WIDTH_RATIO));

        commentPopup = new CommentPopupView(mainVm.getAnnotations());
        textSelection = new TextSelectionViewModel(mainVm.getTextExtractor());

        installFloatingPanel();
        installListeners();
        installInputHandlers();
        // 起動直後（未読込）から背景画像を表示する（改修）
        updateEmptyState(vm.getDocument() == null);
    }

    public Node getNode() {
        return root;
    }

    public ScrollPane getScrollPane() {
        return scrollPane;
    }

    // ------------------------------------------- page/zoom floating panel

    /** フローティングパネルの表示トリガーと、ページ・ズーム表示の同期を設定する。 */
    private void installFloatingPanel() {
        // パネル外クリックで非表示にする検出はシーン確定後に付け外す
        root.sceneProperty().addListener((o, ov, scene) -> {
            floatingPanel.attach(scene);
            // シーン確定後はスキン（横スクロールバー）の高さで位置を調整できる
            updateFloatingPanelPosition();
        });
        // スキン生成後にも位置を合わせる（横スクロールバーの高さはスキン依存・改修）
        scrollPane.skinProperty().addListener(
                (o, ov, skin) -> updateFloatingPanelPosition());
        updateFloatingPanelPosition();
        // スクロール（縦・横）でこのビューアのパネルを表示
        scrollPane.vvalueProperty().addListener((o, ov, nv) -> floatingPanel.showTransient());
        scrollPane.hvalueProperty().addListener((o, ov, nv) -> floatingPanel.showTransient());
        // 単ページ表示などでスクロール位置が変わらない場合でも、マウスホイール操作で
        // フローティングパネルを表示する（改修）
        scrollPane.addEventFilter(ScrollEvent.SCROLL,
                e -> floatingPanel.showTransient());
        // ページ数・現在ページの表示
        vm.pageCountProperty().addListener((o, ov, nv) ->
                pageCountLabel.setText("/ " + nv.intValue()));
        state.pageProperty().addListener((o, ov, nv) -> {
            if (!pageField.isFocused()) {
                pageField.setText(String.valueOf(nv.intValue()));
            }
        });
        // ズーム変更で表示し、このビューアの拡大率をコンボへ反映する
        state.zoomProperty().addListener((o, ov, nv) -> {
            syncZoomEditor(nv.doubleValue());
            floatingPanel.showTransient();
        });
        syncZoomEditor(state.getZoom());
    }

    /**
     * フローティングパネルを横スクロールバーに重ならない高さへ移動する（改修）。
     *
     * <p>パネルはビューア下端中央に重ねているため、そのままだと横スクロールバーを
     * 覆ってしまう。横スクロールバーが表示されているときはその高さ＋余白だけ、
     * 表示されていないときは余白だけ上へ移動する。スクロールバーの表示・高さが
     * 変わったときも追従する。</p>
     */
    private void updateFloatingPanelPosition() {
        Node panel = floatingPanel.getNode();
        ScrollBar horizontalBar = findHorizontalScrollBar(scrollPane);
        double barHeight = horizontalBar != null && horizontalBar.isVisible()
                ? horizontalBar.getHeight() : 0;
        panel.setTranslateY(floatingPanelOffset(barHeight));
        if (horizontalBar != null && horizontalBar != observedHorizontalBar) {
            observedHorizontalBar = horizontalBar;
            // 横スクロールバーの出現・消失・高さ変更に追従する
            horizontalBar.visibleProperty().addListener(
                    (o, ov, nv) -> updateFloatingPanelPosition());
            horizontalBar.heightProperty().addListener(
                    (o, ov, nv) -> updateFloatingPanelPosition());
        }
    }

    /**
     * 横スクロールバーの高さからフローティングパネルの移動量（上方向は負）を求める（改修）。
     *
     * @param horizontalBarHeight 表示中の横スクロールバーの高さ（非表示・未生成なら 0）
     */
    static double floatingPanelOffset(double horizontalBarHeight) {
        return -(Math.max(0, horizontalBarHeight) + PANEL_BOTTOM_GAP);
    }

    /** ScrollPane のスキン内から横スクロールバーを探す（改修）。 */
    private static ScrollBar findHorizontalScrollBar(Parent parent) {
        for (Node child : parent.getChildrenUnmodifiable()) {
            if (child instanceof ScrollBar bar
                    && bar.getOrientation() == Orientation.HORIZONTAL) {
                return bar;
            }
            if (child instanceof Parent nested) {
                ScrollBar found = findHorizontalScrollBar(nested);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** ズームのコンボボックスを生成する（このビューアの状態にのみ作用）。 */
    private ComboBox<Double> buildZoomCombo() {
        ComboBox<Double> combo = new ComboBox<>();
        combo.getStyleClass().add("zoom-combo");
        combo.setEditable(true);
        combo.setPrefWidth(84);
        for (double preset : ZOOM_PRESETS) {
            combo.getItems().add(preset);
        }
        StringConverter<Double> converter = new StringConverter<>() {
            @Override
            public String toString(Double value) {
                return value == null ? ""
                        : MessageFormat.format("{0,number,percent}", value);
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
        combo.setOnAction(e -> {
            Double value = combo.getValue();
            if (value != null) {
                vm.setZoom(value, state);
            } else {
                syncZoomEditor(state.getZoom());
            }
        });
        return combo;
    }

    /** ページ移動・ページ数表示コントロールのスタイルと入力規則。 */
    private void stylePageControls() {
        pageField.getStyleClass().add("page-field");
        pageField.setPrefWidth(48);
        TextFormatter<String> formatter = new TextFormatter<>(
                (UnaryOperator<TextFormatter.Change>) change ->
                        change.getControlNewText().matches("\\d*") ? change : null);
        pageField.setTextFormatter(formatter);
        pageField.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER) {
                try {
                    vm.goToPage(Integer.parseInt(pageField.getText()), state);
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
     * 「参照オーバレイ」ラベルの文字色を表示状態に合わせる（改修）。
     * ON のときは黒、OFF のときはグレーにする。
     */
    private void updateReferenceOverlayToggle() {
        referenceOverlayToggle.getStyleClass().remove("floating-overlay-toggle-off");
        if (!vm.isReferenceOverlayVisible()) {
            referenceOverlayToggle.getStyleClass().add("floating-overlay-toggle-off");
        }
    }

    /** ズームのコンボ表示を現在値へ同期する。 */
    private void syncZoomEditor(double zoom) {
        zoomCombo.setValue(zoom);
        zoomCombo.getEditor().setText(MessageFormat.format("{0,number,percent}", zoom));
    }

    // --------------------------------------------- annotation overlay wiring

    MainViewModel getMainVm() {
        return mainVm;
    }

    ViewerState getState() {
        return state;
    }

    /** シーン座標にある実体化済みページのスロット（ページ外は null・改修）。 */
    PageLayoutEngine.Slot pageSlotAt(double sceneX, double sceneY) {
        return engine.findSlotAt(sceneX, sceneY);
    }

    /** スロット内のシーン座標をページの表示空間（PDFポイント）へ変換する（改修）。 */
    Point2D toPageDisplay(PageLayoutEngine.Slot slot, double sceneX, double sceneY) {
        if (slot == null || slot.node == null) {
            return null;
        }
        Point2D local = slot.node.sceneToLocal(sceneX, sceneY);
        double zoom = state.getZoom();
        if (local == null || zoom <= 0) {
            return null;
        }
        return new Point2D(local.getX() / zoom, local.getY() / zoom);
    }

    /** ドラッグ中のページを最前面に描画する（改修）。 */
    void bringPageToFront(int pageIndex) {
        engine.bringToFront(pageIndex);
    }

    /** ページの描画順を元に戻す（改修）。 */
    void resetPageOrder() {
        engine.resetOrder();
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
            updateEmptyState(nv == null);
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
            // ズーム中はコンテンツ再レイアウトに伴う一時的なスクロール値変化で
            // 現在ページが実態と異なる値へ変わるため、補正確定まで追跡を抑止する
            zoomSequence++;
            pageTrackSuppressed = true;
            // アンカーはズーム前のレイアウト（スロット配置・コンテンツ寸法）から
            // 取得する必要があるため、engine.setZoom より前にキャプチャする
            ZoomAnchor centerAnchor = anchoredZoomChange ? null
                    : captureViewportCenterAnchor();
            engine.setZoom(nv.doubleValue());
            if (anchoredZoomChange) {
                // Ctrl+ホイール・ピンチ由来 → 呼び出し元がマウス位置等で補正する
                anchoredZoomChange = false;
            } else {
                // ツールバー等のズーム変更 → 現在の画面中心が留まるよう補正する
                applyZoomAnchorLater(centerAnchor);
            }
            Platform.runLater(this::updateVisible);
        });
        state.scrollPositionProperty().addListener((o, ov, nv) -> {
            if (!scrollChangeFromState && !scrollPositionFromVvalue) {
                stateScrollStamp++;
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
                scrollPositionFromVvalue = true;
                try {
                    state.setScrollPosition(nv.doubleValue());
                } finally {
                    scrollPositionFromVvalue = false;
                }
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
        // 検索対象リストのクリック（改修）: ズームに関係なく対象までスクロールする
        mainVm.getSearch().focusedHitProperty().addListener((o, ov, nv) ->
                Platform.runLater(() -> Platform.runLater(
                        () -> ensureSearchHitVisible(nv, true))));
        // 赤入れ一覧・作業一覧のジャンプ（改修）: ページ移動後、対象注釈が
        // 画面外なら必要最小限スクロールして見える状態にする
        // ページ移動はプライマリビュー（A）が対象のため、スクロールもAのみ行う
        // （ミラー表示ON時はスクロール同期でBも追従する）。
        vm.revealRequestProperty().addListener((o, ov, nv) -> {
            if (primary && nv != null) {
                Platform.runLater(() -> Platform.runLater(
                        () -> ensureAnnotationVisible(nv)));
            }
        });
        // AI校正結果・参照オーバレイの表示は AnnotationOverlayController が
        // 各ページのレイヤーへ反映する（改修）
    }

    /**
     * 文書未読込状態の見た目を切り替える（改修）。
     *
     * <p>未読込の間は背景画像レイヤーを表示し、スクロールペインを透明にして
     * その画像を見せる（{@code :nodocument}）。読込後は通常のグレー背景へ戻す。</p>
     */
    private void updateEmptyState(boolean empty) {
        emptyLabel.setVisible(empty);
        emptyLabel.setManaged(empty);
        emptyBackground.setVisible(empty);
        emptyBackground.setManaged(empty);
        emptyImage.setVisible(empty);
        emptyImage.setManaged(empty);
        scrollPane.pseudoClassStateChanged(NO_DOCUMENT, empty);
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
        // プログラムによるページスクロール中は、スクロール位置の反映前に
        // 追跡が走ってページ番号が元へ戻るのを防ぐ（拡大率が異なる場合に発生）
        suppressPageTrackingBriefly();
        scrollToPageTop(index);
        updateVisibleAndTrack();
    }

    /** ページ移動によるスクロールが落ち着くまで、スクロール追跡を抑止する。 */
    private void suppressPageTrackingBriefly() {
        pageScrollSettling = true;
        long seq = ++pageScrollSeq;
        Platform.runLater(() -> Platform.runLater(() -> {
            if (pageScrollSeq == seq) {
                pageScrollSettling = false;
            }
        }));
    }

    /** 指定ページのスロット上端がビューポート上端に来るようスクロールする。 */
    private void scrollToPageTop(int index) {
        PdfDocument doc = vm.getDocument();
        if (doc == null || index < 0 || index >= doc.getPageCount()) {
            return;
        }
        Bounds engineBounds = engine.getBoundsInParent();
        double slotY = engineBounds.getMinY() + engine.slotTopY(index);
        // 改修: ScrollPane の外寸ではなく実際のビューポート寸法でスクロール量を求める
        // （スクロールバー・ヘッダ分だけ外寸が大きいため、最終ページでずれる）
        Bounds viewport = scrollPane.getViewportBounds();
        double viewportH = viewport == null || viewport.getHeight() <= 0
                ? scrollPane.getHeight() : viewport.getHeight();
        double maxScroll = Math.max(0, content.getHeight() - viewportH);
        scrollChangeFromState = true;
        try {
            scrollPane.setVvalue(maxScroll <= 0 ? 0 : Math.min(1, slotY / maxScroll));
        } finally {
            scrollChangeFromState = false;
        }
    }

    // ----------------------------------------------------------- visibility

    /**
     * 可視矩形を更新し、必要なら現在ページ・スキャン状態を追跡する。
     *
     * <p>ズーム補正中（{@code pageTrackSuppressed}）は、コンテンツ再レイアウトに伴う
     * 一時的なスクロール値変化で現在ページが実態と異なる値（例: 1ページ目）へ
     * 変わってしまうため、現在ページの更新を行わない。</p>
     */
    private void updateVisibleAndTrack() {
        updateVisible();
        // 状態→スクロールの反映中（プログラム移動）は、途中の vvalue 変化で
        // ページを追跡し直さない（呼び出し元が反映後に改めて追跡する）
        if (pageTrackSuppressed || pageScrollSettling || scrollChangeFromState) {
            return;
        }
        int top = engine.getTopVisiblePage();
        if (top >= 0) {
            int topPage = top + 1;
            // 改修: 最下部までスクロールしている場合は最終ページを現在ページとする。
            // 最終ページがビューポートより短いと、最上部の可視ページが前ページのままに
            // なり、ページ番号表示だけが最終ページ-1で止まるため。
            if (topPage < vm.getPageCount()
                    && vm.getPageLayout() != PdfViewerViewModel.PageLayout.SINGLE
                    && isAtScrollBottom()) {
                topPage = vm.getPageCount();
            }
            // 改修: 見開き表示では、現在ページが見開き内に残っている間は
            // スクロール追跡でページ番号を戻さない（2→3 の「次ページ」が
            // 同じ見開き内で 2 に戻ってしまうのを防ぐ）。
            boolean keepFacingPage =
                    vm.getPageLayout() == PdfViewerViewModel.PageLayout.FACING
                    && !isAtScrollBottom()
                    && engine.isPageVisible(state.getPage() - 1);
            if (!keepFacingPage && topPage != state.getPage()) {
                pageChangeFromScroll = true;
                try {
                    state.setPage(topPage);
                } finally {
                    pageChangeFromScroll = false;
                }
            }
            if (primary) {
                mainVm.notifyActivePageChanged(
                        keepFacingPage ? state.getPage() - 1 : top);
            }
        }
    }

    /** スクロールが最下部に達しているか。 */
    private boolean isAtScrollBottom() {
        return scrollPane.getVvalue() >= scrollPane.getVmax() - 1e-6;
    }

    private void updateVisible() {
        PdfDocument doc = vm.getDocument();
        if (doc == null) {
            engine.updateVisibleRect(new Rectangle2D(0, 0, 0, 0));
            return;
        }
        Bounds engineBounds = engine.getBoundsInParent();
        // 改修: 実際のビューポート寸法を使う（外寸との差で最終ページの追跡がずれるため）
        Bounds viewport = scrollPane.getViewportBounds();
        double viewportW = viewport == null || viewport.getWidth() <= 0
                ? scrollPane.getWidth() : viewport.getWidth();
        double viewportH = viewport == null || viewport.getHeight() <= 0
                ? scrollPane.getHeight() : viewport.getHeight();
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
        // annotation オーバレイの管理コントローラを実体化する
        if (node.getOverlayController() == null) {
            node.setOverlayController(new AnnotationOverlayController(this, node));
        }
        // ホイールズーム中は中間倍率のラスタを作らず、最後にまとめて要求する
        // （既存画像は ImageView が現在の表示寸法へ拡大縮小する）
        if (zoomRasterSuppressed) {
            return;
        }
        int pageIndex = slot.pageIndex;
        float scale = PageRenderCache.renderScaleFor(state.getZoom());
        mainVm.getRenderCache().requestRender(doc, pageIndex, scale, img -> {
            // 要求後にズームが変わっていたら、古い倍率の画像を適用しない
            if (slot.node == node
                    && PageRenderCache.renderScaleFor(state.getZoom()) == scale) {
                node.setImage(img);
            }
        });
    }

    /** 指摘1件を表示するノードを作る（校正記号の種類で描き分ける・改修）。 */
    static Node buildAiReviewNode(AiReviewItem item) {
        return switch (item.mark()) {
            case DELETE -> buildDeleteMark(item);
            case INSERT -> buildInsertMark(item);
            case REPLACE -> buildReplaceMark(item);
            case NONE, NOTE -> buildNoteMark(item);
        };
    }

    /** 従来の指摘（矩形＋メッセージ）を描く。 */
    private static Node buildNoteMark(AiReviewItem item) {
        Rectangle2D bounds = item.displayBounds();
        Rectangle rect = new Rectangle(bounds.getMinX(), bounds.getMinY(),
                Math.max(2, bounds.getWidth()), Math.max(2, bounds.getHeight()));
        rect.getStyleClass().add("ai-review-rect");
        Label label = new Label(item.message());
        label.getStyleClass().add("ai-review-label");
        label.setWrapText(true);
        label.setMaxWidth(260);
        double labelY = bounds.getMinY() - 22;
        if (labelY < 0) {
            // ページ上端に近い指摘は矩形の内側に置く
            labelY = bounds.getMinY() + 2;
        }
        label.setLayoutX(bounds.getMinX() + 2);
        label.setLayoutY(labelY);
        return new Group(rect, label);
    }

    /** 削除（トル）: 対象を囲むループと斜線で表す（改修）。 */
    private static Node buildDeleteMark(AiReviewItem item) {
        Rectangle2D bounds = item.displayBounds();
        double centerX = bounds.getMinX() + bounds.getWidth() / 2;
        double centerY = bounds.getMinY() + bounds.getHeight() / 2;
        Ellipse loop = new Ellipse(centerX, centerY,
                Math.max(6, bounds.getWidth() / 2 + 4),
                Math.max(5, bounds.getHeight() / 2 + 3));
        loop.setRotate(-18);
        loop.getStyleClass().add("ai-mark-line");
        Line slash = new Line(bounds.getMinX() - 2, bounds.getMaxY() + 3,
                bounds.getMaxX() + 2, bounds.getMinY() - 3);
        slash.getStyleClass().add("ai-mark-line");
        Group group = new Group(loop, slash);
        if (!item.message().isEmpty()) {
            group.getChildren().add(markLabel(item.message(), bounds));
        }
        return group;
    }

    /** 挿入（イレ）: 対象位置に∧記号と挿入する文字を描く（改修）。 */
    private static Node buildInsertMark(AiReviewItem item) {
        Rectangle2D bounds = item.displayBounds();
        double centerX = bounds.getMinX() + bounds.getWidth() / 2;
        double baseY = bounds.getMaxY() + 8;
        Polyline caret = new Polyline(
                centerX - 6, baseY + 6, centerX, baseY, centerX + 6, baseY + 6);
        caret.getStyleClass().add("ai-mark-line");
        Group group = new Group(caret);
        if (!item.message().isEmpty()) {
            group.getChildren().add(markLabel(item.message(), bounds));
        }
        return group;
    }

    /** 訂正: 対象を囲み、正しい文字を添える（改修）。 */
    private static Node buildReplaceMark(AiReviewItem item) {
        Rectangle2D bounds = item.displayBounds();
        Rectangle frame = new Rectangle(bounds.getMinX() - 2, bounds.getMinY() - 2,
                Math.max(4, bounds.getWidth() + 4),
                Math.max(4, bounds.getHeight() + 4));
        frame.setArcWidth(10);
        frame.setArcHeight(10);
        frame.getStyleClass().add("ai-mark-line");
        Group group = new Group(frame);
        if (!item.message().isEmpty()) {
            group.getChildren().add(markLabel(item.message(), bounds));
        }
        return group;
    }

    /** 校正記号の文字（挿入・訂正する文字、注記）を指摘位置の上に置く。 */
    private static Label markLabel(String text, Rectangle2D bounds) {
        Label label = new Label(text);
        label.getStyleClass().add("ai-mark-text");
        label.setWrapText(true);
        label.setMaxWidth(260);
        double labelY = bounds.getMinY() - 22;
        if (labelY < 0) {
            labelY = bounds.getMinY() + 2;
        }
        label.setLayoutX(bounds.getMinX());
        label.setLayoutY(labelY);
        return label;
    }

    // --------------------------------------------------------------- input

    private void installInputHandlers() {
        installBackgroundPan();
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
        // Ctrl+ホイール: 上回転で拡大・下回転で縮小。マウス位置をズームの中心とする。
        // イベントごとに即時反映すると、高解像度ホイール・トラックパッドで
        // レイアウトとラスタ再生成が連続してカクつくため、目標倍率へ
        // フレーム単位で平滑化する（アニメーション中はラスタ再生成を抑止）。
        scrollPane.addEventFilter(ScrollEvent.SCROLL, e -> {
            if (!e.isControlDown()) {
                return;
            }
            e.consume();
            double delta = e.getDeltaY();
            if (delta == 0) {
                return;
            }
            // 1ノッチ=deltaY 40 を基準に、トラックパッドの微小デルタも比例配分する
            double notches = Math.max(-ZOOM_WHEEL_MAX_NOTCHES,
                    Math.min(ZOOM_WHEEL_MAX_NOTCHES, delta / ZOOM_WHEEL_DELTA_UNIT));
            double base = smoothZoomAnimating ? smoothZoomTarget : state.getZoom();
            double next = base * Math.pow(ZOOM_WHEEL_FACTOR, notches);
            smoothZoomTarget = clampZoom(next);
            // 連続ホイール中は最初のマウス位置を基準に固定する（改修）。
            // アニメーション途中の画面は1フレーム分ズームが先行しており、
            // そこでアンカーを取り直すと補正のたびに基準がずれて画面が揺れる。
            if (!smoothZoomAnimating && !smoothZoomTimerRunning) {
                smoothZoomAnchor = captureZoomAnchor(e.getSceneX(), e.getSceneY());
            }
            // 上限・下限に達して変化しない場合はアニメーションを起こさない
            if (!smoothZoomAnimating && smoothZoomTarget == state.getZoom()) {
                return;
            }
            startSmoothZoom();
        });
        // ピンチズーム: ジェスチャ開始位置をズームの中心とする
        scrollPane.addEventFilter(ZoomEvent.ZOOM_STARTED, e ->
                gestureAnchor = captureZoomAnchor(e.getSceneX(), e.getSceneY()));
        scrollPane.addEventFilter(ZoomEvent.ZOOM, e -> {
            e.consume();
            anchoredZoomChange = true;
            try {
                vm.setZoom(state.getZoom() * e.getZoomFactor(), state);
            } finally {
                anchoredZoomChange = false;
            }
            applyZoomAnchorLater(gestureAnchor);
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
     * PDFページのない余白をドラッグしてスクロールする（改修）。
     *
     * <p>ページ上やスクロールバー上では通常の操作（注釈作成・選択・スクロールバー操作）
     * を優先し、余白（ページ間ギャップ・ページ外のグレー領域）を掴んだときだけ
     * ドラッグ量に応じて表示位置を移動する。掴んだ内容をドラッグする感覚に合わせ、
     * マウス移動と逆方向へスクロールする。</p>
     */
    private void installBackgroundPan() {
        scrollPane.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            // 解放イベントを取りこぼしても、次の押下でパン状態を必ず解除する
            finishPan();
            // PDFのない余白のクリック（ドラッグなし）でアノテーション選択を解除する
            // （改修）。パンできるかどうかに関係なく判定する。
            emptyAreaPressed = e.getButton() == MouseButton.PRIMARY && isEmptyArea(e);
            emptyAreaDragged = false;
            emptyAreaPressSceneX = e.getSceneX();
            emptyAreaPressSceneY = e.getSceneY();
            if (e.getButton() != MouseButton.PRIMARY || !canStartPan(e)) {
                return;
            }
            panning = true;
            panStartSceneX = e.getSceneX();
            panStartSceneY = e.getSceneY();
            panStartHvalue = scrollPane.getHvalue();
            panStartVvalue = scrollPane.getVvalue();
            panPreviousCursor = scrollPane.getCursor();
            scrollPane.setCursor(Cursor.CLOSED_HAND);
            scrollPane.requestFocus();
            // PDFのない余白をドラッグした場合もフローティングパネルを表示する（改修）
            floatingPanel.showTransient();
            e.consume();
        });
        scrollPane.addEventFilter(MouseEvent.MOUSE_DRAGGED, e -> {
            if (emptyAreaPressed
                    && Math.hypot(e.getSceneX() - emptyAreaPressSceneX,
                            e.getSceneY() - emptyAreaPressSceneY)
                            > EMPTY_AREA_CLICK_TOLERANCE) {
                emptyAreaDragged = true;
            }
            if (!panning) {
                return;
            }
            panBy(e.getSceneX() - panStartSceneX, e.getSceneY() - panStartSceneY);
            // ドラッグ中もパネルの自動非表示タイマーをリセットする（改修）
            floatingPanel.showTransient();
            e.consume();
        });
        scrollPane.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
            if (emptyAreaPressed) {
                boolean click = !emptyAreaDragged;
                emptyAreaPressed = false;
                emptyAreaDragged = false;
                if (click) {
                    // 余白のクリック（ドラッグなし）→ 選択解除（改修）
                    mainVm.getAnnotations().select(null, null);
                    mainVm.clearOverlaySelections();
                }
            }
            if (!panning) {
                return;
            }
            finishPan();
            e.consume();
        });
    }

    /** パン状態を解除し、カーソルを戻す。 */
    private void finishPan() {
        if (!panning) {
            return;
        }
        panning = false;
        scrollPane.setCursor(panPreviousCursor);
        panPreviousCursor = null;
    }

    /**
     * PDFのない余白（ページ間ギャップ・ページ外の余白）を押したか（改修）。
     * ページ上・スクロールバー上は余白とみなさない。
     */
    private boolean isEmptyArea(MouseEvent e) {
        if (!(e.getTarget() instanceof Node target)) {
            return false;
        }
        for (Node node = target; node != null && node != scrollPane;
                node = node.getParent()) {
            if (node instanceof PageNode || node instanceof ScrollBar) {
                return false;
            }
        }
        return true;
    }

    /** 余白ドラッグによるパンを開始できるか。ページ上・スクロールバー上では開始しない。 */
    private boolean canStartPan(MouseEvent e) {
        if (vm.getDocument() == null || !isEmptyArea(e)) {
            return false;
        }
        Bounds viewport = scrollPane.getViewportBounds();
        double viewW = viewport == null ? scrollPane.getWidth() : viewport.getWidth();
        double viewH = viewport == null ? scrollPane.getHeight() : viewport.getHeight();
        return content.getWidth() > viewW + 0.5 || content.getHeight() > viewH + 0.5;
    }

    /** パン開始位置からの移動量に応じてスクロールする。 */
    private void panBy(double dx, double dy) {
        Bounds viewport = scrollPane.getViewportBounds();
        double viewW = viewport == null ? scrollPane.getWidth() : viewport.getWidth();
        double viewH = viewport == null ? scrollPane.getHeight() : viewport.getHeight();
        double maxX = Math.max(0, content.getWidth() - viewW);
        double maxY = Math.max(0, content.getHeight() - viewH);
        if (maxX > 0) {
            scrollPane.setHvalue(clamp01(panStartHvalue - dx / maxX));
        }
        if (maxY > 0) {
            scrollPane.setVvalue(clamp01(panStartVvalue - dy / maxY));
        }
    }

    /**
     * ズーム補正のアンカー（文書上の点と、その点が画面上に留まるべきビューポート内位置）。
     *
     * <p>文書上の位置は「スロット＋ページ表示空間（ズームなし）の座標」で保持する。
     * ページ間ギャップや余白はズームで拡縮されないため、コンテンツ座標を単純に
     * ズーム倍率で比例させる方式では位置がずれる。ページ単位で保持することで
     * 任意のズーム倍率に対して正確な位置へ写せる。</p>
     */
    private static final class ZoomAnchor {
        final PageLayoutEngine.Slot slot;
        final double pageX;
        final double pageY;
        final double viewportAnchorX;
        final double viewportAnchorY;
        final PdfDocument docAtCapture;

        ZoomAnchor(PageLayoutEngine.Slot slot, double pageX, double pageY,
                double viewportAnchorX, double viewportAnchorY, PdfDocument docAtCapture) {
            this.slot = slot;
            this.pageX = pageX;
            this.pageY = pageY;
            this.viewportAnchorX = viewportAnchorX;
            this.viewportAnchorY = viewportAnchorY;
            this.docAtCapture = docAtCapture;
        }
    }

    /**
     * シーン上の点（マウス位置・ピンチ中心）をズーム補正のアンカーへ変換する。
     *
     * <p>座標はノードの実際の座標変換（＝ユーザーが見ている視覚状態）のみから
     * 算出する。変換はレイアウトパルスをまたいで常に自己整合しているため、
     * ホイール連続入力などイベントがパルス前に立て続けに投入されても正確な
     * アンカーが得られる（{@code slot.x/y} はズーム変更で即時更新されるため、
     * これらと変換を混ぜると不整合な座標となる）。</p>
     */
    private ZoomAnchor captureZoomAnchor(double sceneX, double sceneY) {
        PdfDocument doc = vm.getDocument();
        if (doc == null) {
            return null;
        }
        Point2D viewportPt = viewportAnchor(sceneX, sceneY);
        if (viewportPt == null) {
            return null;
        }
        return anchorFromScenePoint(sceneX, sceneY,
                viewportPt.getX(), viewportPt.getY(), doc);
    }

    /** 現在の画面中心のアンカーを取得する（ツールバー等のズーム変更用）。 */
    private ZoomAnchor captureViewportCenterAnchor() {
        PdfDocument doc = vm.getDocument();
        if (doc == null) {
            return null;
        }
        Bounds viewport = scrollPane.getViewportBounds();
        Point2D origin = viewportOriginInScene();
        if (viewport == null || origin == null) {
            return null;
        }
        double viewW = viewport.getWidth();
        double viewH = viewport.getHeight();
        double centerSceneX = origin.getX() + viewW / 2;
        double centerSceneY = origin.getY() + viewH / 2;
        return anchorFromScenePoint(centerSceneX, centerSceneY,
                viewW / 2, viewH / 2, doc);
    }

    /**
     * シーン上の点を、最寄りページを基準としたアンカーへ変換する。
     *
     * <p>点がページ外（余白・ギャップ）にある場合は最寄りページの端にクランプする。</p>
     */
    private ZoomAnchor anchorFromScenePoint(double sceneX, double sceneY,
            double viewportAnchorX, double viewportAnchorY, PdfDocument doc) {
        PageLayoutEngine.Slot slot = engine.nearestSceneSlot(sceneX, sceneY);
        if (slot == null) {
            return null;
        }
        Point2D slotLocal = slot.sceneToLocal(sceneX, sceneY);
        if (slotLocal == null) {
            return null;
        }
        PdfPage page = doc.getPage(slot.pageIndex);
        double displayW = page.getDisplayWidth();
        double displayH = page.getDisplayHeight();
        if (displayW <= 0 || displayH <= 0
                || slot.getWidth() <= 0 || slot.getHeight() <= 0) {
            return null;
        }
        // 視覚上のズーム = スロットの実寸法 ÷ ページ表示寸法
        // （スロットは拡大されず寸法で表現されるため、変換スケールは常に1になる。
        //   実寸法は最終レイアウト時のもので、sceneToLocal と自己整合する）
        double visualZoomX = slot.getWidth() / displayW;
        double visualZoomY = slot.getHeight() / displayH;
        double pageX = Math.max(0, Math.min(displayW, slotLocal.getX() / visualZoomX));
        double pageY = Math.max(0, Math.min(displayH, slotLocal.getY() / visualZoomY));
        return new ZoomAnchor(slot, pageX, pageY,
                viewportAnchorX, viewportAnchorY, doc);
    }

    /**
     * ズーム後、アンカー（マウス位置・ピンチ中心・画面中心）が同じ画面位置に
     * 留まるようスクロール位置を補正する。
     *
     * <p>補正は「ズーム後のレイアウト確定後」に適用する。レイアウトパルスは
     * 連続する runLater 処理中は留められ、中間のズーム状態を飛ばして統合される
     * ため、固定回数の runLater では適用タイミングがレイアウト前になることが
     * ある（その場合、古いコンテンツ寸法で算出したスクロール値がパルス後の
     * ScrollPaneSkin による再調整で上書きされ、誤った位置へずれる）。
     * そのため {@link #applyWhenZoomLayoutSettled} で確定を確認してから適用する。
     * 補正はアンカーと適用時点のズームから毎回計算するため、連続ジェスチャ中の
     * 複数投入でも冪等。</p>
     *
     * <p>補正適用までにモデル由来のスクロール設定（文書読込・Swap・ミラー同期等）が
     * あった場合はそちらを優先して補正を中止する。また、補正完了後、それ以降に
     * 新たなズーム変更がなければ現在ページ追跡の抑止を解除する。</p>
     */
    private void applyZoomAnchorLater(ZoomAnchor anchor) {
        long seq = zoomSequence;
        long scrollStamp = stateScrollStamp;
        applyWhenZoomLayoutSettled(0, () -> {
            try {
                // モデル由来のスクロール設定があった場合は補正しない
                if (stateScrollStamp != scrollStamp) {
                    return;
                }
                applyZoomAnchorNow(anchor);
            } finally {
                // この補正以降に新たなズーム変更がなければ現在ページ追跡を再開する
                Platform.runLater(() -> {
                    if (zoomSequence == seq) {
                        pageTrackSuppressed = false;
                    }
                });
            }
        });
    }

    /**
     * 現在のレイアウトを使って、ズーム前のマウス位置（アンカー）が同じ画面位置に
     * 留まるようスクロール値を設定する。
     */
    private void applyZoomAnchorNow(ZoomAnchor anchor) {
        // 文書差し替え、スロット再構築（ページ編集・表示方式変更）があった場合は補正しない
        if (anchor == null
                || vm.getDocument() != anchor.docAtCapture
                || engine.findSlot(anchor.slot.pageIndex) != anchor.slot) {
            return;
        }
        double zoom = state.getZoom();
        Bounds engineBounds = engine.getBoundsInParent();
        // アンカーの文書上の位置の、ズーム後のコンテンツ座標
        double targetX = engineBounds.getMinX() + anchor.slot.x + anchor.pageX * zoom;
        double targetY = engineBounds.getMinY() + anchor.slot.y + anchor.pageY * zoom;
        Bounds viewport = scrollPane.getViewportBounds();
        double viewW = viewport == null ? scrollPane.getWidth() : viewport.getWidth();
        double viewH = viewport == null ? scrollPane.getHeight() : viewport.getHeight();
        double maxW = Math.max(0, content.getWidth() - viewW);
        double maxH = Math.max(0, content.getHeight() - viewH);
        double scrollX = targetX - anchor.viewportAnchorX;
        double scrollY = targetY - anchor.viewportAnchorY;
        scrollChangeFromState = true;
        try {
            scrollPane.setHvalue(maxW <= 0 ? 0 : clamp01(scrollX / maxW));
            scrollPane.setVvalue(maxH <= 0 ? 0 : clamp01(scrollY / maxH));
        } finally {
            scrollChangeFromState = false;
        }
        updateVisible();
    }

    // ------------------------------------------------------- smooth wheel zoom

    /** Ctrl+ホイールの平滑化ズームを開始する（実行中なら目標の更新のみ）。 */
    private void startSmoothZoom() {
        smoothZoomAnimating = true;
        // 既にアニメーション中ならフレーム時刻は維持する（イベント毎に dt を
        // リセットすると、連続ホイール中にほぼ進まなくなる）
        if (!smoothZoomTimerRunning) {
            smoothZoomFrameNanos = 0;
            smoothZoomTimerRunning = true;
            smoothZoomTimer.start();
        }
    }

    /**
     * 平滑化ズームの1フレーム。
     *
     * <p>ズームを適用した直後に {@code ScrollPane.layout()} でレイアウトを確定させ、
     * 同じフレーム内でアンカー位置のスクロール補正を行う（改修）。補正を次フレームに
     * 回すと、1フレーム分のズーム差分だけアンカーがずれてページが前後に揺れる。
     * 特に高倍率ではその差分が画面ピクセルで大きくなる。前フレームの補正待ちは、
     * スクロールバー幅など実レイアウト由来の微調整として先頭で適用する。</p>
     */
    private void handleSmoothZoomFrame(long now) {
        ZoomAnchor pending = pendingZoomAnchor;
        pendingZoomAnchor = null;
        if (pending != null && stateScrollStamp == pendingZoomScrollStamp) {
            applyZoomAnchorNow(pending);
        }
        if (!smoothZoomAnimating) {
            stopSmoothZoomTimer();
            return;
        }
        if (smoothZoomFrameNanos == 0) {
            smoothZoomFrameNanos = now;
        }
        double dt = Math.min(0.05, Math.max(0.001,
                (now - smoothZoomFrameNanos) / 1_000_000_000.0));
        smoothZoomFrameNanos = now;

        double current = state.getZoom();
        double target = smoothZoomTarget;
        double diff = target - current;
        boolean done = Math.abs(diff) <= ZOOM_SMOOTH_EPSILON * Math.max(0.5, target);
        double next = done
                ? target
                : current + diff * (1 - Math.exp(-dt / ZOOM_SMOOTH_TAU));

        // アニメーション中はラスタ再生成を抑止し（既存画像を拡大縮小表示）、
        // 最終フレームだけ最終倍率での再生成を要求する
        zoomRasterSuppressed = !done;
        anchoredZoomChange = true;
        try {
            vm.setZoom(next, state);
        } finally {
            anchoredZoomChange = false;
            zoomRasterSuppressed = false;
        }
        // ズーム変更直後にレイアウトを確定させ、同期済みの寸法でスクロールを
        // 補正する（改修）。次フレームまで待つと、1フレーム分のズーム差分だけ
        // アンカーがずれてページが前後に揺れる。
        scrollPane.layout();
        applyZoomAnchorNow(smoothZoomAnchor);
        if (done) {
            smoothZoomAnimating = false;
        }
        // レイアウト確定後にもう一度補正して、スクロールバー幅などの
        // 実レイアウト由来のずれを解消する（通常は上の補正で一致している）
        pendingZoomAnchor = smoothZoomAnchor;
        pendingZoomScrollStamp = stateScrollStamp;
    }

    /** 平滑化ズームのタイマーを止め、現在ページ追跡を再開する。 */
    private void stopSmoothZoomTimer() {
        if (smoothZoomTimerRunning) {
            smoothZoomTimer.stop();
            smoothZoomTimerRunning = false;
        }
        smoothZoomFrameNanos = 0;
        pendingZoomAnchor = null;
        long seq = zoomSequence;
        Platform.runLater(() -> {
            if (zoomSequence == seq) {
                pageTrackSuppressed = false;
                // ズーム後のスクロール位置で現在ページ表示を追い直す
                updateVisibleAndTrack();
            }
        });
    }

    private static double clampZoom(double zoom) {
        return Math.max(PdfViewerViewModel.MIN_ZOOM,
                Math.min(PdfViewerViewModel.MAX_ZOOM, zoom));
    }

    /**
     * ズーム後のレイアウトが確定した時点で action を実行する。
     *
     * <p>レイアウト確定＝コンテンツ（content）の実寸法がエンジンの同期値
     * （現在のズームに対する寸法）と一致すること。未確定なら再キューして待つ。
     * パルスは中間ズーム状態を統合するため、待機は連続ジェスチャ中も自動的に
     * 最終状態へ収束する。</p>
     */
    private void applyWhenZoomLayoutSettled(int attempt, Runnable action) {
        Platform.runLater(() -> Platform.runLater(() -> {
            if (attempt < 200 && !isZoomLayoutSettled()) {
                applyWhenZoomLayoutSettled(attempt + 1, action);
                return;
            }
            action.run();
        }));
    }

    /** ズーム後のレイアウトが確定済みか（コンテンツ実寸法が現在のズームに一致）。 */
    private boolean isZoomLayoutSettled() {
        if (vm.getDocument() == null) {
            // 文書なしでは content が空ラベル寸法になるため一致判定は意味を成さない
            return true;
        }
        return Math.abs(content.getWidth() - engine.getContentWidth()) < 0.5
                && Math.abs(content.getHeight() - engine.getContentHeight()) < 0.5;
    }

    /** 検索フォーカスを画面端からどれだけ離すか（コンテンツpx）。 */
    private static final double SEARCH_FOCUS_MARGIN = 24;
    /** 一覧ジャンプで対象注釈を画面端からどれだけ離すか（コンテンツpx・改修）。 */
    private static final double ANNOTATION_REVEAL_MARGIN = 24;

    /**
     * 検索フォーカス（改修）: ズーム100%超のとき、検索対象がビューポートから
     * はみ出していれば最小限だけスクロールして画面に表示する。
     *
     * <p>次候補/前候補の移動はまずページ先頭へのスクロールとして反映されるため、
     * 2つ目の {@link Platform#runLater}（次パルス先頭）でレイアウト確定後の
     * 座標系を用いて判定する。画面内に既にある場合はスクロールしない。</p>
     */
    private void ensureSearchHitVisible(SearchHit hit) {
        ensureSearchHitVisible(hit, false);
    }

    /**
     * @param always true ならズーム100%以下でも対象が見えるようスクロールする
     *               （検索対象リストのクリック・改修）
     */
    private void ensureSearchHitVisible(SearchHit hit, boolean always) {
        PdfDocument doc = vm.getDocument();
        if (hit == null || doc == null || (!always && state.getZoom() <= 1.0)) {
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

    /**
     * 一覧からジャンプした注釈が見えるよう、必要最小限だけスクロールする（改修）。
     *
     * <p>ページが既に表示されていても、注釈がビューポートの外（上下左右）に
     * ある場合はスクロールする。既に画面内なら何もしない。</p>
     */
    private void ensureAnnotationVisible(PdfViewerViewModel.RevealRequest request) {
        PdfDocument doc = vm.getDocument();
        Rectangle2D bounds = request.displayBounds();
        int pageIndex = request.pageIndex();
        if (doc == null || bounds == null
                || pageIndex < 0 || pageIndex >= doc.getPageCount()) {
            return;
        }
        PageLayoutEngine.Slot slot = engine.findSlot(pageIndex);
        if (slot == null) {
            return;
        }
        // 注釈矩形（コンテンツ座標）= スロット位置 + 表示空間矩形 × ズーム
        Bounds engineBounds = engine.getBoundsInParent();
        double zoom = state.getZoom();
        double minX = engineBounds.getMinX() + slot.x + bounds.getMinX() * zoom;
        double minY = engineBounds.getMinY() + slot.y + bounds.getMinY() * zoom;
        double maxX = engineBounds.getMinX() + slot.x + bounds.getMaxX() * zoom;
        double maxY = engineBounds.getMinY() + slot.y + bounds.getMaxY() * zoom;

        Bounds viewport = scrollPane.getViewportBounds();
        double viewW = viewport == null ? scrollPane.getWidth() : viewport.getWidth();
        double viewH = viewport == null ? scrollPane.getHeight() : viewport.getHeight();
        double maxW = Math.max(0, content.getWidth() - viewW);
        double maxH = Math.max(0, content.getHeight() - viewH);
        double scrollX = scrollPane.getHvalue() * maxW;
        double scrollY = scrollPane.getVvalue() * maxH;
        double[] target = minimalScrollToReveal(minX, minY, maxX, maxY,
                scrollX, scrollY, viewW, viewH, ANNOTATION_REVEAL_MARGIN);
        if (target == null) {
            return; // 既に画面内 → スクロールしない
        }
        scrollChangeFromState = true;
        try {
            if (target[0] != scrollX) {
                scrollPane.setHvalue(maxW <= 0 ? 0 : clamp01(target[0] / maxW));
            }
            if (target[1] != scrollY) {
                scrollPane.setVvalue(maxH <= 0 ? 0 : clamp01(target[1] / maxH));
            }
        } finally {
            scrollChangeFromState = false;
        }
        // モデル側にも実際のスクロール位置を反映する（ビュー入れ替え・ミラー同期用）
        state.setScrollPosition(scrollPane.getVvalue());
        updateVisible();
    }

    /**
     * 対象矩形がビューポート内に収まる最小スクロール位置を返す（改修）。
     * 既に見えている場合は null。戻り値はコンテンツ座標の {x, y}。
     */
    static double[] minimalScrollToReveal(double minX, double minY, double maxX,
            double maxY, double scrollX, double scrollY, double viewW, double viewH,
            double margin) {
        boolean outLeft = minX - margin < scrollX;
        boolean outRight = maxX + margin > scrollX + viewW;
        boolean outTop = minY - margin < scrollY;
        boolean outBottom = maxY + margin > scrollY + viewH;
        if (!(outLeft || outRight || outTop || outBottom)) {
            return null;
        }
        double newX = scrollX;
        double newY = scrollY;
        if (outLeft) {
            newX = minX - margin;
        } else if (outRight) {
            newX = maxX + margin - viewW;
        }
        if (outTop) {
            newY = minY - margin;
        } else if (outBottom) {
            newY = maxY + margin - viewH;
        }
        return new double[]{newX, newY};
    }

    /**
     * ビューポート（可視領域）原点のシーン座標を返す。
     *
     * <p>{@link ScrollPane#getViewportBounds()} の minX/minY は「ビューポート内での
     * コンテンツの位置」（＝−スクロールオフセット）であり、ビューポート自体の
     * オフセットではない点に注意。ビューポート原点は「コンテンツ原点のシーン座標 −
     * viewportBounds の min」で求める。</p>
     */
    private Point2D viewportOriginInScene() {
        Bounds viewport = scrollPane.getViewportBounds();
        Point2D contentOrigin = content.localToScene(0, 0);
        if (viewport == null || contentOrigin == null) {
            return null;
        }
        return new Point2D(contentOrigin.getX() - viewport.getMinX(),
                contentOrigin.getY() - viewport.getMinY());
    }

    /** シーン座標の点をビューポート内の位置へ変換する（スクロール補正の基準点）。 */
    private Point2D viewportAnchor(double sceneX, double sceneY) {
        Point2D origin = viewportOriginInScene();
        if (origin == null) {
            return null;
        }
        return new Point2D(sceneX - origin.getX(), sceneY - origin.getY());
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
