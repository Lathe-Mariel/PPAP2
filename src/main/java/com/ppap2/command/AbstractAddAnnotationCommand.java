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

import java.util.Objects;

import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;

/**
 * annotation をページへ追加するコマンドの共通基盤。
 */
public abstract class AbstractAddAnnotationCommand implements UndoableCommand {

    protected final PdfPage page;
    protected final PdfAnnotationObject annotation;

    protected AbstractAddAnnotationCommand(PdfPage page, PdfAnnotationObject annotation) {
        this.page = Objects.requireNonNull(page);
        this.annotation = Objects.requireNonNull(annotation);
    }

    @Override
    public void execute() {
        page.getAnnotations().add(annotation);
    }

    @Override
    public void undo() {
        page.getAnnotations().remove(annotation);
    }
}
