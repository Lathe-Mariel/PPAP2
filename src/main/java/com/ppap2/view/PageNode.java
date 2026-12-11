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

import com.ppap2.model.PdfPage;

import javafx.scene.Group;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Pane;
import javafx.scene.shape.Rectangle;
import javafx.scene.transform.Scale;

/**
 * 1ページ分の表示ノード。
 *
 * <p>ページ本体は ImageView（PDFRendererでラスタライズ、annotationは描画しない）、
 * 上に annotation オーバーレイ（Group）を重ねる。オーバーレイはページ表示倍率で
 * 一括スケールされる（ノード座標系は表示空間のPDFポイント）。</p>
 */
public final class PageNode extends Pane {

    private final PdfPage page;
    private final ImageView imageView = new ImageView();
    private final Group annotationOverlay = new Group();
    /** 参照オーバレイのレイヤー（読み込んだ別PDFの annotation。PDFは変更しない・改修）。 */
    private final Group referenceOverlay = new Group();
    /** AI校正結果の表示専用レイヤー（PDFは変更しない・改修）。 */
    private final Group aiReviewOverlay = new Group();
    /**
     * オーバーレイの倍率。Node#setScaleX/Y は layoutBounds の中心を基準に
     * スケールされるため原点基準にならず、zoom≠100% でオーバーレイ全体が
     * ずれる。原点 (0,0) 基準の Scale トランスフォームを使う。
     */
    private final Scale overlayScale = new Scale(1, 1);
    /** 参照オーバレイの倍率（注釈レイヤーと独立して扱う・改修）。 */
    private final Scale referenceOverlayScale = new Scale(1, 1);
    /** AI校正レイヤーの倍率（注釈レイヤーと独立して扱う・改修）。 */
    private final Scale aiOverlayScale = new Scale(1, 1);
    /**
     * 各オーバレイをページ範囲へ切り抜くクリップ（表示空間のPDFポイント）。
     *
     * <p>ページ外の座標を持つ annotation（他ツールが書き込んだ不正な /Rect 等）
     * があると、その子ノードの分だけ PageNode のジオメトリ境界が隣のページ側へ
     * 広がる。PageNode は背景付き Region で pickOnBounds が既定 true のため、
     * 隣のページのクリックを吸って選択できなくなる。クリップでページ外の描画と
     * 当たり判定を抑止する。</p>
     */
    private final Rectangle annotationClip = new Rectangle();
    private final Rectangle referenceClip = new Rectangle();
    private final Rectangle aiReviewClip = new Rectangle();

    /** annotation 表示・操作の管理（スロット実体化時に設定される）。 */
    private AnnotationOverlayController overlayController;

    public PageNode(PdfPage page) {
        this.page = page;
        getStyleClass().add("page-node");
        imageView.setPreserveRatio(true);
        imageView.setSmooth(true);
        imageView.setMouseTransparent(true);
        annotationOverlay.getTransforms().add(overlayScale);
        // 参照オーバレイは注釈より前面に重ねる。透過ウィンドウの操作を受ける（改修）
        referenceOverlay.getTransforms().add(referenceOverlayScale);
        // AI校正結果は参照オーバレイより前面に重ねる。透過ウィンドウの操作を受ける（改修）
        aiReviewOverlay.getTransforms().add(aiOverlayScale);
        annotationOverlay.setClip(annotationClip);
        referenceOverlay.setClip(referenceClip);
        aiReviewOverlay.setClip(aiReviewClip);
        getChildren().addAll(imageView, annotationOverlay, referenceOverlay,
                aiReviewOverlay);
        // ペンタブレット・タッチのドラッグ（直接操作ジェスチャ）によるスクロール
        // （パン）を抑止する（改修）。ページ上のドラッグは注釈の作成・選択・移動に
        // 使うため。スクロールはページ外の表示領域でのドラッグ、または
        // マウスホイール（間接ジェスチャ）で行う。
        addEventFilter(ScrollEvent.SCROLL, e -> {
            if (e.isDirect() || e.isInertia()) {
                e.consume();
            }
        });
    }

    public PdfPage getPage() {
        return page;
    }

    /** ズームに合わせて表示サイズを更新する。 */
    public void updateSize(double zoom) {
        double displayW = page.getDisplayWidth();
        double displayH = page.getDisplayHeight();
        double w = displayW * zoom;
        double h = displayH * zoom;
        setPrefSize(w, h);
        imageView.setFitWidth(w);
        imageView.setFitHeight(h);
        // クリップはオーバレイのローカル座標系（表示空間のPDFポイント）で指定する
        for (Rectangle clip : new Rectangle[]{
                annotationClip, referenceClip, aiReviewClip}) {
            clip.setWidth(displayW);
            clip.setHeight(displayH);
        }
        overlayScale.setX(zoom);
        overlayScale.setY(zoom);
        referenceOverlayScale.setX(zoom);
        referenceOverlayScale.setY(zoom);
        aiOverlayScale.setX(zoom);
        aiOverlayScale.setY(zoom);
    }

    public void setImage(Image image) {
        imageView.setImage(image);
    }

    /** annotation オーバーレイ層。 */
    public Group getAnnotationOverlay() {
        return annotationOverlay;
    }

    /**
     * annotation オーバーレイのページ範囲クリップを切り替える（改修: ページ間ドラッグ）。
     *
     * <p>ドラッグ中はページ外へはみ出して描画できるようクリップを外し、
     * ドラッグ終了時に元へ戻す。</p>
     */
    public void setAnnotationClipEnabled(boolean enabled) {
        annotationOverlay.setClip(enabled ? annotationClip : null);
    }

    /** 参照オーバレイの層（読み込んだ別PDFの annotation・改修）。 */
    public Group getReferenceOverlay() {
        return referenceOverlay;
    }

    /** AI校正結果の表示専用オーバーレイ層（改修）。 */
    public Group getAiReviewOverlay() {
        return aiReviewOverlay;
    }

    void setOverlayController(AnnotationOverlayController controller) {
        this.overlayController = controller;
    }

    AnnotationOverlayController getOverlayController() {
        return overlayController;
    }

    /** スロット破棄時に呼ぶ（モデル変更リスナの解除等）。 */
    void disposeOverlay() {
        if (overlayController != null) {
            overlayController.dispose();
            overlayController = null;
        }
    }
}
