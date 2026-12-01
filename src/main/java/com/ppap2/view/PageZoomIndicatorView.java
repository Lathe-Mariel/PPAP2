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

import javafx.scene.Node;
import javafx.scene.control.Label;

/**
 * メニューバー右端にページ番号とズーム倍率を表示する（改修: ステータスバー廃止）。
 */
public final class PageZoomIndicatorView {

    private final Label label = new Label();

    public PageZoomIndicatorView() {
        label.getStyleClass().add("page-zoom-indicator");
    }

    public Node getNode() {
        return label;
    }

    /** ページ番号（1始まり）・総ページ数・ズーム倍率を表示する。 */
    public void setInfo(int page, int pageCount, double zoom) {
        label.setText(MessageFormat.format(
                "{0} / {1} ページ  •  ズーム {2,number,percent}",
                page, pageCount, zoom));
    }
}
