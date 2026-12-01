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

import java.awt.image.BufferedImage;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;

import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.image.Image;

/**
 * ページのラスタライズ結果をキャッシュし、バックグラウンドでレンダリングする。
 *
 * <p>レンダリングは単一スレッドで直列化する（PDDocumentの並行読み出しを避ける）。
 * キャッシュキーには文書ID・ページ・回転が含まれるため、ページ編集後の
 * 再取得は自動的にミスし再レンダリングされる。</p>
 */
public final class PageRenderCache implements AutoCloseable {

    private record CacheKey(long docId, int pageIndex, int scaleQ, int rotation) {
    }

    private static final int MAX_ENTRIES = 16;
    /** レンダリング倍率は0.25刻みに切り上げて量子化（キャッシュ効率と画質のバランス）。 */
    public static final float MIN_RENDER_SCALE = 0.25f;
    public static final float MAX_RENDER_SCALE = 4.0f;

    private final PdfBoxDocumentAdapter adapter;
    private final ExecutorService executor;
    private final LinkedHashMap<CacheKey, Image> lru;

    public PageRenderCache(PdfBoxDocumentAdapter adapter) {
        this.adapter = adapter;
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "ppap2-pdf-render");
            t.setDaemon(true);
            return t;
        });
        this.lru = new LinkedHashMap<>(MAX_ENTRIES * 2, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<CacheKey, Image> eldest) {
                return size() > MAX_ENTRIES;
            }
        };
    }

    /** 表示倍率に対応するレンダリング倍率を返す。 */
    public static float renderScaleFor(double zoom) {
        double q = Math.ceil(zoom * 4.0) / 4.0;
        double clamped = Math.max(MIN_RENDER_SCALE, Math.min(MAX_RENDER_SCALE, q));
        return (float) clamped;
    }

    /** キャッシュ済みなら即座に返す（未ヒット時は null）。 */
    public synchronized Image getCached(PdfDocument doc, int pageIndex, float scale) {
        return lru.get(keyOf(doc, pageIndex, scale));
    }

    /** キャッシュがあれば即時、なければバックグラウンドでレンダリングして通知する。 */
    public void requestRender(PdfDocument doc, int pageIndex, float scale, Consumer<Image> receiver) {
        CacheKey key = keyOf(doc, pageIndex, scale);
        Image cached;
        synchronized (this) {
            cached = lru.get(key);
        }
        if (cached != null) {
            deliver(cached, receiver);
            return;
        }
        executor.submit(() -> {
            try {
                BufferedImage bi = adapter.renderPage(doc, pageIndex, scale);
                if (bi == null) {
                    return;
                }
                Image img = SwingFXUtils.toFXImage(bi, null);
                synchronized (PageRenderCache.this) {
                    lru.put(key, img);
                }
                deliver(img, receiver);
            } catch (Exception e) {
                // レンダリング失敗時はプレースホルダ表示のまま（UIはステータス表示のみ）
            }
        });
    }

    private void deliver(Image img, Consumer<Image> receiver) {
        if (Platform.isFxApplicationThread()) {
            receiver.accept(img);
        } else {
            Platform.runLater(() -> receiver.accept(img));
        }
    }

    private CacheKey keyOf(PdfDocument doc, int pageIndex, float scale) {
        PdfPage page = doc.getPage(pageIndex);
        int scaleQ = Math.round(scale * 4);
        return new CacheKey(doc.getId(), pageIndex, scaleQ, page.getRotation());
    }

    /** 特定文書のキャッシュだけ破棄する。 */
    public synchronized void invalidateDocument(long docId) {
        Iterator<Map.Entry<CacheKey, Image>> it = lru.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getKey().docId() == docId) {
                it.remove();
            }
        }
    }

    public synchronized void clear() {
        lru.clear();
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }
}
