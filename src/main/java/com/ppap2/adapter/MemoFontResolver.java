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

package com.ppap2.adapter;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.fontbox.ttf.TrueTypeCollection;
import org.apache.fontbox.ttf.TrueTypeFont;

import com.ppap2.model.TextMemoAnnotation;

/**
 * テキストメモの appearance をベクターアウトラインで描くためのフォント解決。
 *
 * <p>外観名（gothic/mincho）を Windows のシステムフォントへ解決し、
 * グリフのアウトラインデータを取得できる {@link TrueTypeFont} を返す。
 * 解決結果は保存処理単位でキャッシュする。</p>
 */
final class MemoFontResolver implements AutoCloseable {

    private record FontCandidate(String path, List<String> names) {
    }

    private static final List<FontCandidate> GOTHIC = List.of(
            new FontCandidate("C:\\Windows\\Fonts\\YuGothM.ttc",
                    List.of("YuGothic-Medium", "YuGothic-Regular", "Yu Gothic Medium")),
            new FontCandidate("C:\\Windows\\Fonts\\msgothic.ttc",
                    List.of("MS-Gothic", "MSGothic", "MS PGothic", "MSPGothic")));

    private static final List<FontCandidate> MINCHO = List.of(
            new FontCandidate("C:\\Windows\\Fonts\\YuMincho.ttc",
                    List.of("YuMincho-Regular", "YuMincho-Light", "Yu Mincho Regular")),
            new FontCandidate("C:\\Windows\\Fonts\\msmincho.ttc",
                    List.of("MS-Mincho", "MSMincho", "MS PMincho", "MSPMincho")));

    private final Map<String, TrueTypeFont> cache = new HashMap<>();
    private final List<TrueTypeCollection> collections = new ArrayList<>();

    /**
     * 外観名に対応するフォントを返す（見つからない場合は null）。
     */
    TrueTypeFont resolve(String fontFamily) {
        String key = fontFamily == null ? TextMemoAnnotation.FONT_GOTHIC : fontFamily;
        if (cache.containsKey(key)) {
            return cache.get(key);
        }
        TrueTypeFont font = load(key);
        cache.put(key, font);
        return font;
    }

    private TrueTypeFont load(String fontFamily) {
        List<FontCandidate> candidates =
                TextMemoAnnotation.FONT_MINCHO.equals(fontFamily) ? MINCHO : GOTHIC;
        for (FontCandidate candidate : candidates) {
            File file = new File(candidate.path());
            if (!file.isFile()) {
                continue;
            }
            TrueTypeFont ttf = openFont(file, candidate.names());
            if (ttf != null) {
                return ttf;
            }
        }
        return null;
    }

    private TrueTypeFont openFont(File file, List<String> names) {
        TrueTypeCollection collection = null;
        try {
            collection = new TrueTypeCollection(file);
            for (String name : names) {
                TrueTypeFont font = collection.getFontByName(name);
                if (font != null) {
                    collections.add(collection);
                    return font;
                }
            }
            collection.close();
        } catch (Exception e) {
            if (collection != null) {
                try {
                    collection.close();
                } catch (Exception ignore) {
                    // クローズ失敗は無視
                }
            }
        }
        return null;
    }

    @Override
    public void close() {
        for (TrueTypeCollection collection : collections) {
            try {
                collection.close();
            } catch (Exception ignore) {
                // クローズ失敗は無視
            }
        }
        collections.clear();
    }
}
