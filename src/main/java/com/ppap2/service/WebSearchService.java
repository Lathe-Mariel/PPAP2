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

import java.awt.Desktop;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 選択文字列のWeb検索（仕様15: Google・既定ブラウザ）。
 * ブラウザ起動失敗時は何もしない。
 */
public final class WebSearchService {

    private WebSearchService() {
    }

    /** 選択文字列をGoogle検索する。 */
    public static void search(String query) {
        if (query == null || query.isBlank()) {
            return;
        }
        try {
            if (!Desktop.isDesktopSupported()
                    || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                return;
            }
            String url = "https://www.google.com/search?q="
                    + URLEncoder.encode(query.strip(), StandardCharsets.UTF_8);
            Desktop.getDesktop().browse(URI.create(url));
        } catch (Exception ignore) {
            // 起動失敗時は何もしない
        }
    }
}
