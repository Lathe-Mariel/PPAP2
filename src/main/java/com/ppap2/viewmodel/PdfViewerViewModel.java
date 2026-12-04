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

package com.ppap2.viewmodel;

import com.ppap2.ai.AiReviewResult;
import com.ppap2.model.PdfDocument;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Rectangle2D;

/**
 * PDF Viewerの状態を管理する ViewModel（View→ViewModel→UndoManager→Command→Model）。
 *
 * <p>分割表示では上下2つのビューがそれぞれ独立した {@link ViewerState} を持つ。
 * ミラー表示ON時はページ番号とスクロール位置のみ同期する（拡大率は独立）。</p>
 */
public final class PdfViewerViewModel {

    /** 表示方式 */
    public enum PageLayout {
        /** 単ページ表示 */
        SINGLE,
        /** 連続表示 */
        CONTINUOUS,
        /** 見開き表示（開始ページの左右は設定で変更可能） */
        FACING
    }

    public static final double MIN_ZOOM = 0.25;
    public static final double MAX_ZOOM = 4.0;
    private static final double ZOOM_STEP = 1.2;

    private final ObjectProperty<PdfDocument> document = new SimpleObjectProperty<>();
    private final ObjectProperty<PageLayout> pageLayout =
            new SimpleObjectProperty<>(PageLayout.CONTINUOUS);
    private final IntegerProperty pageCount = new SimpleIntegerProperty(0);
    private final BooleanProperty splitMode = new SimpleBooleanProperty(false);
    private final BooleanProperty mirrorMode = new SimpleBooleanProperty(false);

    private final ViewerState viewA = new ViewerState();
    private final ViewerState viewB = new ViewerState();
    /** ズム等のツールバー操作の対象となる（フォーカス中の）ビューの状態。
     *  分割表示では最後にフォーカスされたビューを指す（拡大率はビューごとに独立）。 */
    private final ObjectProperty<ViewerState> activeState =
            new SimpleObjectProperty<>(viewA);

    /** ミラー同期の再帰防止ガード。 */
    private boolean mirroring;
    /** 文書を開いたときの既定ズーム倍率（設定で変更・改修）。 */
    private double defaultZoom = 1.0;
    /** 一覧ジャンプで対象注釈を画面内へ表示する要求（改修）。 */
    private final ObjectProperty<RevealRequest> revealRequest =
            new SimpleObjectProperty<>();
    /** AI校正の結果（ビューワに重ねて表示するだけ。PDF は変更しない・改修）。 */
    private final ObjectProperty<AiReviewResult> aiReviewResult =
            new SimpleObjectProperty<>();
    /** AI校正結果レイヤーを表示するか（メニューの「AI校正レイヤ表示」・改修）。 */
    private final BooleanProperty aiReviewVisible = new SimpleBooleanProperty(true);
    /** 参照オーバレイを表示するか（メニューの「参照オーバレイ表示」・改修）。 */
    private final BooleanProperty referenceOverlayVisible = new SimpleBooleanProperty(true);

    public PdfViewerViewModel() {
        installMirrorSync();
        mirrorMode.addListener((o, ov, nv) -> {
            if (nv && !mirroring) {
                mirroring = true;
                try {
                    viewB.setPage(viewA.getPage());
                    viewB.setScrollPosition(viewA.getScrollPosition());
                } finally {
                    mirroring = false;
                }
            }
        });
        // 分割解除時は非表示になったBを操作対象にしたままにしない
        splitMode.addListener((o, ov, nv) -> {
            if (!nv) {
                activeState.set(viewA);
            }
        });
    }

    private void installMirrorSync() {
        viewA.pageProperty().addListener((o, ov, nv) ->
                syncToPartner(viewA, viewB, nv.intValue(), null));
        viewB.pageProperty().addListener((o, ov, nv) ->
                syncToPartner(viewB, viewA, nv.intValue(), null));
        viewA.scrollPositionProperty().addListener((o, ov, nv) ->
                syncToPartner(viewA, viewB, null, nv.doubleValue()));
        viewB.scrollPositionProperty().addListener((o, ov, nv) ->
                syncToPartner(viewB, viewA, null, nv.doubleValue()));
    }

