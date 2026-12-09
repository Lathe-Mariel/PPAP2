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

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;

/**
 * PDF文書のモデル。
 *
 * <p>ページ構造の真実の源は {@link PDDocument} であり、本クラスはそのラッパー。
 * PDFBox は同一 {@link PDDocument} の並行読み取りに非対応であり、
 * 複数スレッドが同時にストリームを読むと共有ファイル位置が競合して
 * 「Can't dereference」「Expected a long type」等の断続エラーになる。
 * そのため読み取りも含めて全アクセスを単一の排他ロックで直列化する。</p>
 */
public final class PdfDocument implements AutoCloseable {

    private static final AtomicLong ID_GENERATOR = new AtomicLong();

    private final long id;
    private final PDDocument pdDocument;
    private final Path filePath;
    private final List<PdfPage> pages = new ArrayList<>();
    private final Lock lock = new ReentrantLock();

    /**
     * @param pdDocument ロード済みのPDDocument（本インスタンスが所有する）
     * @param filePath   ファイルパス
     */
    public PdfDocument(PDDocument pdDocument, Path filePath) {
        this.id = ID_GENERATOR.incrementAndGet();
        this.pdDocument = pdDocument;
        this.filePath = filePath;
        for (PDPage pd : pdDocument.getPages()) {
            pages.add(new PdfPage(this, pd));
        }
    }

    public long getId() {
        return id;
    }

    public PDDocument getPdDocument() {
        return pdDocument;
    }

    public Path getFilePath() {
        return filePath;
    }

    /**
     * {@link PDDocument} への全アクセス（読み取り・書き込み）の排他制御用。
     *
     * <p>PDFBox は同一文書の並行読み取りにも対応していないため、
     * レンダリング・テキスト抽出・注釈の appearance 読み取り・ページ編集の
     * すべてがこのロックで直列化される。</p>
     */
    public Lock getLock() {
        return lock;
    }

    public int getPageCount() {
        return pages.size();
    }

    public PdfPage getPage(int index) {
        return pages.get(index);
    }

    /** ページの現在インデックスを返す。 */
    public int indexOfPage(PdfPage page) {
        return pages.indexOf(page);
    }

    /** 生きているリストの読み取り専用ビュー。 */
    public List<PdfPage> getPages() {
        return Collections.unmodifiableList(pages);
    }

    /**
     * ページを指定位置に挿入する（PDDocument と同期）。
     * ページ編集コマンドからのみ呼び出すこと。
     */
    public void insertPage(int index, PdfPage page) {
        if (index >= pages.size()) {
            pdDocument.getPages().add(page.getPdPage());
            pages.add(page);
        } else {
            pdDocument.getPages().insertBefore(page.getPdPage(), pages.get(index).getPdPage());
            pages.add(index, page);
        }
    }

    /** 指定位置のページを削除し、そのラッパーを返す（undoで復元用）。 */
    public PdfPage removePage(int index) {
        pdDocument.getPages().remove(index);
        return pages.remove(index);
    }

    /**
     * ページツリーに未登録の PDPage をこの文書のものとしてラップする
     * （リストは未変更。insertPage で登録位置へ挿入する）。
     */
    public PdfPage adoptPage(PDPage pdPage) {
        return new PdfPage(this, pdPage);
    }

    /**
     * モデル未登録のページ（PDF結合・他PDF挿入で PDDocument へ追加されたもの）を
     * ラップして返す（リストは未変更。呼び出し側で insertPage すること）。
     */
    public List<PdfPage> adoptUnwrappedPages() {
        Set<org.apache.pdfbox.cos.COSDictionary> known = new HashSet<>();
        for (PdfPage page : pages) {
            known.add(page.getPdPage().getCOSObject());
        }
        List<PdfPage> added = new ArrayList<>();
        for (PDPage pd : pdDocument.getPages()) {
            if (!known.contains(pd.getCOSObject())) {
                added.add(new PdfPage(this, pd));
            }
        }
        return added;
    }

    /**
     * PDDocument ページツリーに既に存在するページをモデルリストへ登録する
     * （ツリー操作は行わない。ツリーとリストの位置を一致させること）。
     */
    public void registerPage(int index, PdfPage page) {
        if (index >= pages.size()) {
            pages.add(page);
        } else {
            pages.add(index, page);
        }
    }

    /**
     * 末尾に存在するページ {@code count} 枚を {@code insertAt} へ移動する
     * （PDDocument とモデルを同期）。他PDF挿入位置の調整用。
     */
    public void moveTrailingPages(int insertAt, int count) {
        if (count <= 0 || insertAt < 0 || insertAt >= pages.size() - count) {
            return;
        }
        // 移動先の基準ページ（元の insertAt 位置のページ）はループ中もそこに留まる
        PDPage refPd = pdDocument.getPages().get(insertAt);
        for (int i = 0; i < count; i++) {
            // 未移動のブロックページは常に配列の末尾に残るため、毎回サイズから求める
            int tail = pdDocument.getPages().getCount() - (count - i);
            PDPage pd = pdDocument.getPages().get(tail);
            pdDocument.getPages().remove(tail);
            pdDocument.getPages().insertBefore(pd, refPd);
            int modelTail = pages.size() - (count - i);
            pages.add(insertAt + i, pages.remove(modelTail));
        }
    }

    @Override
    public void close() throws IOException {
        pdDocument.close();
    }
}
