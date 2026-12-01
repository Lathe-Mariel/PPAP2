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

package com.ppap2.service;

import com.ppap2.model.PdfPage;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;

/**
 * PDFユーザー空間と画面表示空間の座標変換。
 *
 * <p>ユーザー空間：原点はCropBox左下、Y軸上向き（PDF仕様の絶対座標、
 * annotation の /Rect と同一）。表示空間：CropBox左上を原点、Y軸下向き、
 * ページ回転適用済み（PDFRenderer が描画する見た目と同一、単位はPDFポイント）。</p>
 */
public final class PageCoordinateMapper {

    private PageCoordinateMapper() {
    }

    /** ユーザー空間 → 表示空間。 */
    public static Point2D toDisplay(double userX, double userY, PdfPage page) {
        double cx = userX - page.getCropBoxX();
        double cy = userY - page.getCropBoxY();
        double cw = page.getWidth();
        double ch = page.getHeight();
        return switch (Math.floorMod(page.getRotation(), 360)) {
            case 90 -> new Point2D(cy, cx);
            case 180 -> new Point2D(cw - cx, cy);
            case 270 -> new Point2D(ch - cy, cw - cx);
            default -> new Point2D(cx, ch - cy);
        };
    }

    /** 表示空間 → ユーザー空間。 */
    public static Point2D toUser(double displayX, double displayY, PdfPage page) {
        double cw = page.getWidth();
        double ch = page.getHeight();
        double cx;
        double cy;
        switch (Math.floorMod(page.getRotation(), 360)) {
            case 90 -> {
                cx = displayY;
                cy = displayX;
            }
            case 180 -> {
                cx = cw - displayX;
                cy = displayY;
            }
            case 270 -> {
                cx = cw - displayY;
                cy = ch - displayX;
            }
            default -> {
                cx = displayX;
                cy = ch - displayY;
            }
        }
        return new Point2D(cx + page.getCropBoxX(), cy + page.getCropBoxY());
    }

    /** ユーザー空間の矩形 → 表示空間の矩形。 */
    public static Rectangle2D rectToDisplay(Rectangle2D userRect, PdfPage page) {
        Point2D p1 = toDisplay(userRect.getMinX(), userRect.getMinY(), page);
        Point2D p2 = toDisplay(userRect.getMaxX(), userRect.getMaxY(), page);
        return new Rectangle2D(
                Math.min(p1.getX(), p2.getX()),
                Math.min(p1.getY(), p2.getY()),
                Math.abs(p2.getX() - p1.getX()),
                Math.abs(p2.getY() - p1.getY()));
    }

    /** 表示空間の矩形 → ユーザー空間の矩形。 */
    public static Rectangle2D rectToUser(Rectangle2D displayRect, PdfPage page) {
        Point2D p1 = toUser(displayRect.getMinX(), displayRect.getMinY(), page);
        Point2D p2 = toUser(displayRect.getMaxX(), displayRect.getMaxY(), page);
        return new Rectangle2D(
                Math.min(p1.getX(), p2.getX()),
                Math.min(p1.getY(), p2.getY()),
                Math.abs(p2.getX() - p1.getX()),
                Math.abs(p2.getY() - p1.getY()));
    }
}
