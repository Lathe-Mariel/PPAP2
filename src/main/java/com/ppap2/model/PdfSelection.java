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

import java.util.ArrayList;
import java.util.List;

import javafx.geometry.Rectangle2D;

/** Text Select の選択結果（ページ内・表示空間）。 */
public final class PdfSelection {

    private final int pageIndex;
    /** 選択文字（読み順）。 */
    private final String text;
    /** 選択された文字の表示空間矩形群（行単位）。 */
    private final List<Rectangle2D> lineRects;

    public PdfSelection(int pageIndex, String text, List<Rectangle2D> lineRects) {
        this.pageIndex = pageIndex;
        this.text = text == null ? "" : text;
        this.lineRects = new ArrayList<>(lineRects);
    }

    public int getPageIndex() {
        return pageIndex;
    }

    public String getText() {
        return text;
    }

    public List<Rectangle2D> getLineRects() {
        return lineRects;
    }

    /** 選択全体の外接矩形（表示空間）。 */
    public Rectangle2D getBounds() {
        if (lineRects.isEmpty()) {
            return new Rectangle2D(0, 0, 0, 0);
        }
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (Rectangle2D r : lineRects) {
            minX = Math.min(minX, r.getMinX());
            minY = Math.min(minY, r.getMinY());
            maxX = Math.max(maxX, r.getMaxX());
            maxY = Math.max(maxY, r.getMaxY());
        }
        return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
    }

    public boolean isEmpty() {
        return text.isBlank();
    }
}
