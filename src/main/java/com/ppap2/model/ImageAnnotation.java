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

package com.ppap2.model;

import java.util.UUID;

import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.image.Image;

/**
 * 画像注釈（Subtype=Stamp）。
 *
 * <p>自アプリ製は /NM に「ppap2-image:{uuid}」マーカーを持つ。他ツール製の
 * Stamp は未対応扱い（UnsupportedAnnotation）として編集不可にする。</p>
 */
public final class ImageAnnotation extends PdfAnnotationObject {

    public static final String NM_PREFIX = "ppap2-image:";

    private final Image image;
    private final String format;
    /** 回転角（度・時計回り、任意角度）。 */
    private double rotation;

    /** 読み込み用（元PDAnnotation持ち、回転角は保存時に保持しないため0で初期化）。 */
    public ImageAnnotation(PDAnnotation original, Rectangle2D bounds, Image image,
            String format, double rotation) {
        super(original, bounds, null);
        this.image = image;
        this.format = format;
        this.rotation = rotation;
    }

    public ImageAnnotation(Image image, String format, Rectangle2D bounds) {
        super(null, bounds, null);
        this.image = image;
        this.format = format;
        this.rotation = 0;
    }

    @Override
    public String getSubtype() {
        return "Stamp";
    }

    public Image getImage() {
        return image;
    }

    /** 画像フォーマット（"png" / "jpeg"）。 */
    public String getFormat() {
        return format;
    }

    public double getRotation() {
        return rotation;
    }

    public void setRotation(double rotation) {
        this.rotation = rotation;
        markDirty();
    }

    /** 拡大縮小（倍率でリサイズ、中心は保存する）。 */
    public void scale(double factor) {
        Rectangle2D b = getBounds();
        double cx = b.getMinX() + b.getWidth() / 2;
        double cy = b.getMinY() + b.getHeight() / 2;
        double w = b.getWidth() * factor;
        double h = b.getHeight() * factor;
        setBounds(new Rectangle2D(cx - w / 2, cy - h / 2, w, h));
    }

    /** 90度回転に合わせて縦横を入れ替える（中心は保存する）。 */
    public void swapBounds() {
        Rectangle2D b = getBounds();
        double cx = b.getMinX() + b.getWidth() / 2;
        double cy = b.getMinY() + b.getHeight() / 2;
        setBounds(new Rectangle2D(cx - b.getHeight() / 2, cy - b.getWidth() / 2,
                b.getHeight(), b.getWidth()));
    }

    public String markerName() {
        return NM_PREFIX + UUID.randomUUID();
    }

    @Override
    protected PdfAnnotationObject copyInternal() {
        ImageAnnotation copy = new ImageAnnotation(image, format, getBounds());
        copy.setRotation(rotation);
        return copy;
    }

    @Override
    public boolean sameState(PdfAnnotationObject other) {
        if (!super.sameState(other)) {
            return false;
        }
        ImageAnnotation imageAnnotation = (ImageAnnotation) other;
        return image == imageAnnotation.image
                && java.util.Objects.equals(format, imageAnnotation.format)
                && same(rotation, imageAnnotation.rotation);
    }
}
