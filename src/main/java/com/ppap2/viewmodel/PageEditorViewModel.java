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

package com.ppap2.viewmodel;

import java.nio.file.Path;
import java.util.List;

import com.ppap2.command.DeletePagesCommand;
import com.ppap2.command.DuplicatePagesCommand;
import com.ppap2.command.InsertBlankPageCommand;
import com.ppap2.command.InsertPdfCommand;
import com.ppap2.command.MovePageCommand;
import com.ppap2.command.RotatePagesCommand;
import com.ppap2.command.SplitPdfCommand;
import com.ppap2.command.UndoManager;
import com.ppap2.model.PdfDocument;

/**
 * ページ編集（仕様21: 挿入・削除・回転・複製・並べ替え・結合・分割・他PDF挿入）の ViewModel。
 *
 * <p>View → 本ViewModel → UndoManager → Command → Model の順に制御を流し、
 * ページ構造の変更は全て1操作 = 1 Undo で行う（仕様24）。</p>
 */
public final class PageEditorViewModel {

    /** 他PDF挿入位置（仕様21: 前・後・先頭・末尾）。 */
    public enum InsertPosition {
        /** 現在ページの前 */
        BEFORE,
        /** 現在ページの後 */
        AFTER,
        /** 先頭 */
        TOP,
        /** 末尾 */
        BOTTOM
    }

    private final UndoManager undoManager;
    private final PdfViewerViewModel viewer;

    public PageEditorViewModel(UndoManager undoManager, PdfViewerViewModel viewer) {
        this.undoManager = undoManager;
        this.viewer = viewer;
    }

    private PdfDocument doc() {
        return viewer.getDocument();
    }

    private boolean ready() {
        PdfDocument doc = doc();
        return doc != null && doc.getPageCount() > 0;
    }

    /** 現在ページ（0始まり）。文書が無い場合は -1。 */
    private int currentPage() {
        return Math.min(viewer.getState().getPage(), viewer.getPageCount()) - 1;
    }

    // --------------------------------------------------------- 基本ページ編集

    /** 空白ページを挿入する（0始まり index の位置へ）。 */
    public void insertBlankPageAt(int index) {
        if (!ready()) {
            return;
        }
        undoManager.execute(new InsertBlankPageCommand(
                doc(), clamp(index, 0, doc().getPageCount())));
    }

    /** 現在ページの次へ空白ページを挿入する。 */
    public void insertBlankPageAfterCurrent() {
        insertBlankPageAt(currentPage() + 1);
    }

    /** 指定ページを削除する（0始まり）。 */
    public void deletePage(int index) {
        if (!ready() || index < 0 || index >= doc().getPageCount()) {
            return;
        }
        undoManager.execute(new DeletePagesCommand(doc(), List.of(index)));
    }

    /**
     * 指定ページをまとめて削除する（サムネイルの複数選択・改修）。
     * 1回の操作で1 Undo。重複・順不同・範囲外は無視する。
     */
    public void deletePages(List<Integer> indices) {
        PdfDocument doc = doc();
        if (!ready() || indices == null || indices.isEmpty()) {
            return;
        }
        List<Integer> valid = indices.stream()
                .filter(index -> index != null && index >= 0
                        && index < doc.getPageCount())
                .distinct()
                .toList();
        if (valid.isEmpty()) {
            return;
        }
        undoManager.execute(new DeletePagesCommand(doc, valid));
    }

    /** 現在ページを削除する。 */
    public void deleteCurrentPage() {
        deletePage(currentPage());
    }

    /** 指定ページを回転する（delta は 90 / -90 / 180）。 */
    public void rotatePage(int index, int delta) {
        if (!ready() || index < 0 || index >= doc().getPageCount()) {
            return;
        }
        undoManager.execute(new RotatePagesCommand(doc(), List.of(index), delta));
    }

    /** 現在ページを回転する。 */
    public void rotateCurrentPage(int delta) {
        rotatePage(currentPage(), delta);
    }

    /** 指定ページを複製する（直後に挿入）。 */
    public void duplicatePage(int index) {
        if (!ready() || index < 0 || index >= doc().getPageCount()) {
            return;
        }
        undoManager.execute(new DuplicatePagesCommand(doc(), List.of(index)));
    }

    /** 現在ページを複製する。 */
    public void duplicateCurrentPage() {
        duplicatePage(currentPage());
    }

    /** ページを移動する（サムネイルD&D並べ替え用）。to は除去後の挿入位置。 */
    public void movePage(int from, int to) {
        if (!ready() || from < 0 || from >= doc().getPageCount()
                || from == to || to < 0) {
            return;
        }
        undoManager.execute(new MovePageCommand(doc(), from,
                Math.min(to, doc().getPageCount() - 1)));
    }

    // ------------------------------------------------- 結合・分割・他PDF挿入

    /** 他PDFの全ページを指定位置へ挿入する（PDF結合は insertAt=末尾 で同じ操作）。 */
    public void insertPdf(Path file, int insertAtIndex, String description) {
        PdfDocument doc = doc();
        if (!ready() || file == null) {
            return;
        }
        undoManager.execute(new InsertPdfCommand(doc, file,
                clamp(insertAtIndex, 0, doc.getPageCount()), description));
    }

    /** 他PDFを指定位置へ挿入する（仕様21: 前・後・先頭・末尾）。 */
    public void insertPdf(Path file, InsertPosition position) {
        int current = currentPage();
        int index = switch (position) {
            case TOP -> 0;
            case BOTTOM -> doc().getPageCount();
            case BEFORE -> Math.max(0, current);
            case AFTER -> current + 1;
        };
        insertPdf(file, index, "他PDF挿入");
    }

    /** PDF結合（他PDFを末尾へ追加）。 */
    public void mergePdf(Path file) {
        insertPdf(file, doc().getPageCount(), "PDF結合");
    }

    /** 指定範囲を別ファイルへ分割する（現在の文書からは除去）。 */
    public void splitPdf(int fromIndex, int toIndex, Path targetFile) {
        PdfDocument doc = doc();
        if (!ready() || targetFile == null) {
            return;
        }
        int from = clamp(fromIndex, 0, doc.getPageCount() - 1);
        int to = clamp(toIndex, from, doc.getPageCount() - 1);
        undoManager.execute(new SplitPdfCommand(doc, from, to, targetFile));
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
