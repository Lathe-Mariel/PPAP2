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

import com.ppap2.adapter.UnsupportedAppearanceRenderer;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.model.UnsupportedAnnotation;

import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.shape.Rectangle;

/**
 * 未対応annotation の表示（仕様9: 表示のみ・選択不可・削除不可・保存時温存）。
 *
 * <p>appearance stream を持つものはそれをラスタライズした画像を表示矩形へ
 * そのまま表示する（画像はページ回転適用済みのため表示矩形と向きが一致する）。
 * 持たないものはフォールバック形状（破線枠 + Subtypeラベル）。
 * いずれも選択不可のためマウス透過にする。</p>
 */
public final class UnsupportedAnnotationNode extends AnnotationNode {

    /** ノード再生成でもラスタライズ結果を共有するための描画器。 */
    private static final UnsupportedAppearanceRenderer APPEARANCE_RENDERER =
            new UnsupportedAppearanceRenderer();

    private final Rectangle frame = new Rectangle();
    private final Label label = new Label();
    private final ImageView view = new ImageView();
    private boolean hasAppearance;

    public UnsupportedAnnotationNode(UnsupportedAnnotation model, PdfPage page) {
        super(model, page);
        frame.getStyleClass().add("unsupported-annotation-frame");
        label.getStyleClass().add("unsupported-annotation-label");
        // 画像は回転済みで表示矩形と縦横比が一致するため、そのまま伸ばす
        view.setPreserveRatio(false);
        content.getChildren().addAll(view, frame, label);
        label.setText(model.getSubtype());
        setMouseTransparent(true);
        hasAppearance = loadAppearance(model);
        view.setVisible(hasAppearance);
        frame.setVisible(!hasAppearance);
        label.setVisible(!hasAppearance);
        updateView();
    }

    /** 元annotationのappearance をラスタライズできるか。 */
    private boolean loadAppearance(UnsupportedAnnotation model) {
        PDAnnotation original = model.getOriginal().orElse(null);
        if (original == null) {
            return false;
        }
        Image image;
        // 元文書のオブジェクトを読み取るため、レンダリングと同様に読み取り排他へ従う
        PdfDocument owner = page.getOwner();
        if (owner != null) {
            owner.getLock().readLock().lock();
            try {
                image = APPEARANCE_RENDERER.render(original, page.getRotation());
            } finally {
                owner.getLock().readLock().unlock();
            }
        } else {
            image = APPEARANCE_RENDERER.render(original, page.getRotation());
        }
        if (image == null) {
            return false;
        }
        view.setImage(image);
        return true;
    }

    @Override
    protected void layoutFromModel() {
        Rectangle2D d = displayBounds();
        if (hasAppearance) {
            view.setX(d.getMinX());
            view.setY(d.getMinY());
            view.setFitWidth(Math.max(1, d.getWidth()));
            view.setFitHeight(Math.max(1, d.getHeight()));
        } else {
            frame.setX(d.getMinX());
            frame.setY(d.getMinY());
            frame.setWidth(Math.max(6, d.getWidth()));
            frame.setHeight(Math.max(6, d.getHeight()));
            label.setLayoutX(d.getMinX() + 2);
            label.setLayoutY(d.getMinY() + 2);
        }
    }
}
