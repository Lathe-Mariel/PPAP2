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

package com.ppap2.command;

import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;

/**
 * 空白ページの挿入（仕様21: 挿入）。
 *
 * <p>挿入サイズは既存ページに合わせる（改修: 末尾以降は最終ページのサイズ。
 * A4固定だとサイズの合わないページが挿入されるため）。undo でページを除去し、
 * redo で同一ページを復元する。</p>
 */
public final class InsertBlankPageCommand implements PageEditCommand {

    private final PdfDocument doc;
    private final int index;
    private PDPage pdPage;
    private PdfPage wrapper;

    public InsertBlankPageCommand(PdfDocument doc, int index) {
        this.doc = doc;
        this.index = index;
    }

    @Override
    public void execute() {
        if (pdPage == null) {
            PDRectangle size;
            if (doc.getPageCount() == 0) {
                // ページが1枚も無い場合のみ既定サイズ（A4）
                size = PDRectangle.A4;
            } else if (index < doc.getPageCount()) {
                // 挿入位置のページに合わせる
                size = doc.getPage(index).getPdPage().getCropBox();
            } else {
                // 末尾以降は最終ページにサイズを合わせる（改修）
                size = doc.getPage(doc.getPageCount() - 1).getPdPage().getCropBox();
            }
            pdPage = new PDPage(size);
            wrapper = doc.adoptPage(pdPage);
        }
        doc.insertPage(Math.min(index, doc.getPageCount()), wrapper);
    }

    @Override
    public void undo() {
        doc.removePage(doc.indexOfPage(wrapper));
    }

    @Override
    public String getDescription() {
        return "ページ挿入";
    }
}