    private void syncToPartner(ViewerState source, ViewerState partner, Integer page, Double scroll) {
        if (!mirrorMode.get() || mirroring) {
            return;
        }
        mirroring = true;
        try {
            if (page != null) {
                partner.setPage(page);
            }
            if (scroll != null) {
                partner.setScrollPosition(scroll);
            }
        } finally {
            mirroring = false;
        }
    }

    // ------------------------------------------------------------- states

    public ViewerState getViewA() {
        return viewA;
    }

    public ViewerState getViewB() {
        return viewB;
    }

    /** 従来互換：プライマリビューの状態。 */
    public ViewerState getState() {
        return viewA;
    }

    /** ズム等のツールバー操作の対象ビューの状態（フォーカス中のビュー）。 */
    public ObjectProperty<ViewerState> activeStateProperty() {
        return activeState;
    }

    public ViewerState getActiveState() {
        return activeState.get();
    }

    public void setActiveState(ViewerState state) {
        if (state == viewA || state == viewB) {
            activeState.set(state);
        }
    }

    /**
     * 一覧（赤入れ一覧・作業一覧）からジャンプした注釈を画面内へ表示する要求
     * （改修）。ビューがページのレイアウト確定後に必要最小限スクロールする。
     */
    public static final class RevealRequest {
        private final int pageIndex;
        private final Rectangle2D displayBounds;

        private RevealRequest(int pageIndex, Rectangle2D displayBounds) {
            this.pageIndex = pageIndex;
            this.displayBounds = displayBounds;
        }

        /** 対象注釈のページ（0始まり）。 */
        public int pageIndex() {
            return pageIndex;
        }

        /** 対象注釈の表示空間矩形（ページ回転・ズーム適用前）。 */
        public Rectangle2D displayBounds() {
            return displayBounds;
        }
    }

    public ObjectProperty<RevealRequest> revealRequestProperty() {
        return revealRequest;
    }

    /**
     * 対象注釈を画面内へ表示するようビューへ要求する（改修）。
     *
     * <p>毎回新しい要求オブジェクトを設定するため、同じ対象を続けて選んでも
     * スクロール要求が通知される。</p>
     */
    public void requestReveal(int pageIndex, Rectangle2D displayBounds) {
        if (displayBounds != null) {
            revealRequest.set(new RevealRequest(pageIndex, displayBounds));
        }
    }

    /** AI校正の結果（null = 未実行・クリア済み・改修）。 */
    public ObjectProperty<AiReviewResult> aiReviewResultProperty() {
        return aiReviewResult;
    }

    public AiReviewResult getAiReviewResult() {
        return aiReviewResult.get();
    }

    /** AI校正結果レイヤーの表示状態（改修）。 */
    public BooleanProperty aiReviewVisibleProperty() {
        return aiReviewVisible;
    }

    /** 参照オーバレイの表示状態（改修）。 */
    public BooleanProperty referenceOverlayVisibleProperty() {
        return referenceOverlayVisible;
    }

    public boolean isReferenceOverlayVisible() {
        return referenceOverlayVisible.get();
    }

    public void setReferenceOverlayVisible(boolean visible) {
        referenceOverlayVisible.set(visible);
    }

    public boolean isAiReviewVisible() {
        return aiReviewVisible.get();
    }

    public void setAiReviewVisible(boolean visible) {
        aiReviewVisible.set(visible);
    }

    /**
     * AI校正の結果を設定する（改修）。表示専用で、PDF の注釈モデルには
     * 一切反映しない。新しい結果は表示状態で始める。
     */
    public void setAiReviewResult(AiReviewResult result) {
        aiReviewVisible.set(true);
        aiReviewResult.set(result);
    }

    /** AI校正の表示を消す（改修）。 */
    public void clearAiReviewResult() {
        aiReviewResult.set(null);
        aiReviewVisible.set(true);
    }

