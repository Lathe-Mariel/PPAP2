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

/**
 * ページ並べ替え（仕様21: 並べ替え。サムネイルD&D用）。1コマンド = 1 Undo。
 *
 * <p>{@code to} は from のページを除去した後のリストにおける挿入位置として解釈する。
 * undo は逆方向の移動で元に戻す（ラッパーの同一性は removePage/insertPage で保たれる）。</p>
 */
public final class MovePageCommand implements PageEditCommand {

    private final PdfDocument doc;
    private final int from;
    private final int to;

    public MovePageCommand(PdfDocument doc, int from, int to) {
        this.doc = doc;
        this.from = from;
        this.to = to;
    }

    @Override
    public void execute() {
        if (from < 0 || from >= doc.getPageCount()) {
            return;
        }
        PdfPage page = doc.removePage(from);
        doc.insertPage(Math.min(to, doc.getPageCount()), page);
    }

    @Override
    public void undo() {
        if (to < 0 || to >= doc.getPageCount()) {
            return;
        }
        PdfPage page = doc.removePage(Math.min(to, doc.getPageCount() - 1));
        doc.insertPage(Math.min(from, doc.getPageCount()), page);
    }

    @Override
    public String getDescription() {
        return "ページ並べ替え";
    }
}
