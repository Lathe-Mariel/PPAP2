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
import java.util.Objects;

import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;

/**
 * 複数の annotation をまとめてページへ追加するコマンド（1 操作 = 1 Undo）。
 *
 * <p>トルツメのように1回の操作で複数の annotation を作る場合に使う。
 * 構成メンバーは呼び出し側で {@link com.ppap2.model.AnnotationGroup} に
 * 束ねておくことで、グループ単位の選択・移動・削除ができる。</p>
 */
public final class AddAnnotationsCommand implements UndoableCommand {

    private final PdfPage page;
    private final List<PdfAnnotationObject> annotations;
    private final String description;

    public AddAnnotationsCommand(PdfPage page, List<PdfAnnotationObject> annotations,
            String description) {
        this.page = Objects.requireNonNull(page);
        this.annotations = new ArrayList<>(annotations);
        this.description = description;
    }

    @Override
    public void execute() {
        page.getAnnotations().addAll(annotations);
    }

    @Override
    public void undo() {
        page.getAnnotations().removeAll(annotations);
    }

    @Override
    public String getDescription() {
        return description;
    }

    /** 構成メンバー（グループ選択用）。 */
    public List<PdfAnnotationObject> getMembers() {
        return List.copyOf(annotations);
    }
}