    /** 上下ビューの内容を入れ替える。 */
    public void swapViews() {
        int pageA = viewA.getPage();
        double zoomA = viewA.getZoom();
        double scrollA = viewA.getScrollPosition();
        boolean guard = mirroring;
        mirroring = true;
        try {
            viewA.setPage(viewB.getPage());
            viewA.setZoom(viewB.getZoom());
            viewA.setScrollPosition(viewB.getScrollPosition());
            viewB.setPage(pageA);
            viewB.setZoom(zoomA);
            viewB.setScrollPosition(scrollA);
        } finally {
            mirroring = guard;
        }
    }

    // ---------------------------------------------------------- properties

    public ObjectProperty<PdfDocument> documentProperty() {
        return document;
    }

    public PdfDocument getDocument() {
        return document.get();
    }

    public ObjectProperty<PageLayout> pageLayoutProperty() {
        return pageLayout;
    }

    public PageLayout getPageLayout() {
        return pageLayout.get();
    }

    public void setPageLayout(PageLayout layout) {
        pageLayout.set(layout);
    }

    public IntegerProperty pageCountProperty() {
        return pageCount;
    }

    public int getPageCount() {
        return pageCount.get();
    }

    public BooleanProperty splitModeProperty() {
        return splitMode;
    }

    public boolean isSplitMode() {
        return splitMode.get();
    }

    public BooleanProperty mirrorModeProperty() {
        return mirrorMode;
    }

    public boolean isMirrorMode() {
        return mirrorMode.get();
    }

    // ------------------------------------------------------------ controls

    /**
     * 文書を開いたときの既定ズーム倍率を設定する（改修）。
     * 次に {@link #setDocument(PdfDocument)} した文書へ適用される。
     */
    public void setDefaultZoom(double zoom) {
        defaultZoom = clamp(zoom, MIN_ZOOM, MAX_ZOOM);
    }

    /** 文書を設定する（読込・閉じ直し用）。 */
    public void setDocument(PdfDocument doc) {
        // AI校正の結果は文書に紐づくため、文書差し替え時に消す（改修）
        aiReviewResult.set(null);
        aiReviewVisible.set(true);
        // 改修: ズームは文書の差し替え前に設定する。旧文書側のズーム変更として
        // 通知されるため、ビュー側のズームアンカー補正（画面中心維持）は
        // 文書差し替え後のスクロール位置へ影響しない。
        for (ViewerState state : new ViewerState[]{viewA, viewB}) {
            state.setZoom(defaultZoom);
        }
        document.set(doc);
        pageCount.set(doc == null ? 0 : doc.getPageCount());
        for (ViewerState state : new ViewerState[]{viewA, viewB}) {
            state.setPage(1);
            state.setScrollPosition(0.0);
        }
    }

    /** ページ数のみ再計算する（ページ編集後）。 */
    public void refreshPageCount() {
        PdfDocument doc = document.get();
        int count = doc == null ? 0 : doc.getPageCount();
        pageCount.set(count);
        for (ViewerState state : new ViewerState[]{viewA, viewB}) {
            if (count > 0 && state.getPage() > count) {
                state.setPage(count);
            }
        }
    }

    public boolean hasDocument() {
        return document.get() != null;
    }

    /** プライマリビュー（A）のページ移動。 */
    public void goToPage(int page) {
        goToPage(page, viewA);
    }

    /** 指定ビューのページ移動。 */
    public void goToPage(int page, ViewerState state) {
        int count = pageCount.get();
        if (count <= 0) {
            return;
        }
        state.setPage(clamp(page, 1, count));
    }

    public void nextPage() {
        nextPage(viewA);
    }

    public void nextPage(ViewerState state) {
        goToPage(state.getPage() + 1, state);
    }

    public void previousPage() {
        previousPage(viewA);
    }

    public void previousPage(ViewerState state) {
        goToPage(state.getPage() - 1, state);
    }

    /** プライマリビュー（A）のズーム設定。 */
    public void setZoom(double zoom) {
        setZoom(zoom, viewA);
    }

    /** 指定ビューのズーム設定。 */
    public void setZoom(double zoom, ViewerState state) {
        state.setZoom(clamp(zoom, MIN_ZOOM, MAX_ZOOM));
    }

    public void zoomIn() {
        setZoom(viewA.getZoom() * ZOOM_STEP);
    }

    public void zoomOut() {
        setZoom(viewA.getZoom() / ZOOM_STEP);
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
