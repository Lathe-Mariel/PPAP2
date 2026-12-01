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

import com.ppap2.model.InkAnnotation;
import com.ppap2.model.PdfPage;

/** 手書きメモ（Subtype=Ink）追加。1ストローク = 1 annotation = 1 undo（仕様11）。 */
public final class AddInkCommand extends AbstractAddAnnotationCommand {

    public AddInkCommand(PdfPage page, InkAnnotation annotation) {
        super(page, annotation);
    }

    @Override
    public String getDescription() {
        return "手書き追加";
    }
}
