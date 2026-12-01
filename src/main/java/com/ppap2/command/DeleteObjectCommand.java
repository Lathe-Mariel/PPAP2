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
import java.util.List;

import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;

/**
 * annotation の削除。undo で元の位置（リスト末尾ではない）へ戻す。
 */
public final class DeleteObjectCommand implements UndoableCommand {

    private final PdfPage page;
    private final List<PdfAnnotationObject> targets;
    /** undo 復元用の各オブジェクトの挿入位置。 */
    private final List<Integer> insertPositions = new ArrayList<>();

    public DeleteObjectCommand(PdfPage page, List<PdfAnnotationObject> targets) {
        this.page = page;
        this.targets = new ArrayList<>(targets);
        for (PdfAnnotationObject ignored : targets) {
            insertPositions.add(-1);
        }
    }

    @Override
    public void execute() {
        for (int i = 0; i < targets.size(); i++) {
            PdfAnnotationObject target = targets.get(i);
            insertPositions.set(i, page.getAnnotations().indexOf(target));
            page.getAnnotations().remove(target);
        }
    }

    @Override
    public void undo() {
        for (int i = targets.size() - 1; i >= 0; i--) {
            int pos = insertPositions.get(i);
            PdfAnnotationObject target = targets.get(i);
            if (pos >= 0 && pos <= page.getAnnotations().size()) {
                page.getAnnotations().add(pos, target);
            } else {
                page.getAnnotations().add(target);
            }
        }
    }

    @Override
    public String getDescription() {
        return targets.size() == 1 ? "削除" : "削除（" + targets.size() + "オブジェクト）";
    }

    /** 削除対象のページ（作業一覧の削除追跡用・改修）。 */
    public PdfPage getPage() {
        return page;
    }

    /** 削除対象の annotation（作業一覧の削除追跡用・改修）。 */
    public List<PdfAnnotationObject> getTargets() {
        return List.copyOf(targets);
    }

    /** 各対象の削除前の挿入位置（作業一覧からの復元用・改修）。 */
    public List<Integer> getInsertPositions() {
        return List.copyOf(insertPositions);
    }
}
