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

import com.ppap2.adapter.AppPreferences;
import com.ppap2.view.AnnotationNode.ResizeHandle;

import java.io.File;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.ppap2.ai.AiReviewItem;
import com.ppap2.model.LineEnding;
import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentStatus;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.ImageAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;
import com.ppap2.model.PdfSelection;
import com.ppap2.model.SearchHit;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.model.UnsupportedAnnotation;
import com.ppap2.service.AnnotationHitTestService;
import com.ppap2.service.InkStrokeSmoother;
import com.ppap2.service.MarkerHighlightService;
import com.ppap2.service.PageCoordinateMapper;
import com.ppap2.viewmodel.AnnotationViewModel;
import com.ppap2.viewmodel.CommentSettings;
import com.ppap2.viewmodel.MainViewModel;
import com.ppap2.viewmodel.PenSettings;
import com.ppap2.viewmodel.SearchViewModel;
import com.ppap2.viewmodel.TextSelectionViewModel;
import com.ppap2.viewmodel.ToolPanelViewModel;
import com.ppap2.viewmodel.ToolType;

import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.collections.WeakListChangeListener;
import javafx.css.PseudoClass;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.effect.BlendMode;
import javafx.scene.image.Image;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.shape.Line;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;

/**
 * 1ページ分の annotation オーバーレイを管理する。
 *
 * <p>表示ノードの生成・選択枠の更新に加え、Selectツール（選択・ドラッグ移動）と
 * 作成ツール（コメント・テキストメモ・ハイライト・ペン・図形・画像）の
 * マウス操作を担当する。スロットの仮想化に合わせて生成・破棄される。</p>
 */
final class AnnotationOverlayController implements AnnotationNode.InteractionHandler {


    /** リンタ検索ヒット矩形の高さの拡大率（改修: 高さを増やす）。 */
    private static final double LINTER_HIT_HEIGHT_SCALE = 1.5;

    /** リンタ検索ヒット矩形の上側へのずらし量（元の高さに対する比率。改修）。 */
    private static final double LINTER_HIT_UP_SHIFT = 0.2;

    /** 特殊タブで選択中のヒットのハイライト色（非選択と区別する・改修）。 */
    private static final Color SPECIAL_SELECTED_HIT_COLOR = Color.web("#FF8C00");

    /** 辞書検索ヒット矩形の高さの拡大率（枠を現在の1.2倍の高さにする・改修）。 */
    private static final double DICTIONARY_HIT_HEIGHT_SCALE = 1.2;

    private final PdfViewerView owner;
    private final PageNode pageNode;
    private final PdfPage page;
    private final AnnotationViewModel annotations;
    private final ToolPanelViewModel tools;
    private final AnnotationHitTestService hitTest = new AnnotationHitTestService();

    private final Group overlay;
    private final Map<PdfAnnotationObject, AnnotationNode> nodes = new IdentityHashMap<>();

    private final ListChangeListener<PdfAnnotationObject> listListener = c -> rebuild();
    private final ListChangeListener<PdfAnnotationObject> selectionListener =
            c -> updateSelectionStyles();
    /** 選択表示の更新に使う2つのプロパティ共通リスナ（dispose で解除する）。 */
    private final javafx.beans.value.ChangeListener<Object> overlayListener =
            (o, ov, nv) -> {
                updateSelectionOverlay();
                updateCursor();
            };
    /** XeyesボタンON/OFFのリスナ（dispose で解除する・改修）。 */
    private final javafx.beans.value.ChangeListener<Boolean> xeyesListener =
            (o, ov, nv) -> updateCursor();

    /** 矩形作成ツール（テキストメモ・四角・円、およびテキストのない領域のハイライト）のドラッグプレビュー。 */
    private final Rectangle createPreview = new Rectangle();
    /** マーカー型ハイライト（テキスト行スナップ）のドラッグプレビュー（行矩形群）。 */
    private final Group highlightPreview = new Group();
    /** 直線・矢印のドラッグプレビュー。 */
    private final Line linePreview = new Line();
    /** ペンの描画中プレビュー。 */
    private final Path penPreview = new Path();
    /** 投げ縄選択のドラッグプレビュー（自由曲線・表示空間）。 */
    private final Path lassoPreview = new Path();
    /** Text Select の選択範囲表示（半透明矩形、仕様10）。 */
    private final Group selectionOverlay = new Group();
    /** このビューアの Text Select 選択状態。 */
    private final TextSelectionViewModel textSelection;
    /** 検索・リンタのハイライト表示（仕様3・16。PDFへ保存しない）。 */
    private final Group searchOverlay = new Group();
    // --- 参照オーバレイ / AI校正レイヤ（改修） ---
    /** 参照オーバレイの層（読み込んだ別PDFの annotation）。 */
    private final Group referenceOverlay;
    /** AI校正レイヤ（AI校正結果の透過ウィンドウ）。 */
    private final Group aiReviewOverlay;
    /** 参照・AI校正レイヤに生成した表示ノード（再構築時に dispose する）。 */
    private final List<AnnotationNode> externalVisuals = new ArrayList<>();
    /** 透過ウィンドウの再構築に使うリスナ（dispose で解除する）。 */
    private final ListChangeListener<MainViewModel.AnnotationEntry> referenceItemsListener =
            c -> rebuildExternalOverlays();
    private final ListChangeListener<MainViewModel.AnnotationEntry> aiItemsListener =
            c -> rebuildExternalOverlays();
    private final ListChangeListener<PdfAnnotationObject> referenceSelectionListener =
            c -> rebuildExternalOverlays();
    private final ListChangeListener<PdfAnnotationObject> aiSelectionListener =
            c -> rebuildExternalOverlays();
    private final ChangeListener<Boolean> aiVisibleListener =
            (o, ov, nv) -> rebuildExternalOverlays();
    private final ChangeListener<Boolean> referenceVisibleListener =
            (o, ov, nv) -> rebuildExternalOverlays();
    private final ChangeListener<Number> overlayRevisionListener =
            (o, ov, nv) -> rebuildExternalOverlays();
    /** 赤入れ一覧の表示リンク（絞り込み結果の表示切替・改修）。 */
    private final ChangeListener<Set<PdfAnnotationObject>> editVisibleListener =
            (o, ov, nv) -> updateRedlineVisibility();
    private final ChangeListener<Set<PdfAnnotationObject>> externalVisibleListener =
            (o, ov, nv) -> rebuildExternalOverlays();
    /** 透過ウィンドウのレイアウト確定待ちを1回にまとめるフラグ。 */
    private boolean overlayLayoutScheduled;
    /** 参照・AI校正の選択状態を表す擬似クラス。 */
    private static final PseudoClass OVERLAY_SELECTED =
            PseudoClass.getPseudoClass("selected");

    /** 透過ウィンドウの余白・ヘッダ高さ・最小サイズ（表示空間pt）。 */
    private static final double OVERLAY_WINDOW_PADDING = 6;
    private static final double OVERLAY_WINDOW_HEADER = 22;
    private static final double OVERLAY_WINDOW_MIN_WIDTH = 110;
    private static final double OVERLAY_WINDOW_MIN_HEIGHT = 40;

    /** 検索結果・フォーカス移動の追随用リスナ（dispose で解除する）。 */
    private final ListChangeListener<SearchHit> searchResultsListener =
            c -> updateSearchOverlay();
    private final ListChangeListener<SearchHit> linterHitsListener =
            c -> updateSearchOverlay();
    private final ListChangeListener<SearchHit> courierHitsListener =
            c -> updateSearchOverlay();
    private final ListChangeListener<SearchHit> superscriptHitsListener =
            c -> updateSearchOverlay();
    private final ListChangeListener<SearchHit> figureTableHitsListener =
            c -> updateSearchOverlay();
    /** 辞書タブで選択したNG単語の一致箇所（改修: NGワード辞書対応）。 */
    private final ListChangeListener<SearchHit> dictionaryHitsListener =
            c -> updateSearchOverlay();
    /** 特殊タブの検索対象リストの選択変更（オーバーレイ色の変更・改修）。 */
    private final javafx.beans.value.ChangeListener<SearchHit> selectedSpecialHitListener =
            (o, ov, nv) -> updateSearchOverlay();
    /** 特殊タブの拡大表示ON/OFF（改修）。 */
    private final javafx.beans.value.ChangeListener<Boolean> specialEnlargedListener =
            (o, ov, nv) -> updateSearchOverlay();
    /** 特殊オプションの色変更（改修）。 */
    private final javafx.beans.value.ChangeListener<Color> specialColorListener =
            (o, ov, nv) -> updateSearchOverlay();
    private final javafx.beans.value.ChangeListener<SearchHit> currentHitListener =
            (o, ov, nv) -> updateSearchOverlay();
    /** Link annotation の非表示設定の変更（改修）。 */
    private final javafx.beans.value.ChangeListener<Boolean> hideLinkListener =
            (o, ov, nv) -> rebuild();

    // --- Selectツールのドラッグ移動状態（グループ選択時は全メンバー） ---
    private List<PdfAnnotationObject> moveTargets = List.of();
    private Point2D lastDisplay;
    private double totalUserDx;
    private double totalUserDy;
    private boolean dragMoved;
    /** ドラッグ中にページ外への描画を許可しているか（改修: ページ間ドラッグ）。 */
    private boolean moveVisualActive;

    // --- 作成ツールのドラッグ状態 ---
    private Point2D createStart;

    // --- 投げ縄選択のドラッグ状態 ---
    /** 描き途中の投げ縄の頂点列（表示空間）。 */
    private final List<Point2D> lassoPoints = new ArrayList<>();
    private boolean lassoing;
    /** 投げ縄の追加選択（Shift 押下）か（改修）。 */
    private boolean lassoAdditive;
    /** 追加選択の基準となる投げ縄開始時の選択（改修）。 */
    private List<PdfAnnotationObject> lassoBaseSelection = List.of();

    // --- Text Select（仕様10）のドラッグ状態 ---
    private boolean textSelecting;
    /** テキスト選択ドラッグの最後の移動時刻（改修: 2秒以上そのまま離すと右クリック相当）。 */
    private long textSelectLastMoveNanos;
    /** そのまま押さえ続けた場合に右クリック相当とみなす時間（ミリ秒・改修）。 */
    private static final long TEXT_SELECT_HOLD_MENU_MS = 1500;

    // --- Selectツールの長押し（改修: 右クリック相当） ---
    /** そのまま押さえ続けた場合に右クリック相当とみなす時間（ミリ秒）。 */
    private static final long SELECT_HOLD_MENU_MS = 800;
    /** 長押しとみなす移動許容（画面ピクセル）。これを超えて動いたら長押し解除。 */
    private static final double SELECT_HOLD_MOVE_TOLERANCE = 5;
    /** 長押し対象の annotation（Press時に確定。null なら長押し判定しない）。 */
    private PdfAnnotationObject selectHoldModel;
    private AnnotationNode selectHoldNode;
    private double selectHoldScreenX;
    private double selectHoldScreenY;
    private long selectHoldStartNanos;
    /** 長押し中に許容を超えて移動したか（移動したら右クリック相当にしない）。 */
    private boolean selectHoldMoved;

    /** 直近の MOUSE_PRESSED での Ctrl 押下状態。ContextMenuEvent は修飾キーを
     *  持たないため、右クリック判定（バウンディングボックス選択の Ctrl 規則・改修）
     *  にこの記録を使う。 */
    private boolean lastMouseCtrlDown;

    // --- ペン（仕様11） ---
    /** 描画中ストローク（ユーザー空間）。 */
    private InkStroke currentStroke;
    /** 描画中ストロークに適用するペン（ペン1〜3）の設定。 */
    private PenSettings currentPen;

    // --- リサイズ（改修: 画像・四角・円・直線・テキストメモのハンドルドラッグで拡大縮小） ---
    /** リサイズ中の画像。 */
    private ImageAnnotation resizingImage;
    /** リサイズ中の手書き（Ink・改修: ハンドルドラッグでストロークを拡縮）。 */
    private InkAnnotation resizingInk;
    /** 手書きのドラッグ開始時のストローク（Undo 用）と外接矩形。 */
    private List<InkStroke> inkOriginalStrokes;
    private Rectangle2D inkOriginalBounds;
    /** リサイズ中のオブジェクト（四角・円・直線・テキストメモ）。 */
    private PdfAnnotationObject resizingShape;
    /** リサイズ中のハイライト（改修: 長さ変更）。 */
    private HighlightAnnotation resizingHighlight;
    /** ハイライトのドラッグ開始時の行矩形（ユーザー空間・Undo 用）。 */
    private List<Rectangle2D> highlightOriginalQuads;
    /** ハイライトのドラッグ開始時の行矩形（表示空間・長さ計算用）。 */
    private List<Rectangle2D> highlightStartDisplayQuads;
    private ResizeHandle resizeHandle;
    /** ドラッグ開始時の表示空間矩形。 */
    private Rectangle2D resizeStartDisplay;
    /** ドラッグ開始時のユーザー空間矩形（Undo 用）。 */
    private Rectangle2D resizeOriginalUser;
    /** 直線のドラッグ開始時の端点（Undo 用）。 */
    private Point2D lineOriginalStart;
    private Point2D lineOriginalEnd;
    /** 直線の端点ハンドルと実際の端点の表示座標オフセット（改修）。 */
    private Point2D lineResizeOffset = new Point2D(0, 0);
    /** 矩形リサイズのハンドルと枠の角との表示座標オフセット（改修）。 */
    private Point2D resizeGrabOffset = new Point2D(0, 0);

    /** リサイズで縮められる最小サイズ（表示空間pt）。 */
    private static final double MIN_RESIZE_SIZE = 8;
    /** 直線の端点ドラッグで縮められる最小の長さ（表示空間pt）。 */
    private static final double MIN_LINE_LENGTH = 3;

    private boolean disposed;

