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
