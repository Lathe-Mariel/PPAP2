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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;

/**
 * annotation を別のページへ移動する（ドラッグ1回 = 1 Undo・改修）。
 *
 * <p>ドラッグ中は移動元ページの座標系でライブ移動し、確定時に移動先ページの
 * 座標系へ揃えた位置とページ所属をまとめて1コマンドとして扱う。
 * {@code dx}/{@code dy} は移動元ページ上の元の位置から移動先ページ上の
 * 最終位置までのユーザー空間の移動量である。</p>
 */
public final class MoveObjectToPageCommand implements UndoableCommand {

    private final List<PdfAnnotationObject> targets;
    /** 各 annotation の移動元ページ（移動先と同じページのものも含む）。 */
    private final Map<PdfAnnotationObject, PdfPage> sourcePages;
    /** 移動元ページでの並び順（Undo で元の重なり順に戻す）。 */
    private final Map<PdfAnnotationObject, Integer> sourceIndexes;
    private final PdfPage targetPage;
    private final double dx;
    private final double dy;

    public MoveObjectToPageCommand(List<PdfAnnotationObject> targets,
            Map<PdfAnnotationObject, PdfPage> sourcePages,
            Map<PdfAnnotationObject, Integer> sourceIndexes,
            PdfPage targetPage, double dx, double dy) {
        this.targets = new ArrayList<>(targets);
        this.sourcePages = new LinkedHashMap<>(sourcePages);
        this.sourceIndexes = new LinkedHashMap<>(sourceIndexes);
        this.targetPage = targetPage;
        this.dx = dx;
        this.dy = dy;
    }

    /**
     * 履歴登録時に呼ぶ。ページ所属だけを変更する（座標はライブ移動済み）。
     */
    public void applyPageChange() {
        for (PdfAnnotationObject target : targets) {
            PdfPage source = sourcePages.get(target);
            if (source == null || source == targetPage) {
                continue;
            }
            source.getAnnotations().remove(target);
            if (!targetPage.getAnnotations().contains(target)) {
                targetPage.getAnnotations().add(target);
            }
        }
    }

    /** 元のページへ戻す（座標は呼び出し側で戻す）。 */
    private void restorePageChange() {
        List<PdfAnnotationObject> restore = new ArrayList<>();
        for (PdfAnnotationObject target : targets) {
            PdfPage source = sourcePages.get(target);
            if (source == null || source == targetPage) {
                continue;
            }
            targetPage.getAnnotations().remove(target);
            restore.add(target);
        }
        // 元の並び順へ戻すため、元の位置の小さい順に挿入する
        restore.sort(Comparator.comparingInt(
                target -> sourceIndexes.getOrDefault(target, Integer.MAX_VALUE)));
        for (PdfAnnotationObject target : restore) {
            PdfPage source = sourcePages.get(target);
            int index = Math.min(
                    sourceIndexes.getOrDefault(target, source.getAnnotations().size()),
                    source.getAnnotations().size());
            source.getAnnotations().add(index, target);
        }
    }

    @Override
    public void execute() {
        for (PdfAnnotationObject target : targets) {
            target.translate(dx, dy);
        }
        applyPageChange();
    }

    @Override
    public void undo() {
        restorePageChange();
        for (PdfAnnotationObject target : targets) {
            target.translate(-dx, -dy);
        }
    }

    @Override
    public String getDescription() {
        return targets.size() == 1
                ? "ページ移動"
                : "ページ移動（" + targets.size() + "オブジェクト）";
    }
}