    AnnotationOverlayController(PdfViewerView owner, PageNode pageNode) {
        this.owner = owner;
        this.pageNode = pageNode;
        this.page = pageNode.getPage();
        this.annotations = owner.getMainVm().getAnnotations();
        this.tools = owner.getMainVm().getToolPanel();
        this.overlay = pageNode.getAnnotationOverlay();
        this.referenceOverlay = pageNode.getReferenceOverlay();
        this.aiReviewOverlay = pageNode.getAiReviewOverlay();

        createPreview.getStyleClass().add("create-preview");
        createPreview.setMouseTransparent(true);
        createPreview.setVisible(false);

        highlightPreview.setMouseTransparent(true);
        highlightPreview.setVisible(false);
        // 改修: 確定後のハイライトと同じ Multiply 合成でプレビューする
        highlightPreview.setBlendMode(BlendMode.MULTIPLY);

        linePreview.getStyleClass().add("create-preview-line");
        linePreview.setMouseTransparent(true);
        linePreview.setVisible(false);

        penPreview.getStyleClass().add("pen-preview");
        penPreview.setMouseTransparent(true);
        penPreview.setVisible(false);
        // 確定後の InkNode と同じ線端・結合（Acrobat の appearance に合わせる）
        penPreview.setStrokeLineCap(StrokeLineCap.ROUND);
        penPreview.setStrokeLineJoin(StrokeLineJoin.ROUND);

        lassoPreview.getStyleClass().add("lasso-preview");
        lassoPreview.setMouseTransparent(true);
        lassoPreview.setVisible(false);

        selectionOverlay.getStyleClass().add("text-selection-overlay");
        selectionOverlay.setMouseTransparent(true);

        searchOverlay.getStyleClass().add("search-hit-overlay");
        searchOverlay.setMouseTransparent(true);

        textSelection = owner.getTextSelection();
        textSelection.selectionProperty().addListener(overlayListener);
        tools.selectedToolProperty().addListener(overlayListener);
        // Xeyesボタン（改修）のON/OFFでもページカーソルを更新する
        // （ツール選択とは独立した単独のトグルのため、ここで個別に監視する）
        XeyesCursor.activeProperty().addListener(xeyesListener);

        SearchViewModel searchVm = owner.getMainVm().getSearch();
        searchVm.getResults().addListener(searchResultsListener);
        searchVm.getLinterHits().addListener(linterHitsListener);
        searchVm.getCourierHits().addListener(courierHitsListener);
        searchVm.getSuperscriptHits().addListener(superscriptHitsListener);
        searchVm.getFigureTableHits().addListener(figureTableHitsListener);
        searchVm.getDictionaryOccurrences().addListener(dictionaryHitsListener);
        searchVm.selectedSpecialHitProperty().addListener(selectedSpecialHitListener);
        searchVm.specialHighlightEnlargedProperty().addListener(specialEnlargedListener);
        searchVm.courierColorProperty().addListener(specialColorListener);
        searchVm.superscriptColorProperty().addListener(specialColorListener);
        searchVm.figureTableColorProperty().addListener(specialColorListener);
        searchVm.currentHitProperty().addListener(currentHitListener);
        tools.hideLinkAnnotationsProperty().addListener(hideLinkListener);

        // 参照オーバレイ / AI校正レイヤの一覧・選択・表示状態（改修）
        MainViewModel mainVm = owner.getMainVm();
        mainVm.getReferenceItems().addListener(referenceItemsListener);
        mainVm.getAiItems().addListener(aiItemsListener);
        mainVm.getReferenceSelection().addListener(referenceSelectionListener);
        mainVm.getAiSelection().addListener(aiSelectionListener);
        mainVm.overlayRevisionProperty().addListener(overlayRevisionListener);
        mainVm.editVisibleAnnotationsProperty().addListener(editVisibleListener);
        mainVm.referenceVisibleAnnotationsProperty().addListener(externalVisibleListener);
        mainVm.aiVisibleAnnotationsProperty().addListener(externalVisibleListener);
        mainVm.getViewer().aiReviewVisibleProperty().addListener(aiVisibleListener);
        mainVm.getViewer().referenceOverlayVisibleProperty()
                .addListener(referenceVisibleListener);

        page.getAnnotations().addListener(
                new WeakListChangeListener<>(listListener));
        annotations.getSelection().addListener(
                new WeakListChangeListener<>(selectionListener));
        // 弱参照リスナがGCされないようフィールドで強参照を保持する
        // （listListener / selectionListener 自体が強参照）

        pageNode.setOnMousePressed(this::handlePagePressed);
        pageNode.setOnMouseDragged(this::handlePageDragged);
        pageNode.setOnMouseReleased(this::handlePageReleased);
        pageNode.setOnContextMenuRequested(this::handleContextMenuRequested);
        rebuild();
        rebuildExternalOverlays();
        updateCursor();
    }

