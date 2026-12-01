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

import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;

/**
 * annotation の複製をページへ追加する（コンテキストメニュー「複製」・改修）。
 * 1回の複製 = 1 Undo。
 */
public final class DuplicateObjectCommand extends AbstractAddAnnotationCommand {

    public DuplicateObjectCommand(PdfPage page, PdfAnnotationObject annotation) {
        super(page, annotation);
    }

    @Override
    public void execute() {
        page.getAnnotations().add(annotation);
    }

    @Override
    public void undo() {
        page.getAnnotations().remove(annotation);
    }

    @Override
    public String getDescription() {
        return "複製";
    }
}