    void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        owner.hideCommentPopup();
        for (AnnotationNode node : nodes.values()) {
            node.dispose();
        }
        nodes.clear();
        overlay.getChildren().clear();
        textSelection.selectionProperty().removeListener(overlayListener);
        tools.selectedToolProperty().removeListener(overlayListener);
        XeyesCursor.activeProperty().removeListener(xeyesListener);
        SearchViewModel searchVm = owner.getMainVm().getSearch();
        searchVm.getResults().removeListener(searchResultsListener);
        searchVm.getLinterHits().removeListener(linterHitsListener);
        searchVm.getCourierHits().removeListener(courierHitsListener);
        searchVm.getSuperscriptHits().removeListener(superscriptHitsListener);
        searchVm.getFigureTableHits().removeListener(figureTableHitsListener);
        searchVm.getDictionaryOccurrences().removeListener(dictionaryHitsListener);
        searchVm.selectedSpecialHitProperty().removeListener(selectedSpecialHitListener);
        searchVm.specialHighlightEnlargedProperty().removeListener(specialEnlargedListener);
        searchVm.courierColorProperty().removeListener(specialColorListener);
        searchVm.superscriptColorProperty().removeListener(specialColorListener);
        searchVm.figureTableColorProperty().removeListener(specialColorListener);
        searchVm.currentHitProperty().removeListener(currentHitListener);
        tools.hideLinkAnnotationsProperty().removeListener(hideLinkListener);
        MainViewModel mainVm = owner.getMainVm();
        mainVm.getReferenceItems().removeListener(referenceItemsListener);
        mainVm.getAiItems().removeListener(aiItemsListener);
        mainVm.getReferenceSelection().removeListener(referenceSelectionListener);
        mainVm.getAiSelection().removeListener(aiSelectionListener);
        mainVm.overlayRevisionProperty().removeListener(overlayRevisionListener);
        mainVm.editVisibleAnnotationsProperty().removeListener(editVisibleListener);
        mainVm.referenceVisibleAnnotationsProperty().removeListener(externalVisibleListener);
        mainVm.aiVisibleAnnotationsProperty().removeListener(externalVisibleListener);
        mainVm.getViewer().aiReviewVisibleProperty().removeListener(aiVisibleListener);
        mainVm.getViewer().referenceOverlayVisibleProperty()
                .removeListener(referenceVisibleListener);
        disposeExternalVisuals();
        referenceOverlay.getChildren().clear();
        aiReviewOverlay.getChildren().clear();
    }

    /** 参照・AI校正レイヤの表示ノードを破棄する（改修）。 */
    private void disposeExternalVisuals() {
        for (AnnotationNode visual : externalVisuals) {
            visual.dispose();
        }
        externalVisuals.clear();
    }

    // ------------------------------------------------------------------ build

    private void rebuild() {
        for (AnnotationNode node : nodes.values()) {
            node.dispose();
        }
        nodes.clear();
        overlay.getChildren().clear();
        for (PdfAnnotationObject model : page.getAnnotations()) {
            // 設定により Link annotation を非表示にする（改修）
            if (tools.isHideLinkAnnotations()
                    && model instanceof UnsupportedAnnotation unsupported
                    && unsupported.isLink()) {
                continue;
            }
            AnnotationNode node = AnnotationNodeFactory.create(model, page);
            node.setInteractionHandler(this);
            node.setOnContextMenuRequested(e -> showContextMenu(model, node, e));
            nodes.put(model, node);
            overlay.getChildren().add(node);
        }
        overlay.getChildren().addAll(searchOverlay, selectionOverlay,
                createPreview, highlightPreview, linePreview, penPreview,
                lassoPreview);
        updateRedlineVisibility();
        updateSelectionStyles();
        updateSelectionOverlay();
        updateSearchOverlay();
    }

    /**
     * 赤入れ一覧の表示リンクに合わせて、PDF 上の annotation の表示を切り替える（改修）。
     * 表示リンク OFF・絞り込みなしのときは全表示。
     */
    private void updateRedlineVisibility() {
        MainViewModel mainVm = owner.getMainVm();
        for (Map.Entry<PdfAnnotationObject, AnnotationNode> entry : nodes.entrySet()) {
            entry.getValue().setVisible(
                    mainVm.isEditAnnotationVisible(entry.getKey()));
        }
    }

    /**
     * 当たり判定・投げ縄の対象にする annotation（表示リンクで非表示のものを除く・改修）。
     */
    private List<PdfAnnotationObject> hitTestCandidates() {
        MainViewModel mainVm = owner.getMainVm();
        List<PdfAnnotationObject> all = page.getAnnotations();
        List<PdfAnnotationObject> visible = new ArrayList<>(all.size());
        for (PdfAnnotationObject annotation : all) {
            if (mainVm.isEditAnnotationVisible(annotation)) {
                visible.add(annotation);
            }
        }
        return visible;
    }

    // -------------------------------------------- reference / AI overlay windows

    /**
     * 参照オーバレイ・AI校正レイヤの透過ウィンドウを再構築する（改修）。
     *
     * <p>各 annotation は透過ウィンドウ内に表示し、「反映」ボタンで現在の
     * PDF へ追加できる。参照PDFファイルへの書き出しは行わない。参照オーバレイ・
     * AI校正レイヤのウィンドウは通常15%の不透明度で表示し、選択状態のときは
     * 背景を30%にして操作ボタンを表示する（ウィンドウ内のオブジェクトは
     * 不透明度100%・改修）。</p>
     */
    private void rebuildExternalOverlays() {
        if (disposed) {
            return;
        }
        disposeExternalVisuals();
        referenceOverlay.getChildren().clear();
        aiReviewOverlay.getChildren().clear();
        MainViewModel mainVm = owner.getMainVm();
        int pageIndex = page.getPageIndex();
        if (pageIndex < 0) {
            return;
        }
        if (mainVm.getViewer().isReferenceOverlayVisible()) {
            for (MainViewModel.AnnotationEntry entry : mainVm.getReferenceItems()) {
                if (entry.pageIndex() == pageIndex && isReferenceEntryVisible(entry)) {
                    referenceOverlay.getChildren().add(buildOverlayWindow(entry, false));
                }
            }
        }
        if (mainVm.getViewer().isAiReviewVisible()) {
            for (MainViewModel.AnnotationEntry entry : mainVm.getAiItems()) {
                if (entry.pageIndex() == pageIndex && isAiEntryVisible(entry)) {
                    aiReviewOverlay.getChildren().add(buildOverlayWindow(entry, true));
                }
            }
        }
        scheduleOverlayLayout();
    }

    /** 赤入れ一覧の表示リンクで、この参照タブの行を表示するか（改修）。 */
    private boolean isReferenceEntryVisible(MainViewModel.AnnotationEntry entry) {
        for (PdfAnnotationObject member : entry.members()) {
            if (owner.getMainVm().isReferenceAnnotationVisible(member)) {
                return true;
            }
        }
        return false;
    }

    /** 赤入れ一覧の表示リンクで、この AI校正タブの行を表示するか（改修）。 */
    private boolean isAiEntryVisible(MainViewModel.AnnotationEntry entry) {
        for (PdfAnnotationObject member : entry.members()) {
            if (owner.getMainVm().isAiAnnotationVisible(member)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 追加した透過ウィンドウのヘッダ（反映・削除ボタン）のレイアウトを確定させる（改修）。
     * Group 内の Pane は自動レイアウトされないため、CSS 適用後に明示的に整列する。
     */
    private void scheduleOverlayLayout() {
        if (overlayLayoutScheduled) {
            return;
        }
        overlayLayoutScheduled = true;
        Platform.runLater(() -> {
            overlayLayoutScheduled = false;
            layoutOverlayGroup(referenceOverlay);
            layoutOverlayGroup(aiReviewOverlay);
        });
    }

    private static void layoutOverlayGroup(Group group) {
        for (Node child : group.getChildren()) {
            if (!(child instanceof Pane pane)) {
                continue;
            }
            pane.applyCss();
            for (Node node : pane.getChildren()) {
                if (node instanceof Region region) {
                    region.applyCss();
                    region.autosize();
                    region.layout();
                }
            }
            pane.layout();
        }
    }

    /** 参照・AI校正の1オブジェクトを透過ウィンドウとして組み立てる（改修）。 */
    private Node buildOverlayWindow(MainViewModel.AnnotationEntry entry, boolean ai) {
        MainViewModel mainVm = owner.getMainVm();
        PdfAnnotationObject model = entry.annotation();
        Rectangle2D bounds = PageCoordinateMapper.rectToDisplay(model.getBounds(), page);
        // ウィンドウはオブジェクトの外接矩形＋ヘッダ＋余白に合わせる。
        // ページ上端・左端をはみ出さないよう位置をクランプする。
        double windowX = Math.max(0, bounds.getMinX() - OVERLAY_WINDOW_PADDING);
        double windowY = Math.max(0, bounds.getMinY()
                - OVERLAY_WINDOW_HEADER - OVERLAY_WINDOW_PADDING);
        double windowWidth = Math.max(OVERLAY_WINDOW_MIN_WIDTH,
                bounds.getMaxX() + OVERLAY_WINDOW_PADDING - windowX);
        double windowHeight = Math.max(OVERLAY_WINDOW_MIN_HEIGHT,
                bounds.getMaxY() + OVERLAY_WINDOW_PADDING - windowY);

        Pane window = new Pane();
        window.getStyleClass().add(ai
                ? "ai-overlay-window" : "reference-overlay-window");
        window.setMinSize(windowWidth, windowHeight);
        window.setPrefSize(windowWidth, windowHeight);
        window.setMaxSize(windowWidth, windowHeight);
        window.resize(windowWidth, windowHeight);
        window.setLayoutX(windowX);
        window.setLayoutY(windowY);

        boolean selected = ai ? mainVm.getAiSelection().contains(model)
                : mainVm.getReferenceSelection().contains(model);
        window.pseudoClassStateChanged(OVERLAY_SELECTED, selected);
        if (!ai) {
            // 参照オーバレイのウィンドウ色は設定で変更できる（改修）。
            // 選択状態では背景を不透明度30%にし、ウィンドウ内のオブジェクトは
            // 不透明度100%で表示する（非選択時はウィンドウ全体を15%で薄く表示）。
            Color base = AppPreferences.loadReferenceOverlayColor();
            Color background = selected
                    ? Color.color(base.getRed(), base.getGreen(), base.getBlue(), 0.30)
                    : base;
            window.setStyle("-fx-background-color: " + toCssRgba(background) + ";");
        }

        boolean applied = ai ? mainVm.isAiApplied(model)
                : mainVm.isReferenceApplied(model);
        Button apply = new Button(applied ? "反映済み" : "反映");
        apply.getStyleClass().add("overlay-apply-button");
        apply.setDisable(applied);
        apply.setOnAction(e -> {
            if (ai) {
                mainVm.applyAiEntry(entry);
            } else {
                mainVm.applyReferenceEntry(entry);
            }
            e.consume();
        });
        Button delete = new Button("×");
        delete.getStyleClass().add("overlay-delete-button");
        delete.setOnAction(e -> {
            if (ai) {
                mainVm.deleteAiEntries(List.of(entry));
            } else {
                mainVm.deleteReferenceEntries(List.of(entry));
            }
            e.consume();
        });
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        // 属性名（「テキスト」「手書き」など）は表示せず、選択状態のときだけ
        // 「反映」「消去」ボタンを表示する（改修）
        HBox header = new HBox(4, apply, spacer, delete);
        header.getStyleClass().addAll("overlay-window-header",
                "plain-overlay-header");
        header.setVisible(selected);
        header.setManaged(selected);
        header.setAlignment(Pos.CENTER_LEFT);
        header.resize(windowWidth, OVERLAY_WINDOW_HEADER);
        header.setPrefWidth(windowWidth);
        header.relocate(0, 0);
        // Group 内の Pane は自動レイアウトされないため、ヘッダを明示的に整列する
        header.layout();

        // オブジェクト本体（ページの表示座標系）をウィンドウ内へ平行移動する。
        Node visual = ai ? aiWindowVisual(model) : referenceWindowVisual(model);
        Group holder = new Group(visual);
        holder.setTranslateX(-windowX);
        holder.setTranslateY(-windowY);
        holder.setMouseTransparent(true);

        window.getChildren().addAll(header, holder);

        window.setOnMousePressed(e -> {
            if (e.getButton() != MouseButton.PRIMARY) {
                return;
            }
            if (ai) {
                mainVm.selectAiObject(model);
            } else {
                mainVm.selectReferenceObject(model);
            }
            e.consume();
        });
        window.setOnContextMenuRequested(e -> {
            MenuItem applyItem = new MenuItem(applied ? "反映済み" : "反映");
            applyItem.setDisable(applied);
            applyItem.setOnAction(ev -> {
                if (ai) {
                    mainVm.applyAiEntry(entry);
                } else {
                    mainVm.applyReferenceEntry(entry);
                }
                ev.consume();
            });
            MenuItem deleteItem = new MenuItem("削除");
            deleteItem.setOnAction(ev -> {
                if (ai) {
                    mainVm.deleteAiEntries(List.of(entry));
                } else {
                    mainVm.deleteReferenceEntries(List.of(entry));
                }
                ev.consume();
            });
            ContextMenu menu = new ContextMenu(applyItem, deleteItem);
            ContextMenuTracker.show(menu, window, e.getScreenX(), e.getScreenY());
            e.consume();
        });
        return window;
    }

    /** JavaFX Color（透明度含む）を CSS の rgba(...) 表記へ変換する（改修）。 */
    private static String toCssRgba(Color color) {
        return String.format("rgba(%d, %d, %d, %.2f)",
                (int) Math.round(color.getRed() * 255),
                (int) Math.round(color.getGreen() * 255),
                (int) Math.round(color.getBlue() * 255),
                color.getOpacity());
    }

    /** 参照オブジェクトの表示ノード（参照PDFの annotation と同じ見た目・改修）。 */
    private Node referenceWindowVisual(PdfAnnotationObject model) {
        AnnotationNode visual = AnnotationNodeFactory.create(model, page);
        externalVisuals.add(visual);
        return visual;
    }

    /** AI校正オブジェクトの表示ノード（校正記号＋メッセージ・改修）。 */
    private Node aiWindowVisual(PdfAnnotationObject model) {
        AiReviewItem item = owner.getMainVm().getAiReviewItem(model);
        if (item != null) {
            return PdfViewerView.buildAiReviewNode(item);
        }
        return referenceWindowVisual(model);
    }

    /** Text Select の選択範囲矩形を更新する（表示空間＝オーバーレイ座標系）。 */
    private void updateSelectionOverlay() {
        selectionOverlay.getChildren().clear();
        PdfSelection selection = textSelection.getSelection();
        if (selection == null || selection.isEmpty()
                || selection.getPageIndex() != page.getPageIndex()
                || tools.getSelectedTool() != ToolType.TEXT_SELECT) {
            return;
        }
        for (Rectangle2D rect : selection.getLineRects()) {
            Rectangle node = new Rectangle(
                    rect.getMinX(), rect.getMinY(), rect.getWidth(), rect.getHeight());
            node.getStyleClass().add("text-selection-rect");
            node.setMouseTransparent(true);
            selectionOverlay.getChildren().add(node);
        }
    }

    /** ツールに応じてページのカーソルを切り替える（改修: テキスト選択・ハイライトは「I」、
     *  投げ縄は十字。XeyesボタンON中は実カーソルを隠し、XeyesCursor が描く
     *  2倍矢印がマウスへ追従する）。 */
    private void updateCursor() {
        if (XeyesCursor.isActive()) {
            pageNode.setCursor(XeyesCursor.hiddenCursor());
            return;
        }
        ToolType tool = tools.getSelectedTool();
        // ハイライトはテキスト行をなぞって作成するため「I」カーソルにする（改修）
        pageNode.setCursor(tool.isHighlightTool() ? Cursor.TEXT : switch (tool) {
            case TEXT_SELECT -> Cursor.TEXT;
            case LASSO -> Cursor.CROSSHAIR;
            default -> Cursor.DEFAULT;
        });
    }

    /**
     * 検索・リンタのハイライト矩形を更新する（表示空間＝オーバーレイ座標系）。
     * リンタのハイライトはワード色、現在の検索候補は強調色で描く。
     */
    private void updateSearchOverlay() {
        searchOverlay.getChildren().clear();
        int pageIndex = page.getPageIndex();
        if (pageIndex < 0) {
            return;
        }
        SearchViewModel searchVm = owner.getMainVm().getSearch();
        for (SearchHit hit : searchVm.getLinterHits()) {
            addLintHit(hit, pageIndex, false, false);
        }
        // 特殊リンタ（クーリエ・上付き・改修）もワードリンタと同じ見た目で描く。
        // 選択中のヒットは色を変え、最後に描いて最前面に出す。
        // 拡大表示ONのときは特殊ヒットの矩形を大きくする（改修）。
        boolean enlarge = searchVm.isSpecialHighlightEnlarged();
        SearchHit selectedSpecial = searchVm.getSelectedSpecialHit();
        for (SearchHit hit : searchVm.getCourierHits()) {
            if (hit != selectedSpecial) {
                addLintHit(hit, pageIndex, false, enlarge);
            }
        }
        for (SearchHit hit : searchVm.getSuperscriptHits()) {
            if (hit != selectedSpecial) {
                addLintHit(hit, pageIndex, false, enlarge);
            }
        }
        for (SearchHit hit : searchVm.getFigureTableHits()) {
            if (hit != selectedSpecial) {
                addLintHit(hit, pageIndex, false, enlarge);
            }
        }
        if (selectedSpecial != null) {
            addLintHit(selectedSpecial, pageIndex, true, enlarge);
        }
        for (SearchHit hit : searchVm.getResults()) {
            if (hit.getPageIndex() != pageIndex) {
                continue;
            }
            boolean current = hit == searchVm.getCurrentHit();
            // 行をまたぐ一致は行ごとに描く（改修）
            for (Rectangle node : hitRects(hit)) {
                node.getStyleClass().add(current
                        ? "search-current-rect" : "search-hit-rect");
                searchOverlay.getChildren().add(node);
            }
        }
        // 辞書タブで選択中のNG単語の一致箇所（改修: NGワード辞書対応）。
        // 通常検索・リンタと区別できるよう緑色で描く。
        for (SearchHit hit : searchVm.getDictionaryOccurrences()) {
            if (hit.getPageIndex() != pageIndex) {
                continue;
            }
            for (Rectangle node : hitRects(hit)) {
                // 緑の枠を現在の高さの1.2倍にする（上下対称に広げる）
                double extra = node.getHeight() * (DICTIONARY_HIT_HEIGHT_SCALE - 1);
                node.setY(node.getY() - extra / 2);
                node.setHeight(node.getHeight() + extra);
                node.getStyleClass().add("dictionary-hit-rect");
                searchOverlay.getChildren().add(node);
            }
        }
    }

    /**
     * リンタ（ワード・特殊）の1件をハイライト矩形として描く。
     *
     * @param selected 特殊タブで選択中のヒットなら true（色を変える・改修）
     * @param enlarge  特殊タブの拡大表示ONなら true（改修）
     */
    private void addLintHit(SearchHit hit, int pageIndex, boolean selected,
            boolean enlarge) {
        Color highlight = selected ? SPECIAL_SELECTED_HIT_COLOR : hit.getHighlightColor();
        if (hit.getPageIndex() != pageIndex || highlight == null) {
            return;
        }
        // 行をまたぐ一致は行ごとに描く（改修）
        for (Rectangle node : hitRects(hit)) {
            // 高さを1.5倍（拡大表示ON時は2.4倍）に広げる（改修）。
            // グリフ密着の矩形は見づらいため上下対称に広げ、上側へ少しずらす。
            double baseHeight = node.getHeight();
            double heightScale = enlarge ? 2.4 : LINTER_HIT_HEIGHT_SCALE;
            double upShift = enlarge ? 0.3 : LINTER_HIT_UP_SHIFT;
            double extra = baseHeight * (heightScale - 1);
            // 拡大表示時は横方向にも広げて検索対象を目立たせる
            double sideMargin = enlarge ? baseHeight * 0.35 : 0;
            node.setX(node.getX() - sideMargin);
            node.setWidth(node.getWidth() + sideMargin * 2);
            node.setY(node.getY() - extra / 2 - baseHeight * upShift);
            node.setHeight(baseHeight + extra);
            node.getStyleClass().add(selected
                    ? "linter-hit-selected-rect"
                    : (enlarge ? "linter-hit-enlarged-rect" : "linter-hit-rect"));
            // ハイライトの塗りは不透明度30%（選択中は45%、拡大時は40%・改修）。
            double opacity = selected ? 0.45 : (enlarge ? 0.4 : 0.3);
            node.setFill(Color.color(highlight.getRed(), highlight.getGreen(),
                    highlight.getBlue(), opacity));
            searchOverlay.getChildren().add(node);
        }
    }

    /** 検索ヒットのハイライト矩形（行をまたぐ一致は行ごとに1件・改修）。 */
    private static List<Rectangle> hitRects(SearchHit hit) {
        List<Rectangle2D> segments = hit.getSegments();
        if (segments == null || segments.isEmpty()) {
            Rectangle2D bounds = hit.getBounds();
            segments = bounds == null ? List.of() : List.of(bounds);
        }
        List<Rectangle> rects = new ArrayList<>(segments.size());
        for (Rectangle2D bounds : segments) {
            Rectangle node = new Rectangle(bounds.getMinX(), bounds.getMinY(),
                    bounds.getWidth(), bounds.getHeight());
            node.setMouseTransparent(true);
            rects.add(node);
        }
        return rects;
    }

    /**
     * annotation を右クリックした際の編集メニュー（仕様8）。
     * Selectツール、または投げ縄・コメント・テキストメモ・ハイライト・ペン・
     * 直線・四角・円ツール選択中（右クリックで既存オブジェクトを選択して編集。
     * 投げ縄はSelectと同じ挙動）。
     */
    private void showContextMenu(PdfAnnotationObject model, AnnotationNode node,
            ContextMenuEvent e) {
        showContextMenu(model, node, e.getScreenX(), e.getScreenY());
        e.consume();
    }

    /** annotation の編集メニューを画面座標指定で表示する（長押し・改修でも使う）。 */
    private void showContextMenu(PdfAnnotationObject model, AnnotationNode node,
            double screenX, double screenY) {
        ToolType tool = tools.getSelectedTool();
        if (tool != ToolType.SELECT && tool != ToolType.LASSO
                && tool != ToolType.COMMENT && tool != ToolType.TEXT_MEMO
                && tool != ToolType.SQUARE
                && tool != ToolType.CIRCLE && tool != ToolType.LINE
                && !tool.isHighlightTool() && !tool.isPenTool()) {
            return;
        }
        // 複数選択している場合は、選択全体に共通するメニューを表示する
        // （投げ縄だけでなく、選択ツールの Shift+クリックによる複数選択も含む・改修）
        List<PdfAnnotationObject> selected = selectionOnPage();
        if ((tool == ToolType.LASSO || tool == ToolType.SELECT)
                && selected.size() > 1 && selected.contains(model)) {
            showSelectionContextMenu(selected, node, screenX, screenY);
            return;
        }
        annotations.select(model, page);
        ContextMenu menu = ContextMenuBuilder.build(model, annotations,
                () -> owner.showCommentPopup((CommentAnnotation) model, node),
                tools.isShowContextMenuProperties());
        if (menu != null) {
            ContextMenuTracker.show(menu, node, screenX, screenY);
        }
    }

    /** 複数選択（投げ縄）の共通コンテキストメニューを表示する。 */
    private void showSelectionContextMenu(List<PdfAnnotationObject> targets,
            Node anchor, ContextMenuEvent e) {
        showSelectionContextMenu(targets, anchor, e.getScreenX(), e.getScreenY());
        e.consume();
    }

    private void showSelectionContextMenu(List<PdfAnnotationObject> targets,
            Node anchor, double screenX, double screenY) {
        ContextMenu menu = ContextMenuBuilder.buildForSelection(
                targets, annotations, () -> { }, tools.isShowContextMenuProperties());
        if (menu != null) {
            ContextMenuTracker.show(menu, anchor, screenX, screenY);
        }
    }

    /**
     * 現在の選択のうち、このページに実在するものだけを返す。
     * Undo 後に選択へ残った削除済みオブジェクト等を除外する。
     */
    private List<PdfAnnotationObject> selectionOnPage() {
        List<PdfAnnotationObject> result = new ArrayList<>();
        for (PdfAnnotationObject selected : annotations.getSelection()) {
            if (page.getAnnotations().contains(selected)) {
                result.add(selected);
            }
        }
        return result;
    }

    /** 点が矩形（4ptの余白を含む）内にあるか。当たり判定拡大（改修）。 */
    private static boolean containsWithMargin(Rectangle2D bounds, Point2D point) {
        double margin = 4;
        return point.getX() >= bounds.getMinX() - margin
                && point.getX() <= bounds.getMaxX() + margin
                && point.getY() >= bounds.getMinY() - margin
                && point.getY() <= bounds.getMaxY() + margin;
    }

    private void updateSelectionStyles() {
        for (Map.Entry<PdfAnnotationObject, AnnotationNode> entry : nodes.entrySet()) {
            entry.getValue().setSelected(annotations.isSelected(entry.getKey()));
        }
    }

    /**
     * ページの右クリックの処理。
     *
     * <p>Text Select では選択範囲のコンテキストメニュー（仕様10: 5項目）を表示する。
     * 選択範囲外を右クリックした場合は選択を解除する。</p>
     *
     * <p>選択ツール・投げ縄ツール・ペンツールでは、左クリックの選択判定と同じく、
     * 対象オブジェクトのバウンディングボックス内を右クリックしたときもその
     * annotation を選択して編集メニューを表示する（改修。アノテーションそのものを
     * 右クリックした場合は先にノード側の showContextMenu が処理する）。投げ縄
     * ツールは選択ツールと同じ挙動とし、複数選択中は選択全体の共通メニューを
     * 表示する。Ctrl押下中はバウンディングボックスによる判定を行わない
     * （左クリックと同じ規則）。</p>
     */
    private void handleContextMenuRequested(ContextMenuEvent e) {
        if (tools.getSelectedTool() != ToolType.TEXT_SELECT) {
            ToolType tool = tools.getSelectedTool();
            // 選択ツールと投げ縄ツールは同じ挙動にする（複数選択の共通メニュー・
            // バウンディングボックス内の右クリックで対象オブジェクトのメニュー）。
            if (tool != ToolType.SELECT && tool != ToolType.LASSO
                    && !tool.isPenTool()) {
                return;
            }
            if (lastMouseCtrlDown) {
                return;
            }
            // 改修: 選択ツール・投げ縄ツールで複数選択している場合は、選択中の
            // オブジェクトまたは余白の右クリックで選択全体の共通メニュー
            // （グループ化など）を表示する。未選択のオブジェクト上では、
            // そのオブジェクトのメニューを優先する。
            PdfAnnotationObject hit = hitTest.hitTest(
                    hitTestCandidates(), page, toDisplay(e));
            if (tool == ToolType.SELECT || tool == ToolType.LASSO) {
                List<PdfAnnotationObject> selected = selectionOnPage();
                if (selected.size() > 1
                        && (hit == null || selected.contains(hit))) {
                    showSelectionContextMenu(selected, pageNode, e);
                    return;
                }
            }
            // 改修: バウンディングボックス内の右クリック → その annotation の
            // 編集メニュー（showContextMenu で選択とメニュー表示を行う）
            AnnotationNode node = hit == null ? null : nodes.get(hit);
            if (hit != null && node != null) {
                showContextMenu(hit, node, e);
            }
            return;
        }
        PdfSelection selection = textSelection.getSelection();
        if (selection == null || selection.isEmpty()
                || selection.getPageIndex() != page.getPageIndex()) {
            return;
        }
        if (!containsWithMargin(selection.getBounds(), toDisplay(e))) {
            textSelection.clear();
            return;
        }
        showTextSelectionMenu(e.getScreenX(), e.getScreenY());
        e.consume();
    }

    /** Text Select の選択範囲コンテキストメニューを表示する
     * （右クリックと、2秒以上そのまま押さえて離した場合の共通処理・改修）。 */
    private void showTextSelectionMenu(double screenX, double screenY) {
        PdfSelection selection = textSelection.getSelection();
        if (selection == null || selection.isEmpty()
                || selection.getPageIndex() != page.getPageIndex()) {
            return;
        }
        ContextMenu menu = ContextMenuBuilder.buildSelection(selection, page,
                annotations, tools,
                this::addLinterWordAndRefresh,
                members -> {
                    // 作成後は選択ツールへ戻し、グループを選択して移動できるようにする
                    tools.setSelectedTool(ToolType.SELECT);
                    textSelection.clear();
                    annotations.select(members.get(0), page);
                });
        if (menu != null) {
            ContextMenuTracker.show(menu, pageNode, screenX, screenY);
        }
    }

    /**
     * テキスト選択メニューからリンタワードを追加し、リンタ検索ON中は
     * 追加したワードが即座に検索対象になるよう再検索する（改修）。
     */
    private void addLinterWordAndRefresh(String word) {
        MainViewModel mainVm = owner.getMainVm();
        mainVm.addLinterWord(word);
        SearchViewModel search = mainVm.getSearch();
        if (search.isLinterOn()) {
            search.lint(mainVm.getLinterWords());
        }
    }

    // ----------------------------------------------------------- coordinates

    private Point2D toDisplay(MouseEvent e) {
        return toDisplay(e.getSceneX(), e.getSceneY());
    }

    private Point2D toDisplay(ContextMenuEvent e) {
        return toDisplay(e.getSceneX(), e.getSceneY());
    }

    private Point2D toDisplay(double sceneX, double sceneY) {
        Point2D local = pageNode.sceneToLocal(sceneX, sceneY);
        double zoom = owner.getState().getZoom();
        return new Point2D(local.getX() / zoom, local.getY() / zoom);
    }

    private Point2D toUser(Point2D display) {
        return PageCoordinateMapper.toUser(display.getX(), display.getY(), page);
    }

    // ------------------------------------------------ select tool long press

    /**
     * Selectツールの長押し開始（改修: 長押しを右クリック相当にする）。
     * 押した位置の annotation を対象として記録する。対象外なら何もしない。
     */
    private void beginSelectHold(PdfAnnotationObject model, AnnotationNode node, MouseEvent e) {
        selectHoldModel = null;
        if (node == null
                || tools.getSelectedTool() != ToolType.SELECT
                || e.getButton() != MouseButton.PRIMARY
                || e.isControlDown() || e.isShiftDown()) {
            return;
        }
        selectHoldModel = model;
        selectHoldNode = node;
        selectHoldScreenX = e.getScreenX();
        selectHoldScreenY = e.getScreenY();
        selectHoldStartNanos = System.nanoTime();
        selectHoldMoved = false;
    }

    /** 長押し判定を破棄する。 */
    private void cancelSelectHold() {
        selectHoldModel = null;
        selectHoldNode = null;
        selectHoldMoved = false;
    }

    /** 長押し中に移動した場合、右クリック相当にしない。 */
    private void markSelectHoldMoved(MouseEvent e) {
        if (selectHoldModel == null || selectHoldMoved) {
            return;
        }
        double dx = e.getScreenX() - selectHoldScreenX;
        double dy = e.getScreenY() - selectHoldScreenY;
        if (Math.hypot(dx, dy) > SELECT_HOLD_MOVE_TOLERANCE) {
            selectHoldMoved = true;
        }
    }

    /**
     * マウスを離した時点で長押しが成立していれば、右クリックと同じ編集メニューを
     * 表示する（改修）。表示した場合は true を返す。
     */
    private boolean finishSelectHold() {
        PdfAnnotationObject model = selectHoldModel;
        AnnotationNode node = selectHoldNode;
        boolean moved = selectHoldMoved;
        long elapsedNanos = System.nanoTime() - selectHoldStartNanos;
        double screenX = selectHoldScreenX;
        double screenY = selectHoldScreenY;
        cancelSelectHold();
        if (model == null || node == null || moved
                || elapsedNanos < SELECT_HOLD_MENU_MS * 1_000_000
                || tools.getSelectedTool() != ToolType.SELECT
                || !page.getAnnotations().contains(model)) {
            return false;
        }
        // 許容内の微小な移動がライブ適用されている場合は、Undo整合のため確定しておく
        if (!moveTargets.isEmpty()) {
            annotations.commitMove(moveTargets, totalUserDx, totalUserDy);
            moveTargets = List.of();
        }
        showContextMenu(model, node, screenX, screenY);
        return true;
    }

    // ---------------------------------------------------------- page mouse

    private void handlePagePressed(MouseEvent e) {
        endMoveVisuals();
        // 右クリックの Ctrl 規則判定用に記録（ContextMenuEvent は修飾キーを持たない）
        lastMouseCtrlDown = e.isControlDown();
        cancelSelectHold();
        owner.hideCommentPopup();
        // 改修: テキストメモ入力中に入力範囲外をクリックした場合は、そのクリックで
        // 入力を確定してオブジェクト選択も解除する（新規作成・選択には使わない）。
        // requestFocusForViewer でエディタからフォーカスが外れ commitEdit が走る。
        if (anyMemoEditing()) {
            owner.requestFocusForViewer();
            annotations.select(null, null);
            e.consume();
            return;
        }
        // 改修: テキストメモ選択中に他のツールを使ったら、テキストメモの選択を解除する。
        // ただし投げ縄ツールで選択矩形内のドラッグ移動を始める場合は、選択全体
        // （テキストメモを含む）をそのまま移動できるよう解除しない。
        boolean lassoAdditive = tools.getSelectedTool() == ToolType.LASSO
                && e.isShiftDown();
        boolean lassoMoveStart = tools.getSelectedTool() == ToolType.LASSO
                && e.getButton() == MouseButton.PRIMARY && !lassoAdditive
                && hitMoveableSelected(toDisplay(e)) != null;
        // 改修: テキストツールでは、選択中のテキストメモを選択矩形のドラッグで
        // 移動できるよう選択を維持する（選択解除は TEXT_MEMO 分岐で判定する）。
        boolean textMemoTool = tools.getSelectedTool() == ToolType.TEXT_MEMO;
        // 右クリックはコンテキストメニュー用なので、選択（特に投げ縄で選んだ
        // テキストメモ）を解除しない。左クリック時のみ従来どおり解除する。
        if (e.getButton() == MouseButton.PRIMARY
                && tools.getSelectedTool() != ToolType.SELECT && !textMemoTool
                && !lassoMoveStart && !lassoAdditive) {
            annotations.deselectTextMemos();
        }
        owner.requestFocusForViewer();
        moveTargets = List.of();
        createStart = null;
        currentStroke = null;
        textSelecting = false;
        lassoing = false;
        lassoPoints.clear();
        // 右クリックはコンテキストメニュー用。ここでツール操作（特に Text Select の
        // beginDrag）を実行すると選択がクリアされ、CONTEXT_MENU_REQUESTED が
        // 発火した時点で選択が空になりメニューが出なくなるため、何もしない。
        if (e.getButton() != MouseButton.PRIMARY) {
            return;
        }
        // ページ上を左クリックしたら参照・AI校正レイヤの選択を解除する（改修）
        owner.getMainVm().clearOverlaySelections();
        Point2D display = toDisplay(e);
        switch (tools.getSelectedTool()) {
            case SELECT -> {
                // 改修: Shift+クリックは選択の追加／解除。何もない場所では
                // 選択を解除せず維持する（複数選択を組み立てやすくする）。
                if (e.isShiftDown()) {
                    PdfAnnotationObject shiftHit = hitTest.hitTest(
                            hitTestCandidates(), page, display);
                    if (e.getClickCount() == 1 && shiftHit != null) {
                        annotations.toggleSelection(shiftHit, page);
                        if (annotations.isSelected(shiftHit) && isMoveable(shiftHit)) {
                            // 追加後は選択全体をドラッグで移動できるようにする
                            moveTargets = List.copyOf(annotations.getSelection());
                            lastDisplay = display;
                            totalUserDx = 0;
                            totalUserDy = 0;
                            dragMoved = false;
                        }
                    }
                    e.consume();
                    return;
                }
                // 改修: 複数選択中は、選択されたオブジェクトの矩形内を押したら
                // 選択を変えずに選択全体のドラッグ移動を開始する
                // （当たり判定は選択されたオブジェクトの矩形。直線や手書きなど
                // 実形状が細いオブジェクトでも矩形内で掴める）。
                if (!e.isControlDown() && selectionOnPage().size() > 1
                        && hitSelectedMoveableRect(display) != null) {
                    beginSelectionMove(display);
                    e.consume();
                    return;
                }
                // 改修: 対象オブジェクトのバウンディングボックス内をクリックしたら
                // その annotation を選択する（アノテーションそのものをクリックした
                // 場合は先にノード側の pressed で選択されるため、ここはバウンディング
                // ボックス内だが実体のない場所をクリックした場合）。ドラッグで
                // 移動もできる。Ctrl押下中はバウンディングボックスによる選択は
                // 行わず、アノテーションそのものをクリックしたときのみ選択される。
                PdfAnnotationObject hit = e.isControlDown() ? null
                        : hitTest.hitTest(hitTestCandidates(), page, display);
                if (hit == null) {
                    annotations.select(null, null);
                } else {
                    annotations.select(hit, page);
                    if (isMoveable(hit)) {
                        // グループメンバーは全メンバーを一緒に移動する（仕様17）
                        moveTargets = List.copyOf(annotations.getSelection());
                        lastDisplay = display;
                        totalUserDx = 0;
                        totalUserDy = 0;
                        dragMoved = false;
                    }
                    // 改修: 長押しは右クリック相当（この位置の annotation のメニュー）
                    beginSelectHold(hit, nodes.get(hit), e);
                }
            }
            case LASSO -> {
                // 改修: Shift 押下時は、既存の選択を保持したまま投げ縄で追加選択する。
                if (lassoAdditive) {
                    beginLasso(display, true);
                    break;
                }
                // 改修: 選択済みオブジェクトの矩形範囲内で押した場合は、投げ縄を
                // 開始せず選択全体のドラッグ移動にする（複数選択もまとめて移動）。
                // 未選択オブジェクト・余白からは従来どおり投げ縄を開始する。
                PdfAnnotationObject hit = hitMoveableSelected(display);
                if (hit != null && isMoveable(hit)) {
                    moveTargets = List.copyOf(annotations.getSelection());
                    lastDisplay = display;
                    totalUserDx = 0;
                    totalUserDy = 0;
                    dragMoved = false;
                } else {
                    beginLasso(display, false);
                }
            }
            case COMMENT -> {
                // 改修: 生成済みコメントが選択されている状態で何もない場所を
                // クリックした場合は、新たなコメントを生成せず選択解除だけを行う。
                // 解除後（非選択時）は通常どおり新規コメントを生成できる。
                if (!deselectSelectedComment()) {
                    createComment(display);
                }
            }
            case PEN_1, PEN_2, PEN_3 -> beginPen(display);
            case IMAGE -> {
                // 改修: 生成済み画像が選択されている状態では、新規画像を生成せず
                // 選択解除だけを行う（解除後のクリックで新しい画像を生成できる）。
                if (!deselectSelectedImage()) {
                    placeImage(display);
                }
            }
            case TEXT_SELECT -> {
                // ドラッグ選択 / ダブルクリック=単語 / トリプルクリック=行 / Shift選択（仕様10）
                if (e.getClickCount() >= 3) {
                    textSelection.selectLineAt(page, display);
                } else if (e.getClickCount() == 2) {
                    textSelection.selectWordAt(page, display);
                } else if (e.isShiftDown()) {
                    textSelection.extendTo(page, display);
                } else {
                    textSelection.beginDrag(page, display);
                    textSelecting = true;
                    textSelectLastMoveNanos = System.nanoTime();
                }
            }
            case TEXT_MEMO -> {
                // 改修: 選択中のテキストメモの選択矩形内を押したら、新規作成せずに
                // 選択全体のドラッグ移動を開始する。選択矩形の外を押した場合は
                // 新規作成せず選択解除だけを行う（解除後のクリックで新規作成できる）。
                PdfAnnotationObject hit = e.isControlDown() ? null : hitSelected(display);
                if (hit instanceof TextMemoAnnotation) {
                    if (isMoveable(hit)) {
                        moveTargets = List.copyOf(annotations.getSelection());
                        lastDisplay = display;
                        totalUserDx = 0;
                        totalUserDy = 0;
                        dragMoved = false;
                    }
                } else if (hasSelectedTextMemo()) {
                    annotations.select(null, null);
                } else {
                    createStart = display;
                }
            }
            case LINE, ARROW -> {
                // 改修: 直線・矢印ツールは描画動作を優先する。バウンディングボックスの
                // 当たり判定は選択済みのオブジェクトに対してだけ行い、掴んで移動できる。
                // 未選択オブジェクト上のクリックでは選択せず、そのまま描画を開始する。
                // Ctrl押下中は判定を行わない。
                PdfAnnotationObject hit = e.isControlDown() ? null : hitSelected(display);
                if (hit == null) {
                    annotations.select(null, null);
                    createStart = display;
                } else if (isMoveable(hit)) {
                    // 選択の全メンバー（グループ含む）を一緒に移動する
                    moveTargets = List.copyOf(annotations.getSelection());
                    lastDisplay = display;
                    totalUserDx = 0;
                    totalUserDy = 0;
                    dragMoved = false;
                }
            }
            default -> createStart = display;
        }
        // 改修: 四角・円・直線・矢印ツール選択中、何もないところをクリックしたら選択を解除する。
        // （ドラッグした場合は createStart に基づく作成プレビューがそのまま続行される。
        //   プレス時点で解除するため、選択ハンドルが残って操作できなくなることを防ぐ）
        if (isShapeCreateToolWithMove() && e.getButton() == MouseButton.PRIMARY) {
            annotations.select(null, null);
        }
        e.consume();
    }

    private void handlePageDragged(MouseEvent e) {
        markSelectHoldMoved(e);
        if (currentStroke != null) {
            addPenPoint(toDisplay(e));
            e.consume();
            return;
        }
        if (textSelecting) {
            textSelection.dragTo(page, toDisplay(e));
            // 改修: 位置を変えたら「そのまま押さえ続けた時間」をリセットする
            textSelectLastMoveNanos = System.nanoTime();
            e.consume();
            return;
        }
        if (lassoing) {
            addLassoPoint(toDisplay(e));
            e.consume();
            return;
        }
        // 改修: バウンディングボックス内クリックで選択した annotation の
        // ページ起点ドラッグ移動（ノード起点の移動は dragged で扱う）
        if (!moveTargets.isEmpty()) {
            beginMoveVisuals();
            Point2D now = toDisplay(e);
            Point2D nowUser = toUser(now);
            Point2D lastUser = toUser(lastDisplay);
            double dx = nowUser.getX() - lastUser.getX();
            double dy = nowUser.getY() - lastUser.getY();
            if (dx != 0 || dy != 0) {
                annotations.translateDirect(moveTargets, dx, dy);
                totalUserDx += dx;
                totalUserDy += dy;
                dragMoved = true;
            }
            lastDisplay = now;
            e.consume();
            return;
        }
        if (createStart == null) {
            return;
        }
        updateCreatePreview(toDisplay(e));
        e.consume();
    }

    private void handlePageReleased(MouseEvent e) {
        endMoveVisuals();
        // 改修: 長押しなら右クリック相当のメニューを表示し、通常の確定処理は行わない
        if (finishSelectHold()) {
            moveTargets = List.of();
            e.consume();
            return;
        }
        if (currentStroke != null) {
            finishPen();
            e.consume();
            return;
        }
        if (textSelecting) {
            textSelecting = false;
            // 改修: 2秒以上そのままの位置で押さえ続けてから離した場合、
            // 右クリック相当として選択範囲のコンテキストメニューを表示する
            if (System.nanoTime() - textSelectLastMoveNanos
                    >= TEXT_SELECT_HOLD_MENU_MS * 1_000_000) {
                showTextSelectionMenu(e.getScreenX(), e.getScreenY());
            }
            e.consume();
            return;
        }
        if (lassoing) {
            // 改修: Ctrl 押下中の投げ縄は外接矩形ではなくオブジェクトの実形状で判定する
            finishLasso(e.isControlDown());
            e.consume();
            return;
        }
        // 改修: バウンディングボックス内クリックで選択した annotation の移動確定
        // （1 Undo として登録。ノード起点の移動は released で確定する）
        if (!moveTargets.isEmpty()) {
            List<PdfAnnotationObject> targets = moveTargets;
            if (moveToPageUnderCursor(e, targets)) {
                e.consume();
                return;
            }
            moveTargets = List.of();
            annotations.commitMove(targets, totalUserDx, totalUserDy);
            e.consume();
            return;
        }
        if (createStart == null) {
            return;
        }
        Point2D end = toDisplay(e);
        finishCreation(createStart, end);
        createStart = null;

        createPreview.setVisible(false);
        highlightPreview.setVisible(false);
        linePreview.setVisible(false);
        e.consume();
    }

    // ------------------------------------------------------------ create preview

    private void updateCreatePreview(Point2D current) {
        ToolType tool = tools.getSelectedTool();
        highlightPreview.setVisible(false);
        if (tool == ToolType.LINE || tool == ToolType.ARROW) {
            PenSettings shape = tools.getShape(tool.shapeIndex());
            linePreview.setStartX(createStart.getX());
            linePreview.setStartY(createStart.getY());
            linePreview.setEndX(current.getX());
            linePreview.setEndY(current.getY());
            linePreview.setStroke(shape.getColor());
            linePreview.setStrokeWidth(Math.max(0.5, shape.getStrokeWidth()));
            linePreview.setVisible(true);
            return;
        }
        if (tool.isHighlightTool()) {
            // マーカー型: ドラッグがなぞったテキスト行を行矩形群でプレビュー
            List<Rectangle2D> quads = markerQuads(createStart, current);
            if (!quads.isEmpty()) {
                Color color = tools.getHighlightColor();
                Color fill = Color.color(color.getRed(), color.getGreen(), color.getBlue());
                highlightPreview.getChildren().clear();
                for (Rectangle2D q : quads) {
                    Rectangle rect = new Rectangle(q.getMinX(), q.getMinY(),
                            q.getWidth(), q.getHeight());
                    rect.getStyleClass().add("create-preview-highlight");
                    rect.setFill(fill);
                    highlightPreview.getChildren().add(rect);
                }
                highlightPreview.setOpacity(color.getOpacity());
                highlightPreview.setVisible(true);
                return;
            }
            // テキストのない領域は矩形にフォールバック（スキャンPDF等）
        }
        Rectangle2D rect = rectBetween(createStart, current);
        createPreview.setX(rect.getMinX());
        createPreview.setY(rect.getMinY());
        createPreview.setWidth(rect.getWidth());
        createPreview.setHeight(rect.getHeight());
        createPreview.getStyleClass().setAll("create-preview", switch (tool) {
            case TEXT_MEMO -> "create-preview-memo";
            case HIGHLIGHT_1, HIGHLIGHT_2, HIGHLIGHT_3 -> "create-preview-highlight";
            default -> "create-preview-shape";
        });
        // 改修: ハイライトのプレビューは確定後と同じ Multiply 合成にする
        createPreview.setBlendMode(tool.isHighlightTool()
                ? BlendMode.MULTIPLY : BlendMode.SRC_OVER);
        createPreview.setVisible(true);
    }

    /** マーカー型ハイライト: ドラッグ範囲（表示空間）→ なぞったテキスト行の矩形群（表示空間）。 */
    private List<Rectangle2D> markerQuads(Point2D start, Point2D end) {
        return MarkerHighlightService.computeQuads(
                owner.getMainVm().getTextExtractor().getGlyphs(page), start, end);
    }

    private void finishCreation(Point2D start, Point2D end) {
        Rectangle2D displayRect = rectBetween(start, end);
        switch (tools.getSelectedTool()) {
            case TEXT_MEMO -> {
                if (displayRect.getWidth() < 8 || displayRect.getHeight() < 8) {
                    // クリックのみ → 既定サイズのメモ
                    displayRect = new Rectangle2D(start.getX(), start.getY(), 120, 40);
                }
                createTextMemo(displayRect);
            }
            case HIGHLIGHT_1, HIGHLIGHT_2, HIGHLIGHT_3 -> {
                // マーカー型: ドラッグがなぞったテキスト行を行矩形群でハイライト
                List<Rectangle2D> quads = markerQuads(start, end);
                if (!quads.isEmpty()) {
                    List<Rectangle2D> userQuads = new ArrayList<>(quads.size());
                    for (Rectangle2D q : quads) {
                        userQuads.add(PageCoordinateMapper.rectToUser(q, page));
                    }
                    annotations.addHighlight(page,
                            new HighlightAnnotation(userQuads, tools.getHighlightColor()));
                    return;
                }
                // テキストのない領域は矩形にフォールバック（スキャンPDF等）
                Rectangle2D fallbackRect = rectBetween(start, end);
                if (fallbackRect.getWidth() < 4 || fallbackRect.getHeight() < 4) {
                    return;
                }
                Rectangle2D userRect = PageCoordinateMapper.rectToUser(fallbackRect, page);
                annotations.addHighlight(page,
                        new HighlightAnnotation(List.of(userRect), tools.getHighlightColor()));
            }
            case SQUARE -> {
                if (displayRect.getWidth() < 8 || displayRect.getHeight() < 8) {
                    return;
                }
                PenSettings shape = tools.getShape(tools.getSelectedTool().shapeIndex());
                Rectangle2D userRect = PageCoordinateMapper.rectToUser(displayRect, page);
                annotations.addShape(page, new SquareAnnotation(
                        userRect, shape.getColor(), (float) shape.getStrokeWidth()));
            }
            case CIRCLE -> {
                if (displayRect.getWidth() < 8 || displayRect.getHeight() < 8) {
                    return;
                }
                PenSettings shape = tools.getShape(tools.getSelectedTool().shapeIndex());
                Rectangle2D userRect = PageCoordinateMapper.rectToUser(displayRect, page);
                annotations.addShape(page, new CircleAnnotation(
                        userRect, shape.getColor(), (float) shape.getStrokeWidth()));
            }
            case LINE -> createLine(start, end, LineEnding.NONE, LineEnding.NONE);
            case ARROW -> {
                PenSettings arrow = tools.getShape(tools.getSelectedTool().shapeIndex());
                createLine(start, end, arrow.getStartEnding(), arrow.getEndEnding());
            }
            default -> {
            }
        }
    }

    private void createLine(Point2D start, Point2D end,
            LineEnding startEnding, LineEnding endEnding) {
        if (start.distance(end) < 3) {
            return;
        }
        PenSettings shape = tools.getShape(tools.getSelectedTool().shapeIndex());
        LineAnnotation line = new LineAnnotation(toUser(start), toUser(end),
                shape.getColor(), (float) shape.getStrokeWidth(),
                startEnding, endEnding);
        annotations.addShape(page, line);
    }

    // ---------------------------------------------------------------- pen

    /** ペンの描画開始（仕様11: 筆圧は0.5固定で記録）。選択されたペンの色・線幅を使う。 */
    private void beginPen(Point2D display) {
        currentPen = tools.getPen(tools.getSelectedTool().penIndex());
        currentStroke = new InkStroke();
        penPreview.getElements().clear();
        penPreview.setStroke(currentPen.getColor());
        penPreview.setStrokeWidth(Math.max(0.5, currentPen.getStrokeWidth()));
        penPreview.setOpacity(currentPen.getOpacity());
        penPreview.setVisible(true);
        addPenPoint(display);
    }

    private void addPenPoint(Point2D display) {
        Point2D user = toUser(display);
        List<InkPoint> points = currentStroke.getPoints();
        if (!points.isEmpty()) {
            InkPoint last = points.get(points.size() - 1);
            // 近すぎる点は間引く（保存サイズ・描画負荷の抑制）
            if (Math.hypot(user.getX() - last.getX(), user.getY() - last.getY()) < 0.5) {
                return;
            }
        }
        currentStroke.addPoint(new InkPoint(user.getX(), user.getY(), 0.5));
        if (points.size() == 1) {
            penPreview.getElements().add(new MoveTo(display.getX(), display.getY()));
        } else {
            penPreview.getElements().add(new LineTo(display.getX(), display.getY()));
        }
    }

    /** ペンの描画確定。1ストローク = 1 annotation = 1 undo。直線補正を適用する。 */
    private void finishPen() {
        penPreview.setVisible(false);
        InkStroke stroke = currentStroke;
        PenSettings pen = currentPen;
        currentStroke = null;
        currentPen = null;
        if (stroke == null || pen == null || stroke.getPoints().isEmpty()) {
            return;
        }
        stroke = InkStrokeSmoother.smooth(stroke);
        InkAnnotation ink = new InkAnnotation(
                pen.getColor(), (float) pen.getStrokeWidth(), pen.getOpacity());
        ink.addStroke(stroke);
        annotations.addInk(page, ink);
    }

    // ---------------------------------------------------------------- image

    /** 画像注釈の配置（仕様22: PNG/JPEG。ドラッグ移動で位置調整できる）。 */
    private void placeImage(Point2D display) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("画像ファイルを選択");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                "画像ファイル", "*.png", "*.jpg", "*.jpeg"));
        File file = chooser.showOpenDialog(pageNode.getScene() == null
                ? null : pageNode.getScene().getWindow());
        if (file == null) {
            return;
        }
        Image image;
        try {
            image = new Image(file.toURI().toString());
        } catch (RuntimeException ex) {
            return;
        }
        if (image.isError() || image.getWidth() <= 0 || image.getHeight() <= 0) {
            return;
        }
        String format = file.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".png")
                ? "png" : "jpeg";
        // 自然サイズ（96dpi前提 → pt換算）、大きすぎる場合はページの40%まで縮小
        double w = image.getWidth() * 72.0 / 96.0;
        double h = image.getHeight() * 72.0 / 96.0;
        double maxW = page.getDisplayWidth() * 0.4;
        double maxH = page.getDisplayHeight() * 0.4;
        double scale = Math.min(1, Math.min(maxW / w, maxH / h));
        w *= scale;
        h *= scale;
        // クリック位置を中心に配置し、ページ内に収める
        double x = Math.max(0, Math.min(display.getX() - w / 2,
                page.getDisplayWidth() - w));
        double y = Math.max(0, Math.min(display.getY() - h / 2,
                page.getDisplayHeight() - h));
        Rectangle2D userRect = PageCoordinateMapper.rectToUser(
                new Rectangle2D(x, y, w, h), page);
        annotations.addImage(page, new ImageAnnotation(image, format, userRect));
        // 改修: 画像の配置後も画像ツールを選択したままにする（自動でツールを切り替えない）
    }

    // ---------------------------------------------------------- annotation add

    private void createComment(Point2D display) {
        Point2D user = toUser(display);
        double size = CommentAnnotation.ICON_SIZE;
        Rectangle2D iconBounds = new Rectangle2D(
                user.getX() - size / 2, user.getY() - size / 2, size, size);
        // 改修: コメントツールの設定（既定色・アイコン種別）を新規コメントへ適用する
        CommentSettings commentSettings = tools.getComment();
        CommentAnnotation comment = new CommentAnnotation(iconBounds, "",
                tools.getAuthor(), LocalDateTime.now(), CommentStatus.OPEN,
                commentSettings.getColor(), commentSettings.getIcon());
        annotations.addComment(page, comment);
        AnnotationNode node = nodes.get(comment);
        if (node != null) {
            owner.showCommentPopup(comment, node);
        }
    }

    /**
     * コメントツール: コメント生成直後の「何もない場所のクリック」で選択だけを
     * 解除する（改修）。選択にコメントが含まれていれば解除して true を返す
     * （呼び出し元は新規コメントを生成しない）。コメント未選択時は false を返す
     * （呼び出し元は新規コメントを生成してよい）。
     */
    private boolean deselectSelectedComment() {
        for (PdfAnnotationObject selected : annotations.getSelection()) {
            if (selected instanceof CommentAnnotation) {
                annotations.select(null, null);
                return true;
            }
        }
        return false;
    }

    /** 選択中の画像を選択解除する（画像ツール・改修）。解除したら true。 */
    private boolean deselectSelectedImage() {
        for (PdfAnnotationObject selected : annotations.getSelection()) {
            if (selected instanceof ImageAnnotation) {
                annotations.select(null, null);
                return true;
            }
        }
        return false;
    }

    /** 選択中にテキストメモが含まれるか（テキストツールの選択解除判定・改修）。 */
    private boolean hasSelectedTextMemo() {
        for (PdfAnnotationObject selected : annotations.getSelection()) {
            if (selected instanceof TextMemoAnnotation) {
                return true;
            }
        }
        return false;
    }

    private void createTextMemo(Rectangle2D displayRect) {
        Rectangle2D userRect = PageCoordinateMapper.rectToUser(displayRect, page);
        // 改修: テキスト設定ダイアログで指定したフォント・サイズ・行間を使う
        TextMemoAnnotation memo = new TextMemoAnnotation(userRect, "", tools.getColor(),
                tools.getMemoFontFamily(), (float) tools.getMemoFontSize(),
                tools.getMemoLineSpacing());
        // 改修: 編集確定までは Undo 履歴へ登録せず、未入力のまま ESC で
        // 取り消された場合に空のテキストボックスを残さない
        annotations.beginTextMemo(page, memo);
        AnnotationNode node = nodes.get(memo);
        if (node instanceof TextMemoNode memoNode) {
            memoNode.startEdit(annotations, true, tools);
        }
    }

    // ----------------------------------------------------------- node mouse

    /** 作成ツール・Text Select 系のドラッグが進行中か（ノード上で始まってもページ操作として扱う）。 */
    private boolean pageLevelDragActive() {
        return createStart != null || currentStroke != null
                || textSelecting || lassoing;
    }

    // ---------------------------------------------------------------- lasso

    /** 投げ縄選択の開始（改修: 自由曲線で囲んだ annotation をまとめて選択）。 */
    private void beginLasso(Point2D display, boolean additive) {
        lassoAdditive = additive;
        lassoBaseSelection = additive
                ? List.copyOf(annotations.getSelection()) : List.of();
        lassoing = true;
        lassoPoints.add(display);
        lassoPreview.getElements().clear();
        lassoPreview.getElements().add(new MoveTo(display.getX(), display.getY()));
        lassoPreview.setVisible(true);
        // 通常の投げ縄は新しい操作の開始時に既存の選択を解除する。
        // Shift 押下時は既存の選択を保持したまま追加選択する（改修）。
        if (!additive) {
            annotations.select(null, null);
        }
    }

    /** 投げ縄の頂点を追加してプレビューを更新（近すぎる点は間引く）。 */
    private void addLassoPoint(Point2D display) {
        Point2D last = lassoPoints.get(lassoPoints.size() - 1);
        if (display.distance(last) < 2) {
            return;
        }
        lassoPoints.add(display);
        lassoPreview.getElements().add(new LineTo(display.getX(), display.getY()));
    }

    /**
     * 投げ縄の確定: 閉領域が触れた annotation を全て選択する。
     *
     * @param objectGeometry true のとき外接矩形ではなくオブジェクト自身の形状で
     *        判定する（Ctrl 押下中の投げ縄・改修）
     */
    private void finishLasso(boolean objectGeometry) {
        lassoPreview.setVisible(false);
        List<Point2D> polygon = List.copyOf(lassoPoints);
        lassoPoints.clear();
        lassoing = false;
        List<PdfAnnotationObject> hits = hitTest.lassoHits(
                hitTestCandidates(), page, polygon, objectGeometry);
        if (lassoAdditive) {
            // 改修: Shift 押下時は既存の選択と投げ縄で新たに触れたものを合わせる
            annotations.selectMultiple(
                    unionSelection(lassoBaseSelection, hits), page);
        } else {
            annotations.selectMultiple(hits, page);
        }
        lassoAdditive = false;
        lassoBaseSelection = List.of();
    }

    /** 投げ縄の追加選択で、既存選択と新しいヒットを重複なくまとめる（改修）。 */
    static List<PdfAnnotationObject> unionSelection(List<PdfAnnotationObject> base,
            List<PdfAnnotationObject> hits) {
        Set<PdfAnnotationObject> union = new LinkedHashSet<>();
        if (base != null) {
            union.addAll(base);
        }
        if (hits != null) {
            union.addAll(hits);
        }
        return new ArrayList<>(union);
    }

    /** 直線・四角・円・矢印ツールか（改修: 選択中 annotation のドラッグ移動・選択解除に対応）。 */
    private boolean isShapeCreateToolWithMove() {
        return tools.getSelectedTool() == ToolType.SQUARE
                || tools.getSelectedTool() == ToolType.CIRCLE
                || tools.getSelectedTool() == ToolType.LINE
                || tools.getSelectedTool() == ToolType.ARROW;
    }

    @Override
    public void pressed(PdfAnnotationObject model, AnnotationNode node, MouseEvent e) {
        endMoveVisuals();
        cancelSelectHold();
        owner.hideCommentPopup();
        // 改修: テキストメモ入力中のクリック（入力範囲外）は、確定＋選択解除として
        // 処理し、選択・作成には使わない
        if (anyMemoEditing()) {
            owner.requestFocusForViewer();
            annotations.select(null, null);
            e.consume();
            return;
        }
        // 改修: 右クリックはコンテキストメニュー用。ここで選択を変更すると
        // Shift+クリックで作った複数選択が崩れ、「グループ化」が出なくなるため、
        // 選択は変更しない（メニュー表示側で必要なら対象を選択する）。
        if (e.getButton() != MouseButton.PRIMARY) {
            return;
        }
        // annotation を左クリックしたら参照・AI校正レイヤの選択を解除する（改修）
        owner.getMainVm().clearOverlaySelections();
        // 改修: テキストメモ選択中に他のツールを使ったら、テキストメモの選択を解除する。
        // ただし投げ縄ツールで選択矩形内のドラッグ移動を始める場合は、選択全体
        // （テキストメモを含む）をそのまま移動できるよう解除しない。
        boolean lassoAdditive = tools.getSelectedTool() == ToolType.LASSO
                && e.isShiftDown();
        boolean lassoMoveStart = tools.getSelectedTool() == ToolType.LASSO
                && e.getButton() == MouseButton.PRIMARY && !lassoAdditive
                && hitMoveableSelected(toDisplay(e)) != null;
        // 改修: テキストツールでは、選択中のテキストメモを選択矩形のドラッグで
        // 移動できるよう選択を維持する（選択解除は TEXT_MEMO 分岐で判定する）。
        boolean textMemoTool = tools.getSelectedTool() == ToolType.TEXT_MEMO;
        if (tools.getSelectedTool() != ToolType.SELECT && !textMemoTool
                && !lassoMoveStart && !lassoAdditive) {
            annotations.deselectTextMemos();
        }
        owner.requestFocusForViewer();
        moveTargets = List.of();
        createStart = null;
        currentStroke = null;
        textSelecting = false;
        lassoing = false;
        lassoPoints.clear();
        if (tools.getSelectedTool() != ToolType.SELECT) {
            // テキストメモ本文も Text Select の対象（仕様10）
            if (tools.getSelectedTool() == ToolType.TEXT_SELECT
                    && model instanceof TextMemoAnnotation memo
                    && !memo.getText().isBlank()) {
                textSelection.selectMemo(page, memo);
                e.consume();
                return;
            }
            // 改修: コメントツールでコメントアイコンを押した場合は、新規コメントを
            // 生成せず、そのコメントを選択してドラッグ移動できるようにする
            // （生成直後のコメントをそのまま掴んで位置調整できる）。
            if (tools.getSelectedTool() == ToolType.COMMENT
                    && model instanceof CommentAnnotation
                    && e.getButton() == MouseButton.PRIMARY) {
                annotations.select(model, page);
                if (isMoveable(model)) {
                    // グループメンバーは全メンバーを一緒に移動する（仕様17）
                    moveTargets = List.copyOf(annotations.getSelection());
                    lastDisplay = toDisplay(e);
                    totalUserDx = 0;
                    totalUserDy = 0;
                    dragMoved = false;
                }
                e.consume();
                return;
            }
            // 改修: 画像ツール選択中でも、選択中の画像はドラッグで移動できる
            // （生成直後の画像をそのまま位置調整できる）。
            if (tools.getSelectedTool() == ToolType.IMAGE
                    && model instanceof ImageAnnotation
                    && e.getButton() == MouseButton.PRIMARY
                    && annotations.isSelected(model) && isMoveable(model)) {
                moveTargets = List.copyOf(annotations.getSelection());
                lastDisplay = toDisplay(e);
                totalUserDx = 0;
                totalUserDy = 0;
                dragMoved = false;
                e.consume();
                return;
            }
            // 改修: テキストツール選択中でも、選択中のテキストメモは選択矩形の
            // ドラッグで移動できる（生成直後の位置調整）。
            if (tools.getSelectedTool() == ToolType.TEXT_MEMO
                    && model instanceof TextMemoAnnotation
                    && e.getButton() == MouseButton.PRIMARY
                    && annotations.isSelected(model) && isMoveable(model)) {
                moveTargets = List.copyOf(annotations.getSelection());
                lastDisplay = toDisplay(e);
                totalUserDx = 0;
                totalUserDy = 0;
                dragMoved = false;
                e.consume();
                return;
            }
            // 改修: 投げ縄ツールでは、選択済みの移動可能なオブジェクトの
            // 矩形範囲内を押したら、ノードの実形状に関係なく選択全体の移動を開始する
            if (tools.getSelectedTool() == ToolType.LASSO
                    && e.getButton() == MouseButton.PRIMARY && !lassoAdditive) {
                PdfAnnotationObject rectHit = hitMoveableSelected(toDisplay(e));
                if (rectHit != null) {
                    moveTargets = List.copyOf(annotations.getSelection());
                    lastDisplay = toDisplay(e);
                    totalUserDx = 0;
                    totalUserDy = 0;
                    dragMoved = false;
                    e.consume();
                    return;
                }
            }
            // 改修: 四角・円・直線・矢印ツール選択中は、選択中の annotation をドラッグで
            // 移動できる（Selectツールと同じ移動操作）。右クリックは除く。
            if (isShapeCreateToolWithMove() && e.getButton() == MouseButton.PRIMARY
                    && annotations.isSelected(model) && isMoveable(model)) {
                // グループメンバーは全メンバーを一緒に移動する（仕様17: グループ単位）
                moveTargets = List.copyOf(annotations.getSelection());
                lastDisplay = toDisplay(e);
                totalUserDx = 0;
                totalUserDy = 0;
                dragMoved = false;
                e.consume();
                return;
            }
            // 作成・テキスト選択ツールでは既存ノード上でもページ操作を行う
            handlePagePressed(e);
            return;
        }
        // 改修: Ctrl押下中は、アノテーションそのものをクリックしたときのみ選択する。
        // 四角・円の内側（輪郭線以外）はアノテーションそのものではないため、
        // 選択を解除する。
        if (e.isControlDown() && node instanceof ShapeNode shape
                && shape.isInteriorHit(e.getTarget())) {
            annotations.select(null, null);
            e.consume();
            return;
        }
        // 改修: Shift+クリックで選択へ追加／解除する（Selectツール）。
        // 選択済みのオブジェクトをShift+クリックすると選択から外れる。
        if (e.isShiftDown()) {
            // ダブルクリックの2回目で追加→解除が往復しないよう、単クリック時だけトグルする
            if (e.getClickCount() == 1) {
                annotations.toggleSelection(model, page);
                if (annotations.isSelected(model) && isMoveable(model)) {
                    // 追加後は選択全体をドラッグで移動できるようにする
                    moveTargets = List.copyOf(annotations.getSelection());
                    lastDisplay = toDisplay(e);
                    totalUserDx = 0;
                    totalUserDy = 0;
                    dragMoved = false;
                }
            }
            e.consume();
            return;
        }
        // 改修: 複数選択中に選択済みオブジェクトを押した場合は、選択を単体へ
        // 置き換えずに選択全体の移動を開始する（選択矩形のどこを掴んでも
        // まとめてドラッグできる）。
        if (!e.isControlDown() && annotations.isSelected(model)
                && selectionOnPage().size() > 1 && isMoveable(model)) {
            beginSelectionMove(toDisplay(e));
            beginSelectHold(model, node, e);
            e.consume();
            return;
        }
        annotations.select(model, page);
        if (isMoveable(model)) {
            // グループメンバーは全メンバーを一緒に移動する（仕様17: グループ単位）
            moveTargets = List.copyOf(annotations.getSelection());
            lastDisplay = toDisplay(e);
            totalUserDx = 0;
            totalUserDy = 0;
            dragMoved = false;
        }
        // 改修: 長押しは右クリック相当（この annotation のメニュー）
        beginSelectHold(model, node, e);
        e.consume();
    }

    @Override
    public void dragged(PdfAnnotationObject model, AnnotationNode node, MouseEvent e) {
        markSelectHoldMoved(e);
        if (resizingHighlight != null) {
            updateHighlightResize(e);
            e.consume();
            return;
        }
        if (resizingImage != null) {
            updateImageResize(e);
            e.consume();
            return;
        }
        if (resizingInk != null) {
            updateInkResize(e);
            e.consume();
            return;
        }
        if (resizingShape != null) {
            if (resizingShape instanceof LineAnnotation) {
                updateLineResize(e);
            } else {
                updateShapeResize(e);
            }
            e.consume();
            return;
        }
        if (pageLevelDragActive()) {
            // 既存ノード上で開始した作成ドラッグもページ操作と同様に扱う
            handlePageDragged(e);
            return;
        }
        if (!moveTargets.isEmpty()) {
            beginMoveVisuals();
            Point2D now = toDisplay(e);
            Point2D nowUser = toUser(now);
            Point2D lastUser = toUser(lastDisplay);
            double dx = nowUser.getX() - lastUser.getX();
            double dy = nowUser.getY() - lastUser.getY();
            if (dx != 0 || dy != 0) {
                annotations.translateDirect(moveTargets, dx, dy);
                totalUserDx += dx;
                totalUserDy += dy;
                dragMoved = true;
            }
            lastDisplay = now;
            e.consume();
        }
    }

    @Override
    public void released(PdfAnnotationObject model, AnnotationNode node, MouseEvent e) {
        endMoveVisuals();
        // 改修: 長押しなら右クリック相当のメニューを表示し、通常の確定処理は行わない
        if (finishSelectHold()) {
            moveTargets = List.of();
            e.consume();
            return;
        }
        if (resizingHighlight != null) {
            finishHighlightResize();
            e.consume();
            return;
        }
        if (resizingImage != null) {
            finishImageResize();
            e.consume();
            return;
        }
        if (resizingInk != null) {
            finishInkResize();
            e.consume();
            return;
        }
        if (resizingShape != null) {
            finishShapeResize();
            e.consume();
            return;
        }
        if (pageLevelDragActive()) {
            handlePageReleased(e);
            return;
        }
        if (moveTargets.contains(model)) {
            List<PdfAnnotationObject> targets = moveTargets;
            if (moveToPageUnderCursor(e, targets)) {
                e.consume();
                return;
            }
            moveTargets = List.of();
            annotations.commitMove(targets, totalUserDx, totalUserDy);
            if (!dragMoved && e.getButton() == MouseButton.PRIMARY
                    && model instanceof CommentAnnotation comment) {
                // アイコン左クリック → ミニウィンドウ（仕様12）。
                // 右クリックはコンテキストメニューのみ表示し、コメントは開かない。
                owner.showCommentPopup(comment, node);
            }
            e.consume();
        }
    }

    @Override
    public void clicked(PdfAnnotationObject model, AnnotationNode node, MouseEvent e) {
        if (e.getClickCount() == 2 && !e.isShiftDown()
                && tools.getSelectedTool() == ToolType.SELECT
                && model instanceof TextMemoAnnotation
                && node instanceof TextMemoNode memoNode) {
            memoNode.startEdit(annotations);
            e.consume();
        }
    }

    /** リサイズハンドルを押した（改修）。Selectツールと図形ツール（直線・四角・円）
     * 選択時はリサイズを開始し、それ以外のツールでは通常のページ操作へ委譲する。
     * 対象は画像・図形（直線・四角・円）・テキストメモ・ハイライト（長さのみ）。
     * 改修: 投げ縄ツール選択時も、テキストメモのハンドルドラッグで
     * 表示領域（バウンディングボックス）を変更できるようにする。 */
    @Override
    public boolean resizeStarted(PdfAnnotationObject model, AnnotationNode node,
            ResizeHandle handle, MouseEvent e) {
        // リサイズ操作は長押し判定の対象外
        cancelSelectHold();
        ToolType tool = tools.getSelectedTool();
        // 改修: 投げ縄ツール選択時、テキストメモのハンドルだけは
        // リサイズを開始する（他の操作・オブジェクトは投げ縄のまま）
        boolean lassoMemoResize = tool == ToolType.LASSO
                && model instanceof TextMemoAnnotation;
        // 改修: 画像ツール選択中でも、選択中の画像のハンドルでサイズ変更できる
        boolean imageToolResize = tool == ToolType.IMAGE
                && model instanceof ImageAnnotation;
        // 改修: テキストツール選択中でも、選択中のテキストメモのハンドルで
        // サイズ変更できる（選択矩形の内側ドラッグは移動、ハンドルはリサイズ）
        boolean textMemoToolResize = tool == ToolType.TEXT_MEMO
                && model instanceof TextMemoAnnotation;
        if (tool != ToolType.SELECT && tool != ToolType.SQUARE
                && tool != ToolType.CIRCLE && tool != ToolType.LINE
                && !lassoMemoResize && !imageToolResize && !textMemoToolResize) {
            // その他の作成ツールではハンドル上でもページ操作（作成）を行う
            handlePagePressed(e);
            return true;
        }
        if (!(model instanceof ImageAnnotation)
                && !(model instanceof com.ppap2.model.ShapeAnnotation)
                && !(model instanceof TextMemoAnnotation)
                && !(model instanceof HighlightAnnotation)
                && !(model instanceof InkAnnotation)) {
            return false;
        }
        moveTargets = List.of();
        resizeHandle = handle;
        resizeGrabOffset = new Point2D(0, 0);
        if (model instanceof HighlightAnnotation highlight) {
            // 改修: ハイライトは左右端ハンドルで長さ（横方向）のみ変更する
            resizingHighlight = highlight;
            highlightOriginalQuads = highlight.copyQuads();
            resizeStartDisplay = PageCoordinateMapper.rectToDisplay(
                    model.getBounds(), page);
            highlightStartDisplayQuads = new ArrayList<>(highlightOriginalQuads.size());
            for (Rectangle2D q : highlightOriginalQuads) {
                highlightStartDisplayQuads.add(
                        PageCoordinateMapper.rectToDisplay(q, page));
            }
        } else if (model instanceof ImageAnnotation image) {
            resizingImage = image;
            resizeStartDisplay = PageCoordinateMapper.rectToDisplay(
                    model.getBounds(), page);
            resizeOriginalUser = model.getBounds();
        } else if (model instanceof LineAnnotation line) {
            // 直線は端点の移動（矩形ではなく端点を Undo 用に記録する）
            resizingShape = line;
            lineOriginalStart = line.getStart();
            lineOriginalEnd = line.getEnd();
            // 四角・円・突き合わせ・ひし形のハンドルは線端より外側に表示されるため、
            // 押下位置と実際の端点の差を保持し、ドラッグ中も同じ差で追従させる
            boolean grabStart = handle == ResizeHandle.TOP_LEFT;
            Point2D endpoint = grabStart ? line.getStart() : line.getEnd();
            Point2D endpointDisplay = PageCoordinateMapper.toDisplay(
                    endpoint.getX(), endpoint.getY(), page);
            lineResizeOffset = toDisplay(e).subtract(endpointDisplay);
        } else if (model instanceof InkAnnotation ink) {
            // 改修: 手書きはストロークの点列を拡縮する（Undo 用に点列を複製）
            resizingInk = ink;
            resizeStartDisplay = PageCoordinateMapper.rectToDisplay(
                    model.getBounds(), page);
            inkOriginalStrokes = ink.copyStrokes();
            inkOriginalBounds = ink.getBounds();
        } else {
            // 四角・円・テキストメモは bounds のリサイズ（対角アンカー固定）
            resizingShape = model;
            resizeStartDisplay = PageCoordinateMapper.rectToDisplay(
                    model.getBounds(), page);
            resizeOriginalUser = model.getBounds();
            // ハンドルは枠の角より外側に置かれるため、押下位置と角との差を保持し、
            // ドラッグ開始時に枠が跳ばないようにする（改修）
            resizeGrabOffset = handleCornerOffset(e, resizeStartDisplay, handle);
        }
        return true;
    }

    /** ハンドル押下位置と対応する枠の角（表示空間）との差。 */
    private Point2D handleCornerOffset(MouseEvent e, Rectangle2D start,
            ResizeHandle handle) {
        boolean left = handle == ResizeHandle.TOP_LEFT
                || handle == ResizeHandle.BOTTOM_LEFT;
        boolean top = handle == ResizeHandle.TOP_LEFT
                || handle == ResizeHandle.TOP_RIGHT;
        double x = left ? start.getMinX() : start.getMaxX();
        double y = top ? start.getMinY() : start.getMaxY();
        return toDisplay(e).subtract(new Point2D(x, y));
    }

    /** リサイズのドラッグ中: 対角（アンカー）を固定して縦横比を保ち矩形を更新する。 */
    private void updateImageResize(MouseEvent e) {
        if (resizingImage == null || resizeStartDisplay == null) {
            return;
        }
        Point2D mouse = toDisplay(e);
        Rectangle2D start = resizeStartDisplay;
        double w0 = Math.max(1, start.getWidth());
        double h0 = Math.max(1, start.getHeight());
        boolean left = resizeHandle == ResizeHandle.TOP_LEFT
                || resizeHandle == ResizeHandle.BOTTOM_LEFT;
        boolean top = resizeHandle == ResizeHandle.TOP_LEFT
                || resizeHandle == ResizeHandle.TOP_RIGHT;
        // アンカー = ドラッグ中ハンドルの対角
        double ax = left ? start.getMaxX() : start.getMinX();
        double ay = top ? start.getMaxY() : start.getMinY();
        // ドラッグ開始時のハンドル位置
        double hx = left ? start.getMinX() : start.getMaxX();
        double hy = top ? start.getMinY() : start.getMaxY();
        double diagonal = Math.hypot(hx - ax, hy - ay);
        if (diagonal < 1) {
            return;
        }
        // アンカーからの距離で倍率を求める（縦横比は保存）。最小サイズ以下には縮めない
        double factor = Math.hypot(mouse.getX() - ax, mouse.getY() - ay) / diagonal;
        factor = Math.max(factor, MIN_RESIZE_SIZE / Math.min(w0, h0));
        double newW = w0 * factor;
        double newH = h0 * factor;
        Rectangle2D resized = switch (resizeHandle) {
            case TOP_LEFT -> new Rectangle2D(ax - newW, ay - newH, newW, newH);
            case TOP_RIGHT -> new Rectangle2D(ax, ay - newH, newW, newH);
            case BOTTOM_LEFT -> new Rectangle2D(ax - newW, ay, newW, newH);
            case BOTTOM_RIGHT -> new Rectangle2D(ax, ay, newW, newH);
        };
        annotations.resizeDirect(resizingImage,
                PageCoordinateMapper.rectToUser(resized, page));
    }

    /** ハイライトの長さ変更ドラッグ中（改修）。反対側の端を固定し、行矩形群を
     * 横方向に比例拡縮する。縦方向（行の高さ・位置）は変更しない。 */
    private void updateHighlightResize(MouseEvent e) {
        if (resizingHighlight == null || resizeStartDisplay == null
                || highlightStartDisplayQuads == null) {
            return;
        }
        Rectangle2D start = resizeStartDisplay;
        double oldWidth = Math.max(1, start.getWidth());
        boolean leftSide = resizeHandle == ResizeHandle.TOP_LEFT;
        double anchorX = leftSide ? start.getMaxX() : start.getMinX();
        double mouseX = toDisplay(e).getX();
        // 反対側の端を固定し、ドラッグした端までの長さを最小値以上に保つ
        double newWidth = leftSide
                ? Math.max(MIN_RESIZE_SIZE, anchorX - mouseX)
                : Math.max(MIN_RESIZE_SIZE, mouseX - anchorX);
        double scale = newWidth / oldWidth;
        List<Rectangle2D> displayQuads = scaleQuadsHorizontally(
                highlightStartDisplayQuads, anchorX, scale);
        List<Rectangle2D> userQuads = new ArrayList<>(displayQuads.size());
        for (Rectangle2D q : displayQuads) {
            userQuads.add(PageCoordinateMapper.rectToUser(q, page));
        }
        annotations.resizeHighlightDirect(resizingHighlight, userQuads);
    }

    /** 表示空間の行矩形群を anchorX を固定して横方向に拡縮する（改修）。 */
    static List<Rectangle2D> scaleQuadsHorizontally(List<Rectangle2D> displayQuads,
            double anchorX, double scale) {
        List<Rectangle2D> result = new ArrayList<>(displayQuads.size());
        for (Rectangle2D q : displayQuads) {
            double x0 = anchorX + (q.getMinX() - anchorX) * scale;
            double x1 = anchorX + (q.getMaxX() - anchorX) * scale;
            result.add(new Rectangle2D(Math.min(x0, x1), q.getMinY(),
                    Math.abs(x1 - x0), q.getHeight()));
        }
        return result;
    }

    /** ハイライトの長さ変更のドラッグ確定（1 Undo として登録。改修）。 */
    private void finishHighlightResize() {
        HighlightAnnotation highlight = resizingHighlight;
        List<Rectangle2D> original = highlightOriginalQuads;
        resizingHighlight = null;
        highlightOriginalQuads = null;
        highlightStartDisplayQuads = null;
        resizeHandle = null;
        resizeStartDisplay = null;
        if (highlight != null && original != null) {
            annotations.commitHighlightResize(highlight, original);
        }
    }

    /** 手書き（Ink）リサイズのドラッグ中: 対角（アンカー）を固定して
     * ストローク全体を比例拡縮する（縦横比は自由・改修）。 */
    private void updateInkResize(MouseEvent e) {
        if (resizingInk == null || resizeStartDisplay == null) {
            return;
        }
        Point2D mouse = toDisplay(e);
        Rectangle2D start = resizeStartDisplay;
        boolean left = resizeHandle == ResizeHandle.TOP_LEFT
                || resizeHandle == ResizeHandle.BOTTOM_LEFT;
        boolean top = resizeHandle == ResizeHandle.TOP_LEFT
                || resizeHandle == ResizeHandle.TOP_RIGHT;
        double ax = left ? start.getMaxX() : start.getMinX();
        double ay = top ? start.getMaxY() : start.getMinY();
        // 外接矩形は線幅分パディングされるため、それより小さくは縮めない
        double min = Math.max(MIN_RESIZE_SIZE,
                resizingInk.getStrokeWidth() * 2 + 1);
        double w = Math.max(Math.abs(mouse.getX() - ax), min);
        double h = Math.max(Math.abs(mouse.getY() - ay), min);
        double x = mouse.getX() < ax ? ax - w : ax;
        double y = mouse.getY() < ay ? ay - h : ay;
        annotations.resizeInkDirect(resizingInk,
                PageCoordinateMapper.rectToUser(new Rectangle2D(x, y, w, h), page));
    }

    /** 手書き（Ink）リサイズの確定（1 Undo として登録・改修）。 */
    private void finishInkResize() {
        InkAnnotation ink = resizingInk;
        List<InkStroke> original = inkOriginalStrokes;
        Rectangle2D originalBounds = inkOriginalBounds;
        resizingInk = null;
        inkOriginalStrokes = null;
        inkOriginalBounds = null;
        resizeHandle = null;
        resizeStartDisplay = null;
        if (ink != null && original != null && originalBounds != null) {
            annotations.commitInkResize(ink, original, originalBounds);
        }
    }

    /** 図形（四角・円）リサイズのドラッグ中: 対角（アンカー）を固定して矩形を
     * マウスへ追従させる（縦横比は自由）。最小サイズ以下には縮めない。 */
    private void updateShapeResize(MouseEvent e) {
        if (resizingShape == null || resizeStartDisplay == null) {
            return;
        }
        // ハンドル押下位置のオフセットを除き、枠の角がマウスに追従するようにする
        Point2D mouse = toDisplay(e).subtract(resizeGrabOffset);
        Rectangle2D start = resizeStartDisplay;
        boolean left = resizeHandle == ResizeHandle.TOP_LEFT
                || resizeHandle == ResizeHandle.BOTTOM_LEFT;
        boolean top = resizeHandle == ResizeHandle.TOP_LEFT
                || resizeHandle == ResizeHandle.TOP_RIGHT;
        // アンカー = ドラッグ中ハンドルの対角
        double ax = left ? start.getMaxX() : start.getMinX();
        double ay = top ? start.getMaxY() : start.getMinY();
        // 幅・高さはアンカーからの距離（最小サイズ以下に縮めない）。
        // アンカーを跨いだ場合は反転した矩形になる。
        double w = Math.max(Math.abs(mouse.getX() - ax), MIN_RESIZE_SIZE);
        double h = Math.max(Math.abs(mouse.getY() - ay), MIN_RESIZE_SIZE);
        double x = mouse.getX() < ax ? ax - w : ax;
        double y = mouse.getY() < ay ? ay - h : ay;
        annotations.resizeDirect(resizingShape,
                PageCoordinateMapper.rectToUser(new Rectangle2D(x, y, w, h), page));
    }

    /** 図形（四角・円・テキストメモ）リサイズのドラッグ確定（1 Undo として登録）。 */
    private void finishShapeResize() {
        PdfAnnotationObject shape = resizingShape;
        Rectangle2D original = resizeOriginalUser;
        Point2D originalStart = lineOriginalStart;
        Point2D originalEnd = lineOriginalEnd;
        resizingShape = null;
        resizeHandle = null;
        resizeStartDisplay = null;
        resizeOriginalUser = null;
        lineOriginalStart = null;
        lineOriginalEnd = null;
        lineResizeOffset = new Point2D(0, 0);
        resizeGrabOffset = new Point2D(0, 0);
        if (shape instanceof LineAnnotation line) {
            if (originalStart != null && originalEnd != null) {
                annotations.commitLineResize(line, originalStart, originalEnd);
            }
        } else if (shape != null && original != null) {
            annotations.commitResize(shape, original);
        }
    }

    /** 直線リサイズのドラッグ中: つまんでいる端点をマウスへ追従させる
     * （もう一方の端点は固定。最小長さ未満には縮めない）。 */
    private void updateLineResize(MouseEvent e) {
        if (resizingShape == null) {
            return;
        }
        LineAnnotation line = (LineAnnotation) resizingShape;
        boolean grabStart = resizeHandle == ResizeHandle.TOP_LEFT;
        Point2D anchorUser = grabStart ? line.getEnd() : line.getStart();
        Point2D anchorDisplay = PageCoordinateMapper.toDisplay(
                anchorUser.getX(), anchorUser.getY(), page);
        Point2D mouse = toDisplay(e).subtract(lineResizeOffset);
        if (mouse.distance(anchorDisplay) < MIN_LINE_LENGTH) {
            return;
        }
        annotations.resizeLineDirect(line, grabStart, toUser(mouse));
    }

    /** リサイズのドラッグ確定（1 Undo として登録）。 */
    private void finishImageResize() {
        ImageAnnotation image = resizingImage;
        Rectangle2D original = resizeOriginalUser;
        resizingImage = null;
        resizeHandle = null;
        resizeStartDisplay = null;
        resizeOriginalUser = null;
        if (image != null && original != null) {
            annotations.commitResize(image, original);
        }
    }

    private static boolean isMoveable(PdfAnnotationObject model) {
        // ハイライト・取消し線はテキストへのマークアップで移動不可（選択・色変更・削除のみ）
        return !(model instanceof HighlightAnnotation
                || model instanceof com.ppap2.model.StrikeoutAnnotation);
    }

    /** 編集中のテキストメモノードがあるか（改修: 入力範囲外クリックの確定判定用）。 */
    private boolean anyMemoEditing() {
        for (AnnotationNode node : nodes.values()) {
            if (node instanceof TextMemoNode memoNode && memoNode.isEditing()) {
                return true;
            }
        }
        return false;
    }

    /**
     * ドラッグ中の annotation をページ外へはみ出して表示する（改修: ページ間ドラッグ）。
     * ページのクリップを外し、隣接ページより前面に描画する。
     */
    private void beginMoveVisuals() {
        if (moveVisualActive) {
            return;
        }
        moveVisualActive = true;
        pageNode.setAnnotationClipEnabled(false);
        owner.bringPageToFront(page.getPageIndex());
    }

    /** ドラッグ中のページ外表示を終了して元に戻す（改修）。 */
    private void endMoveVisuals() {
        if (!moveVisualActive) {
            return;
        }
        moveVisualActive = false;
        pageNode.setAnnotationClipEnabled(true);
        owner.resetPageOrder();
    }

    /**
     * ドラッグ終了位置が別のページ上なら、選択中の annotation をそのページへ移動する
     * （改修）。
     *
     * <p>移動先ページの座標系でカーソル位置を求め、ライブ移動後の位置を移動先の
     * 座標系へ揃えてから、ページ所属の付け替えを1 Undo として登録する。</p>
     *
     * @return 別ページへ移動した場合 true（{@code moveTargets} はクリアされる）
     */
    private boolean moveToPageUnderCursor(MouseEvent e,
            List<PdfAnnotationObject> targets) {
        if (!dragMoved || targets.isEmpty()) {
            return false;
        }
        PageLayoutEngine.Slot slot = owner.pageSlotAt(e.getSceneX(), e.getSceneY());
        if (slot == null || slot.node == null) {
            return false;
        }
        PdfPage targetPage = slot.node.getPage();
        if (targetPage == null || targetPage == page) {
            return false;
        }
        Point2D targetDisplay = owner.toPageDisplay(slot, e.getSceneX(), e.getSceneY());
        if (targetDisplay == null) {
            return false;
        }
        Point2D currentDisplay = toDisplay(e);
        Point2D currentUser = PageCoordinateMapper.toUser(
                currentDisplay.getX(), currentDisplay.getY(), page);
        Point2D targetUser = PageCoordinateMapper.toUser(
                targetDisplay.getX(), targetDisplay.getY(), targetPage);
        double deltaX = targetUser.getX() - currentUser.getX();
        double deltaY = targetUser.getY() - currentUser.getY();
        moveTargets = List.of();
        annotations.translateDirect(targets, deltaX, deltaY);
        annotations.commitMoveToPage(targets, targetPage,
                totalUserDx + deltaX, totalUserDy + deltaY);
        return true;
    }

    /**
     * 選択中の annotation をまとめてドラッグ移動する状態を開始する（改修）。
     * 選択は変更しない（複数選択を保ったまま全員を移動する）。
     */
    private void beginSelectionMove(Point2D displayPoint) {
        moveTargets = List.copyOf(annotations.getSelection());
        lastDisplay = displayPoint;
        totalUserDx = 0;
        totalUserDy = 0;
        dragMoved = false;
    }

    /**
     * 選択済みの移動可能な annotation のうち、表示矩形が点を含むものを返す（改修）。
     * 投げ縄ツール・選択ツールのドラッグ移動判定を実形状ではなく矩形範囲で行う。
     */
    private PdfAnnotationObject hitMoveableSelected(Point2D displayPoint) {
        return hitSelectedMoveableRect(annotations.getSelection(), page, displayPoint);
    }

    /** 選択リスト中の移動可能な annotation の表示矩形が点を含むか（改修）。 */
    private PdfAnnotationObject hitSelectedMoveableRect(Point2D displayPoint) {
        return hitSelectedMoveableRect(annotations.getSelection(), page, displayPoint);
    }

    /**
     * 選択リストのうち、表示矩形が点を含む移動可能な annotation を返す（改修）。
     * 複数選択のドラッグ移動の当たり判定に使う。
     */
    static PdfAnnotationObject hitSelectedMoveableRect(List<PdfAnnotationObject> selection,
            PdfPage page, Point2D displayPoint) {
        if (selection == null) {
            return null;
        }
        for (PdfAnnotationObject annotation : selection) {
            if (!page.getAnnotations().contains(annotation)
                    || annotation instanceof com.ppap2.model.UnsupportedAnnotation
                    || !isMoveable(annotation)) {
                continue;
            }
            Rectangle2D displayBounds =
                    PageCoordinateMapper.rectToDisplay(annotation.getBounds(), page);
            if (displayBounds.contains(displayPoint)) {
                return annotation;
            }
        }
        return null;
    }

    /**
     * 選択済み annotation の表示バウンディングボックスが点を含むか
     * （直線・矢印ツールの左クリック判定・改修。このページの選択済みオブジェクトのみ対象）。
     */
    private PdfAnnotationObject hitSelected(Point2D displayPoint) {
        for (PdfAnnotationObject a : annotations.getSelection()) {
            if (!page.getAnnotations().contains(a)
                    || a instanceof com.ppap2.model.UnsupportedAnnotation) {
                continue;
            }
            Rectangle2D displayBounds =
                    PageCoordinateMapper.rectToDisplay(a.getBounds(), page);
            if (displayBounds.contains(displayPoint)) {
                return a;
            }
        }
        return null;
    }

    private static Rectangle2D rectBetween(Point2D a, Point2D b) {
        return new Rectangle2D(
                Math.min(a.getX(), b.getX()),
                Math.min(a.getY(), b.getY()),
                Math.abs(a.getX() - b.getX()),
                Math.abs(a.getY() - b.getY()));
    }
}
